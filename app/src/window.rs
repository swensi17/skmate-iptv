//! Окно программы.
use skmate_types::paths::Paths;
use tauri::{AppHandle, Manager, WebviewUrl, WebviewWindow, WebviewWindowBuilder, window::Color};

pub const BRIDGE: &str = include_str!("../../ui/bridge/window.js");

pub fn open(app: &AppHandle, paths: &Paths, bridge: &str) -> tauri::Result<WebviewWindow> {
    WebviewWindowBuilder::new(app, "main", WebviewUrl::App("index.html".into()))
        .title("SkMate IPTV")
        .inner_size(1280.0, 720.0)
        .min_inner_size(960.0, 540.0)
        .data_directory(paths.web.clone())
        // Страница прозрачна там, где под ней картинка.
        .background_color(Color(0, 0, 0, 0))
        .initialization_script(bridge)
        .build()
}

#[tauri::command]
pub fn fullscreen_set(on: bool, window: WebviewWindow) -> Result<(), String> {
    window.set_fullscreen(on).map_err(|e| e.to_string())
}

#[tauri::command]
pub fn fullscreen_get(window: WebviewWindow) -> bool {
    window.is_fullscreen().unwrap_or(false)
}

/// Программу запустили ещё раз: показать окно, которое уже открыто.
pub fn raise(app: &AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.unminimize();
        let _ = w.set_focus();
    }
}

/// Просьбы страницы к окну: мышь, размер, место, вид поверх остальных.
#[tauri::command]
pub async fn window_ask(ask: serde_json::Value, window: WebviewWindow) -> Result<serde_json::Value, String> {
    let _ = window;
    Err(format!("окно не знает такой просьбы: {ask}"))
}
