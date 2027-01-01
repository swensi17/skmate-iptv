//! Запросы страницы к провайдерам. У страницы их не пускает CORS, поэтому ходит программа.
//!
//! Ответ отдаётся частями: телегид в сто мегабайт не лежит в памяти целиком, медленный сервер не принимается
//! за молчащий, а отменённая загрузка сразу закрывает соединение.
use reqwest::header::{HeaderName, HeaderValue};
use serde::Deserialize;
use skmate_types::Fail;
use std::{
    collections::BTreeMap,
    error::Error,
    sync::{Arc, Mutex, OnceLock},
    time::{Duration, Instant},
};
use tokio::sync::Notify;

/// Столько байт уходит странице за один раз.
const BLOCK: usize = 512 * 1024;
/// Первые байты не ждут остальных дольше этого.
const GATHER: Duration = Duration::from_millis(30);
/// Ответ, который страница бросила недочитанным, закрывается при следующем запросе после этого срока.
const LEFT: Duration = Duration::from_secs(300);

#[derive(Debug, Deserialize)]
#[serde(default)]
pub struct Request {
    /// Имя загрузки: по нему страница просит продолжение и отменяет. До точки стоит имя самой страницы.
    pub id: String,
    pub url: String,
    pub method: String,
    pub headers: BTreeMap<String, String>,
    pub body: Option<String>,
}
impl Default for Request {
    fn default() -> Self {
        Self { id: String::new(), url: String::new(), method: "GET".into(), headers: BTreeMap::new(), body: None }
    }
}

#[derive(Debug)]
pub struct Head {
    pub status: u16,
    /// Адрес после всех перенаправлений.
    pub url: String,
    pub headers: Vec<(String, String)>,
}

#[derive(Debug, Default)]
pub struct Block {
    pub body: Vec<u8>,
    /// Есть продолжение: его отдаёт [`next`].
    pub more: bool,
}

struct Line {
    stop: Notify,
    answer: tokio::sync::Mutex<Option<reqwest::Response>>,
    used: Mutex<Instant>,
}

type Lines = BTreeMap<String, Arc<Line>>;

fn lines<T>(work: impl FnOnce(&mut Lines) -> T) -> T {
    static LINES: Mutex<Lines> = Mutex::new(BTreeMap::new());
    work(&mut LINES.lock().unwrap_or_else(|e| e.into_inner()))
}

fn page_of(id: &str) -> &str {
    id.split('.').next().unwrap_or_default()
}

/// Новая загрузка. Всё, что начала прежняя страница (до перезагрузки), и всё давно брошенное закрывается.
fn start(id: &str) -> Arc<Line> {
    let line = Arc::new(Line { stop: Notify::new(), answer: Default::default(), used: Mutex::new(Instant::now()) });
    lines(|all| {
        all.retain(|k, l| {
            let keep = page_of(k) == page_of(id) && k != id && l.used.lock().is_ok_and(|t| t.elapsed() < LEFT);
            if !keep {
                l.stop.notify_one();
            }
            keep
        });
        all.insert(id.to_owned(), line.clone());
    });
    line
}

/// Страница передумала: соединение закрывается сразу, даже посреди ожидания.
pub fn cancel(id: &str) {
    if let Some(line) = lines(|all| all.remove(id)) {
        line.stop.notify_one();
    }
}

pub(crate) fn client() -> Result<&'static reqwest::Client, Fail> {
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

/// Причина без адреса: в адресе провайдера стоят логин и пароль. `timeout` страница показывает отдельно.
pub(crate) fn lost(e: reqwest::Error) -> Fail {
    if e.is_timeout() {
        return Fail::Network("timeout".into());
    }
    let e = e.without_url();
    let mut last: &dyn Error = &e;
    while let Some(deeper) = last.source() {
        last = deeper;
    }
    Fail::Network(last.to_string())
}

async fn ask(r: Request) -> Result<reqwest::Response, Fail> {
    // Только http и https; остальное странице не открывается.
    let scheme = r.url.split("://").next().unwrap_or_default().to_ascii_lowercase();
    if scheme != "http" && scheme != "https" {
        return Err(Fail::Unsupported("scheme".into()));
    }
    let method = r.method.parse().map_err(|_| Fail::Unsupported("method".into()))?;
    let mut ask = client()?.request(method, &r.url);
    for (k, v) in &r.headers {
        // Длину считает сам клиент; кривой заголовок из плейлиста не должен срывать весь запрос.
        if k.eq_ignore_ascii_case("content-length") {
            continue;
        }
        if let (Ok(k), Ok(v)) = (HeaderName::from_bytes(k.as_bytes()), HeaderValue::from_bytes(v.as_bytes())) {
            ask = ask.header(k, v);
        }
    }
    if let Some(b) = r.body {
        ask = ask.body(b);
    }
    ask.send().await.map_err(lost)
}

