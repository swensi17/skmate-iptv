//! Выпуски на GitHub: вернуться к прошлой версии или поставить новую.
//!
//! Файл ставится, только если его сумма sha-256 совпала с той, что назвал GitHub. Данные человека лежат отдельно от
//! программы, их здесь никто не трогает.
use crate::net;
use ring::digest;
use serde::Serialize;
use std::{
    fs,
    io::{ErrorKind, Write},
    path::Path,
    sync::atomic::{AtomicU32, Ordering},
};
use tokio::sync::Notify;

const RELEASES: &str = "https://api.github.com/repos/swensi17/skmate-iptv/releases";
const FILES: &str = "https://github.com/swensi17/skmate-iptv/releases/download/";
const PAGE: usize = 100;
/// На страницу приходится сто выпусков: десяти хватит на годы.
const PAGES_MAX: usize = 10;
pub const FILE: &str = if cfg!(windows) { "SkMate-IPTV-windows.exe" } else { "SkMate-IPTV-linux.AppImage" };

/// Причины теми же словами, что у экранов (`InstallFault`).
#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(tag = "fault", content = "detail", rename_all = "lowercase")]
pub enum Fault {
    Net(String),
    Space(String),
    Check(String),
    Start(String),
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Release {
    pub version: String,
    /// Сумма файла для этой системы. `None`: такого файла в выпуске нет.
    pub sum: Option<String>,
    pub notes: String,
    #[serde(skip)]
    pub url: String,
    #[serde(skip)]
    pub size: u64,
}

/// `v2.9.34` это выпуск программы, `engine-vlc-3.7.7-1` нет.
fn version(tag: &str) -> Option<&str> {
    let v = tag.strip_prefix('v')?;
    (v.split('.').count() == 3 && v.split('.').all(|n| !n.is_empty() && n.bytes().all(|b| b.is_ascii_digit()))).then_some(v)
}

/// Ответ GitHub, новые первыми. Файл без суммы или с чужого адреса всё равно что отсутствует.
pub fn read(answer: &serde_json::Value, file: &str) -> Vec<Release> {
    let all = answer.as_array().map(Vec::as_slice).unwrap_or_default();
    all.iter()
        .filter(|r| r["draft"] != true && r["prerelease"] != true)
        .filter_map(|r| {
            let found = r["assets"].as_array().and_then(|a| a.iter().find(|x| x["name"] == file)).and_then(|x| {
                let sum = x["digest"].as_str()?.strip_prefix("sha256:")?.to_ascii_lowercase();
                let url = x["browser_download_url"].as_str()?;
                let good = sum.len() == 64 && sum.bytes().all(|b| b.is_ascii_hexdigit()) && url.starts_with(FILES);
                good.then(|| (sum, url.to_owned(), x["size"].as_u64().unwrap_or(0)))
            });
            let (sum, url, size) = found.map_or((None, String::new(), 0), |(s, u, n)| (Some(s), u, n));
            let notes = r["body"].as_str().unwrap_or_default().to_owned();
            Some(Release { version: version(r["tag_name"].as_str()?)?.to_owned(), sum, notes, url, size })
        })
        .collect()
}

pub async fn list() -> Result<Vec<Release>, Fault> {
    list_from(RELEASES).await
}

async fn list_from(base: &str) -> Result<Vec<Release>, Fault> {
    let mut all = vec![];
    for page in 1..=PAGES_MAX {
        let answer = get(&format!("{base}?per_page={PAGE}&page={page}")).await?;
        let body = answer.bytes().await.map_err(|e| Fault::Net(net::lost(e).to_string()))?;
        let part: serde_json::Value = serde_json::from_slice(&body).map_err(|_| Fault::Net("json".into()))?;
        let count = part.as_array().map_or(0, Vec::len);
        all.extend(read(&part, FILE));
        if count < PAGE {
            break;
        }
    }
    Ok(all)
}

async fn get(url: &str) -> Result<reqwest::Response, Fault> {
    let client = net::client().map_err(|e| Fault::Net(e.to_string()))?;
    let answer = client.get(url).send().await.map_err(|e| Fault::Net(net::lost(e).to_string()))?;
    if answer.status().is_success() { Ok(answer) } else { Err(Fault::Net(format!("http {}", answer.status().as_u16()))) }
}

fn disk(e: std::io::Error) -> Fault {
    match e.kind() {
        ErrorKind::StorageFull | ErrorKind::QuotaExceeded => Fault::Space(e.to_string()),
        _ => Fault::Start(e.to_string()),
    }
}

/// Одна загрузка: сколько готово (тысячные доли) и просьба бросить.
#[derive(Default)]
pub struct Work {
    pub share: AtomicU32,
    pub stop: Notify,
}

/// Скачивает файл выпуска в `to`. При любой неудаче там ничего не остаётся.
pub async fn fetch(r: &Release, to: &Path, work: &Work) -> Result<(), Fault> {
    work.share.store(0, Ordering::Relaxed);
    let done = tokio::select! {
        biased;
        () = work.stop.notified() => Err(Fault::Net("stopped".into())),
        x = save(r, to, work) => x,
    };
    if done.is_err() {
        let _ = fs::remove_file(to);
    }
    done
}

async fn save(r: &Release, to: &Path, work: &Work) -> Result<(), Fault> {
    let wanted = r.sum.as_deref().ok_or_else(|| Fault::Check("no file".into()))?;
    let mut answer = get(&r.url).await?;
    let size = answer.content_length().unwrap_or(r.size).max(1);
    if let Some(dir) = to.parent() {
        fs::create_dir_all(dir).map_err(disk)?;
    }
    let mut file = fs::File::create(to).map_err(disk)?;
    let mut sum = digest::Context::new(&digest::SHA256);
    let mut got = 0u64;
    while let Some(piece) = answer.chunk().await.map_err(|e| Fault::Net(net::lost(e).to_string()))? {
        file.write_all(&piece).map_err(disk)?;
        sum.update(&piece);
        got += piece.len() as u64;
        work.share.store((got.min(size) * 1000 / size) as u32, Ordering::Relaxed);
    }
    file.sync_all().map_err(disk)?;
    let sum: String = sum.finish().as_ref().iter().map(|b| format!("{b:02x}")).collect();
    if sum == wanted { Ok(()) } else { Err(Fault::Check(format!("sha-256 {sum}"))) }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{io::Read, net::TcpListener, path::PathBuf, time::Duration};

    fn asset(name: &str, sum: &str, url: &str) -> serde_json::Value {
        serde_json::json!({ "name": name, "digest": sum, "browser_download_url": url, "size": 5 })
    }
    const HELLO: &str = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824";

    #[test]
    fn every_release_is_listed_and_only_a_signed_file_of_this_system_counts() {
        let good = format!("sha256:{HELLO}");
        let at = |v: &str| format!("{FILES}v{v}/app.exe");
        let all = serde_json::json!([
            { "tag_name": "v2.9.36", "draft": true, "assets": [asset("app.exe", &good, &at("2.9.36"))] },
            { "tag_name": "v2.9.34", "body": "новое", "assets": [asset("other", &good, &at("2.9.34")), asset("app.exe", &good, &at("2.9.34"))] },
            { "tag_name": "v2.9.33", "assets": [asset("app.exe", "", &at("2.9.33"))] },
            { "tag_name": "v2.9.32", "assets": [asset("app.exe", &good, "https://example.com/app.exe")] },
            { "tag_name": "engine-vlc-3.7.7-1", "prerelease": true, "assets": [] },
            { "tag_name": "v2.9.23", "assets": [] },
            { "tag_name": "v1", "assets": [] },
        ]);
        let all = read(&all, "app.exe");
        let short: Vec<_> = all.iter().map(|r| (r.version.as_str(), r.sum.is_some())).collect();
        assert_eq!(short, [("2.9.34", true), ("2.9.33", false), ("2.9.32", false), ("2.9.23", false)]);
        assert_eq!((all[0].notes.as_str(), all[0].url.as_str()), ("новое", at("2.9.34").as_str()));
        assert!(read(&serde_json::json!({ "message": "API rate limit" }), "app.exe").is_empty());
    }

    /// Отдаёт `body`, обещая `length` байт, и держит соединение ещё `hold`.
    fn server(status: &'static str, length: usize, body: &'static [u8], hold: Duration) -> String {
        let l = TcpListener::bind("127.0.0.1:0").unwrap();
        let at = format!("http://{}/app", l.local_addr().unwrap());
        std::thread::spawn(move || {
            let (mut s, _) = l.accept().unwrap();
            let _ = s.read(&mut [0; 4096]);
            let _ = write!(s, "HTTP/1.1 {status}\r\nContent-Length: {length}\r\nConnection: close\r\n\r\n");
            let _ = s.write_all(body);
            std::thread::sleep(hold);
        });
        at
    }
    fn release(url: String) -> Release {
        Release { version: "1.0.0".into(), sum: Some(HELLO.into()), notes: String::new(), url, size: 5 }
    }
    fn file(name: &str) -> PathBuf {
        std::env::temp_dir().join(format!("skmate-past-{}", std::process::id())).join(name)
    }

    #[tokio::test]
    async fn a_file_with_the_right_sum_is_kept() {
        let (to, work) = (file("good"), Work::default());
        fetch(&release(server("200 OK", 5, b"hello", Duration::ZERO)), &to, &work).await.unwrap();
        assert_eq!(fs::read(&to).unwrap(), b"hello");
        assert_eq!(work.share.load(Ordering::Relaxed), 1000);
    }

    #[tokio::test]
    async fn a_changed_cut_or_missing_file_leaves_nothing() {
        let none = Duration::ZERO;
        for (name, at, check) in [
            ("changed", server("200 OK", 5, b"hellO", none), true),
            ("cut", server("200 OK", 9, b"hello", none), false),
            ("missing", server("404 Not Found", 0, b"", none), false),
        ] {
            let to = file(name);
            let e = fetch(&release(at), &to, &Work::default()).await.unwrap_err();
            assert_eq!(matches!(e, Fault::Check(_)), check, "{name}: {e:?}");
            assert!(!to.exists(), "{name}");
        }
    }

    #[tokio::test]
    async fn a_dropped_download_stops_at_once() {
        let (to, work) = (file("dropped"), std::sync::Arc::new(Work::default()));
        let (r, t, w) = (release(server("200 OK", 9, b"hello", Duration::from_secs(5))), to.clone(), work.clone());
        let going = tokio::spawn(async move { fetch(&r, &t, &w).await });
        tokio::time::sleep(Duration::from_millis(300)).await;
        work.stop.notify_one();
        assert!(tokio::time::timeout(Duration::from_secs(2), going).await.unwrap().unwrap().is_err());
        assert!(!to.exists());
    }

    #[tokio::test]
    async fn github_says_no() {
        let at = server("403 Forbidden", 2, b"{}", Duration::ZERO);
        assert_eq!(list_from(&at).await, Err(Fault::Net("http 403".into())));
    }
}
