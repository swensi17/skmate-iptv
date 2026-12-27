#![cfg_attr(windows, windows_subsystem = "windows")]
//! Проба: готовый веб-интерфейс SkMate поверх libmpv.
mod video;
use std::sync::{Arc, Mutex};
use std::time::{SystemTime, UNIX_EPOCH};
use tauri::{Manager, WebviewUrl, WebviewWindowBuilder};

pub fn mark(name: &str, data: &str) {
    let now = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_millis() as u64;
    let t0 = std::env::var("PROBA_T0").ok().and_then(|v| v.parse().ok()).unwrap_or(now);
    let line = format!("{}\t{}\t{}\n", now - t0, name, data);
    match std::env::var("PROBA_LOG") {
        Ok(p) => { use std::io::Write; if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(p) { let _ = f.write_all(line.as_bytes()); } }
        Err(_) => print!("{line}"),
    }
}

type Player = Arc<Mutex<Option<video::Video>>>;

#[tauri::command]
fn proba_mark(name: String, data: String) { mark(&name, &data); }
#[tauri::command]
async fn mpv_open(url: String, window: tauri::WebviewWindow, player: tauri::State<'_, Player>) -> Result<(), String> {
    let mut p = player.lock().unwrap();
    if p.is_none() { *p = Some(video::Video::new(&window)?); }
    mark("open", &url);
    p.as_ref().unwrap().mpv.command(&["loadfile", &url]);
    Ok(())
}
#[tauri::command]
async fn mpv_rect(x: f64, y: f64, w: f64, h: f64, window: tauri::WebviewWindow, player: tauri::State<'_, Player>) -> Result<(), String> {
    if let Some(p) = player.lock().unwrap().as_ref() { p.rect(&window, x, y, w, h); }
    Ok(())
}
#[tauri::command]
async fn mpv_stop(player: tauri::State<'_, Player>) -> Result<(), String> {
    if let Some(p) = player.lock().unwrap().as_ref() { p.mpv.command(&["stop"]); }
    Ok(())
}

fn main() {
    mark("main", "");
    let player: Player = Default::default();
    let facts = player.clone();
    std::thread::spawn(move || loop {
        std::thread::sleep(std::time::Duration::from_secs(5));
        if let Some(p) = facts.lock().unwrap().as_ref() { mark("facts", &p.mpv.facts()); }
    });
    let mut script = String::from(include_str!("bridge.js"));
    if let Ok(p) = std::env::var("PROBA_JS") { script.push_str(&std::fs::read_to_string(p).unwrap_or_default()); }
    tauri::Builder::default()
        .manage(player)
        .invoke_handler(tauri::generate_handler![proba_mark, mpv_open, mpv_rect, mpv_stop])
        .setup(move |app| {
            let mut b = WebviewWindowBuilder::new(app, "main", WebviewUrl::App("index.html".into()))
                .title("SkMate IPTV").inner_size(1280.0, 720.0)
                .background_color(tauri::window::Color(0, 0, 0, 0))
                .initialization_script(&script);
            if cfg!(target_os = "linux") { b = b.transparent(false); }
            if std::env::var("PROBA_FULL").is_ok() { b = b.fullscreen(true); }
            b.build()?;
            mark("window", "");
            let _ = app.get_webview_window("main");
            Ok(())
        })
        .run(tauri::generate_context!()).unwrap();
}