async fn block(answer: &mut reqwest::Response) -> Result<Block, Fail> {
    let mut body = Vec::new();
    loop {
        let piece = if body.is_empty() {
            answer.chunk().await
        } else {
            match tokio::time::timeout(GATHER, answer.chunk()).await {
                Ok(piece) => piece,
                Err(_) => return Ok(Block { body, more: true }),
            }
        };
        match piece.map_err(lost)? {
            None => return Ok(Block { body, more: false }),
            Some(b) => body.extend_from_slice(&b),
        }
        if body.len() >= BLOCK {
            return Ok(Block { body, more: true });
        }
    }
}

fn head(answer: &reqwest::Response) -> Head {
    // Тело уже распаковано, а чужие cookie странице ни к чему.
    let skip = ["set-cookie", "content-encoding", "transfer-encoding", "connection"];
    let headers = answer.headers().iter().filter(|(k, _)| !skip.contains(&k.as_str()));
    Head {
        status: answer.status().as_u16(),
        url: answer.url().to_string(),
        headers: headers.filter_map(|(k, v)| Some((k.to_string(), v.to_str().ok()?.to_owned()))).collect(),
    }
}

/// Открывает адрес. Короткий ответ приходит сразу весь, у длинного `more` и остальное через [`next`].
pub async fn open(r: Request) -> Result<(Head, Block), Fail> {
    let id = r.id.clone();
    let line = start(&id);
    let work = async {
        let mut answer = ask(r).await?;
        let head = head(&answer);
        let first = block(&mut answer).await?;
        if first.more {
            *line.answer.lock().await = Some(answer);
        }
        Ok((head, first))
    };
    let done = tokio::select! {
        biased;
        () = line.stop.notified() => Err(Fail::Network("stopped".into())),
        x = work => x,
    };
    if !matches!(&done, Ok((_, b)) if b.more) {
        forget(&id, &line);
    }
    done
}

/// Продолжение ответа.
pub async fn next(id: &str) -> Result<Block, Fail> {
    let gone = || Fail::Network("stopped".into());
    let line = lines(|all| all.get(id).cloned()).ok_or_else(gone)?;
    let work = async {
        let mut answer = line.answer.lock().await;
        block(answer.as_mut().ok_or_else(gone)?).await
    };
    let done = tokio::select! {
        biased;
        () = line.stop.notified() => Err(gone()),
        x = work => x,
    };
    if let Ok(mut t) = line.used.lock() {
        *t = Instant::now();
    }
    if !matches!(&done, Ok(b) if b.more) {
        forget(id, &line);
    }
    done
}

