//! Журнал: файл рядом с данными. Адреса пишутся только до хоста, логины и пароли туда не попадают.
use std::{fs, io::Write, path::PathBuf, sync::{Mutex, OnceLock}, time::{SystemTime, UNIX_EPOCH}};

static FILE: OnceLock<Mutex<fs::File>> = OnceLock::new();
const MOST: u64 = 1 << 20;

/// Начинает журнал; прошлый, если вырос больше мегабайта, начинается заново.
pub fn open(path: PathBuf) {
    if fs::metadata(&path).is_ok_and(|m| m.len() > MOST) {
        let _ = fs::remove_file(&path);
    }
    if let Ok(f) = fs::OpenOptions::new().create(true).append(true).open(path) {
        let _ = FILE.set(Mutex::new(f));
    }
}

pub fn note(part: &str, text: &str) {
    let ms = SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_millis());
    let line = format!("{ms}\t{part}\t{}\n", redact(text).replace('\n', " "));
    if let Some(Ok(mut f)) = FILE.get().map(|f| f.lock()) {
        let _ = f.write_all(line.as_bytes());
    }
}

/// `http://user:pass@host:80/live/login/pass/1.ts?token=x` → `http://host:80/…`
pub fn redact(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    let mut rest = text;
    while let Some(at) = rest.find("://") {
        let (head, tail) = rest.split_at(at + 3);
        out.push_str(head);
        let end = tail.find(|c: char| c.is_whitespace() || matches!(c, '"' | '\'' | '<' | '>' | ')' | ',')).unwrap_or(tail.len());
        let url = &tail[..end];
        let host_end = url.find(['/', '?', '#']).unwrap_or(url.len());
        let host = url[..host_end].rsplit('@').next().unwrap_or_default();
        out.push_str(host);
        if host_end < url.len() {
            out.push_str("/…");
        }
        rest = &tail[end..];
    }
    out.push_str(rest);
    out
}

#[cfg(test)]
mod tests {
    use super::redact;

    #[test]
    fn nothing_secret_is_left_of_an_address() {
        assert_eq!(redact("open http://u:p@tv.example:8080/live/login/pass/1.ts?token=1 failed"), "open http://tv.example:8080/… failed");
        assert_eq!(redact("https://a.b"), "https://a.b");
        assert_eq!(redact("без адреса"), "без адреса");
        assert_eq!(redact("http://a/x, http://b?y=1"), "http://a/…, http://b/…");
    }
}
