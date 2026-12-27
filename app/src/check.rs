//! Только для проверочных сборок (`--features check`).
use std::{io::Write, time::{SystemTime, UNIX_EPOCH}};
use tauri::{Builder, Wry};

pub fn script() -> String {
    std::env::var("SKMATE_CHECK_JS").ok().and_then(|p| std::fs::read_to_string(p).ok()).unwrap_or_default()
}

pub fn mark(name: &str, data: &str) {
    let Ok(path) = std::env::var("SKMATE_CHECK_LOG") else { return };
    let now = SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_millis() as u64);
    let from = std::env::var("SKMATE_CHECK_T0").ok().and_then(|v| v.parse().ok()).unwrap_or(now);
    if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(path) {
        let _ = f.write_all(format!("{}\t{name}\t{}\n", now.saturating_sub(from), data.replace('\n', " ")).as_bytes());
    }
}

#[tauri::command]
pub fn check_mark(name: String, data: String) {
    mark(&name, &data);
}

pub fn register(b: Builder<Wry>) -> Builder<Wry> {
    mark("main", "");
    b
}