fn forget(id: &str, line: &Arc<Line>) {
    lines(|all| {
        if all.get(id).is_some_and(|l| Arc::ptr_eq(l, line)) {
            all.remove(id);
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{
        io::{Read, Write},
        net::{SocketAddr, TcpListener, TcpStream},
        sync::mpsc,
    };

    /// Загрузки общие на всю программу, а новая страница закрывает чужие: проверки идут по одной.
    static TURN: tokio::sync::Mutex<()> = tokio::sync::Mutex::const_new(());

    /// Сервер на `n` соединений: отдаёт текст запроса в `answer`.
    fn server(n: usize, answer: impl Fn(&str, &mut TcpStream) + Send + 'static) -> SocketAddr {
        let l = TcpListener::bind("127.0.0.1:0").unwrap();
        let at = l.local_addr().unwrap();
        std::thread::spawn(move || {
            for _ in 0..n {
                let (mut s, _) = l.accept().unwrap();
                let mut b = [0; 4096];
                let n = s.read(&mut b).unwrap();
                answer(&String::from_utf8_lossy(&b[..n]), &mut s);
            }
        });
        at
    }
    fn plain(s: &mut TcpStream, status: &str, more: &str, body: &[u8]) {
        let _ = write!(s, "HTTP/1.1 {status}\r\n{more}Content-Length: {}\r\nConnection: close\r\n\r\n", body.len());
        let _ = s.write_all(body);
    }
    fn get(id: &str, url: String) -> Request {
        Request { id: id.into(), url, ..Default::default() }
    }
    async fn whole(id: &str, url: String) -> Result<(Head, Vec<u8>, usize), Fail> {
        let (head, mut b) = open(get(id, url)).await?;
        let (mut all, mut parts) = (b.body, 1);
        while b.more {
            b = next(id).await?;
            all.extend_from_slice(&b.body);
            parts += 1;
        }
        Ok((head, all, parts))
    }

    #[tokio::test]
    async fn headers_go_out_and_the_answer_comes_back() {
        let _turn = TURN.lock().await;
        let at = server(1, |ask, s| {
            let ask = ask.to_lowercase();
            assert!(ask.contains("x-a: 1") && ask.contains("user-agent: my box") && ask.contains("referer: http://r/"), "{ask}");
            plain(s, "200 OK", "Content-Type: audio/x-mpegurl\r\nSet-Cookie: a=b\r\n", b"#EXTM3U");
        });
        let headers = [("X-A", "1"), ("User-Agent", "My Box"), ("Referer", "http://r/"), ("Bad Name", "x")];
        let headers = headers.map(|(k, v)| (k.to_owned(), v.to_owned())).into();
        let (h, b) = open(Request { headers, ..get("a.1", format!("http://{at}/a.m3u")) }).await.unwrap();
        assert_eq!((h.status, b.body.as_slice(), b.more), (200, b"#EXTM3U".as_slice(), false));
        assert!(h.headers.contains(&("content-type".into(), "audio/x-mpegurl".into())));
        assert!(!h.headers.iter().any(|(k, _)| k == "set-cookie"));
        assert!(open(get("a.2", "file:///etc/passwd".into())).await.is_err());
    }

    #[tokio::test]
    async fn redirects_are_followed_and_odd_statuses_pass() {
        let _turn = TURN.lock().await;
        let at = server(3, |ask, s| {
            if ask.starts_with("GET /a ") {
                plain(s, "302 Found", "Location: /b?x=1\r\n", b"");
            } else if ask.starts_with("GET /b?x=1 ") {
                plain(s, "200 OK", "", b"here");
            } else {
                plain(s, "884 Blocked", "", b"no");
            }
        });
        let (h, body, _) = whole("b.1", format!("http://{at}/a")).await.unwrap();
        assert_eq!((h.url, body.as_slice()), (format!("http://{at}/b?x=1"), b"here".as_slice()));
        assert_eq!(whole("b.2", format!("http://{at}/c")).await.unwrap().0.status, 884);
    }

    #[tokio::test]
    async fn a_big_packed_answer_comes_in_parts() {
        let _turn = TURN.lock().await;
        let text: Vec<u8> = (0..400_000u32).flat_map(|i| format!("{i}\n").into_bytes()).collect();
        let sent = text.clone();
        let at = server(1, move |_, s| {
            let mut z = flate2::write::GzEncoder::new(vec![], flate2::Compression::fast());
            z.write_all(&sent).unwrap();
            plain(s, "200 OK", "Content-Encoding: gzip\r\n", &z.finish().unwrap());
        });
        let (h, body, parts) = whole("c.1", format!("http://{at}/")).await.unwrap();
        assert!(body == text && parts > 3, "{} из {}, частей {parts}", body.len(), text.len());
        assert!(!h.headers.iter().any(|(k, _)| k == "content-encoding"));
    }

    #[tokio::test]
    async fn a_slow_answer_is_handed_over_as_it_comes_and_a_cut_one_fails() {
        let _turn = TURN.lock().await;
        let at = server(1, |_, s| {
            let _ = s.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nfirst");
            std::thread::sleep(Duration::from_millis(300));
            let _ = s.write_all(b"second");
            std::thread::sleep(Duration::from_millis(300));
        });
        let (_, b) = open(get("d.1", format!("http://{at}/"))).await.unwrap();
        assert_eq!((b.body.as_slice(), b.more), (b"first".as_slice(), true));
        assert_eq!(next("d.1").await.unwrap().body, b"second");
        assert!(next("d.1").await.is_err());
        assert!(next("d.1").await.is_err());
    }

    #[tokio::test]
    async fn cancelling_closes_the_connection() {
        let _turn = TURN.lock().await;
        let (say, heard) = mpsc::channel();
        let at = server(1, move |_, s| {
            let _ = s.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nfirst");
            s.set_read_timeout(Some(Duration::from_secs(5))).unwrap();
            // Ноль байт или обрыв: другая сторона закрыла соединение. Истёкшее ожидание: не закрыла.
            let closed = match s.read(&mut [0; 8]) {
                Ok(n) => n == 0,
                Err(e) => !matches!(e.kind(), std::io::ErrorKind::WouldBlock | std::io::ErrorKind::TimedOut),
            };
            say.send(closed).unwrap();
        });
        assert!(open(get("e.1", format!("http://{at}/"))).await.unwrap().1.more);
        let waiting = tokio::spawn(next("e.1"));
        tokio::time::sleep(Duration::from_millis(100)).await;
        cancel("e.1");
        assert!(waiting.await.unwrap().is_err());
        assert!(tokio::task::spawn_blocking(move || heard.recv().unwrap()).await.unwrap());
    }

    #[tokio::test]
    async fn a_reloaded_page_leaves_nothing_open() {
        let _turn = TURN.lock().await;
        let at = server(2, |ask, s| {
            if ask.starts_with("GET /long ") {
                let _ = s.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nfirst");
                std::thread::sleep(Duration::from_millis(200));
            } else {
                plain(s, "200 OK", "", b"ok");
            }
        });
        assert!(open(get("old.1", format!("http://{at}/long"))).await.unwrap().1.more);
        assert!(!open(get("new.1", format!("http://{at}/"))).await.unwrap().1.more);
        assert!(next("old.1").await.is_err());
    }

    #[tokio::test]
    async fn a_failure_never_names_the_address() {
        let _turn = TURN.lock().await;
        let at = TcpListener::bind("127.0.0.1:0").unwrap().local_addr().unwrap();
        let e = open(get("f.1", format!("http://{at}/get.php?username=u&password=secret"))).await.unwrap_err().to_string();
        assert!(!e.contains("secret") && !e.contains("get.php"), "{e}");
    }
}
