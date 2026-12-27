//! Запросы страницы к провайдерам. У страницы их не пускает CORS, поэтому ходит программа.
use serde::Deserialize;
use skmate_types::Fail;
use std::{collections::BTreeMap, sync::OnceLock, time::Duration};

#[derive(Debug, Deserialize)]
#[serde(default)]
pub struct Request {
    pub url: String,
    pub method: String,
    pub headers: BTreeMap<String, String>,
    pub body: Option<String>,
}
impl Default for Request {
    fn default() -> Self {
        Self { url: String::new(), method: "GET".into(), headers: BTreeMap::new(), body: None }
    }
}

pub struct Answer {
    pub status: u16,
    pub headers: Vec<(String, String)>,
    pub body: Vec<u8>,
}

fn client() -> Result<&'static reqwest::Client, Fail> {
    static CLIENT: OnceLock<Option<reqwest::Client>> = OnceLock::new();
    CLIENT
        .get_or_init(|| {
            // ring собирается без CMake и NASM; постквантовый обмен ключами серверам провайдеров не нужен.
            #[allow(deprecated)]
            let _ = rustls::crypto::ring::default_provider().install_default();
            reqwest::Client::builder()
                .user_agent("Mozilla/5.0 (SmartHub; SMART-TV; Linux) SkMate")
                .connect_timeout(Duration::from_secs(15))
                .read_timeout(Duration::from_secs(45))
                .pool_idle_timeout(Duration::from_secs(20))
                .build()
                .ok()
        })
        .as_ref()
        .ok_or_else(|| Fail::Network("client".into()))
}

/// Только http и https; остальное странице не открывается.
pub async fn fetch(r: Request) -> Result<Answer, Fail> {
    if !r.url.starts_with("http://") && !r.url.starts_with("https://") {
        return Err(Fail::Unsupported("scheme".into()));
    }
    let net = |e: reqwest::Error| Fail::Network(e.without_url().to_string());
    let method = r.method.parse().map_err(|_| Fail::Unsupported("method".into()))?;
    let mut ask = client()?.request(method, &r.url);
    for (k, v) in &r.headers {
        ask = ask.header(k, v);
    }
    if let Some(b) = r.body {
        ask = ask.body(b);
    }
    let answer = ask.send().await.map_err(net)?;
    let keep = ["content-type", "last-modified", "etag", "retry-after"];
    let headers = keep.iter().filter_map(|k| Some((k.to_string(), answer.headers().get(*k)?.to_str().ok()?.to_owned()))).collect();
    let status = answer.status().as_u16();
    Ok(Answer { status, headers, body: answer.bytes().await.map_err(net)?.into() })
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{Read, Write};

    #[tokio::test]
    async fn the_answer_comes_back_whole() {
        let server = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let at = server.local_addr().unwrap();
        std::thread::spawn(move || {
            let (mut s, _) = server.accept().unwrap();
            let mut b = [0; 2048];
            let n = s.read(&mut b).unwrap();
            assert!(String::from_utf8_lossy(&b[..n]).to_lowercase().contains("x-a: 1"));
            s.write_all(b"HTTP/1.1 200 OK\r\nContent-Type: audio/x-mpegurl\r\nContent-Length: 7\r\nConnection: close\r\n\r\n#EXTM3U").unwrap();
        });
        let a = fetch(Request { url: format!("http://{at}/a.m3u"), headers: [("X-A".into(), "1".into())].into(), ..Default::default() }).await.unwrap();
        assert_eq!((a.status, a.body.as_slice()), (200, b"#EXTM3U".as_slice()));
        assert_eq!(a.headers, [("content-type".to_string(), "audio/x-mpegurl".to_string())]);
        assert!(fetch(Request { url: "file:///etc/passwd".into(), ..Default::default() }).await.is_err());
    }
}
