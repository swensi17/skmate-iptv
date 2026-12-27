//! Окно программы: открыть там, где его оставили, и помнить размер, место и весь экран.
use serde::{Deserialize, Serialize};
use skmate_types::paths::Paths;
use std::{
    path::{Path, PathBuf},
    sync::{
        Mutex,
        atomic::{AtomicBool, Ordering},
    },
};
use tauri::{
    AppHandle, Manager, PhysicalPosition, PhysicalSize, WebviewUrl, WebviewWindow, WebviewWindowBuilder,
    WindowEvent, window::Color,
};

pub const BRIDGE: &str = include_str!("../../ui/bridge/window.js");

const WIDTH: f64 = 1280.0;
/// Картинка 16:9 и полоса окна над ней (`BAR_H` в `views/WindowBar.tsx`).
const HEIGHT: f64 = 756.0;

/// Обычное окно в точках экрана: `x`, `y` вместе с рамкой, `w`, `h` без неё. Развёрнутое и полноэкранное сюда не
/// попадают, иначе из них некуда было бы вернуться.
#[derive(Debug, Clone, Copy, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
struct Kept {
    x: i32,
    y: i32,
    w: u32,
    h: u32,
    maximized: bool,
    fullscreen: bool,
    pinned: bool,
}

/// Держать ли окно поверх остальных. Помним сами: Linux об этом не отвечает.
static PINNED: AtomicBool = AtomicBool::new(false);

fn pin(window: &WebviewWindow, on: bool) -> tauri::Result<()> {
    window.set_always_on_top(on)?;
    PINNED.store(on, Ordering::Relaxed);
    Ok(())
}

#[derive(Debug, Clone, Copy, PartialEq)]
struct Area {
    x: i32,
    y: i32,
    w: u32,
    h: u32,
}

impl Kept {
    /// Видна ли полоса заголовка: за неё окно можно вытащить обратно.
    fn reachable(&self, areas: &[Area]) -> bool {
        let shared = |a: i32, al: u32, b: i32, bl: u32| {
            (i64::from(a) + i64::from(al)).min(i64::from(b) + i64::from(bl)) - i64::from(a.max(b))
        };
        areas.iter().any(|a| shared(self.x, self.w, a.x, a.w) >= 120 && shared(self.y, 40, a.y, a.h) >= 20)
    }
}

/// Размер первого окна: 1280×720, а на маленьком экране девять десятых свободного места.
fn first_size(area: Area, scale: f64) -> (u32, u32) {
    let fit = (f64::from(area.w) * 0.9 / WIDTH).min(f64::from(area.h) * 0.9 / HEIGHT).min(scale);
    ((WIDTH * fit).round() as u32, (HEIGHT * fit).round() as u32)
}

fn areas(window: &WebviewWindow) -> Vec<Area> {
    let all = window.available_monitors().unwrap_or_default();
    all.iter()
        .map(|m| {
            let r = m.work_area();
            Area { x: r.position.x, y: r.position.y, w: r.size.width, h: r.size.height }
        })
        .collect()
}

fn read(file: &Path) -> Option<Kept> {
    let kept: Kept = serde_json::from_str(&std::fs::read_to_string(file).ok()?).ok()?;
    (kept.w >= 320 && kept.h >= 180).then_some(kept)
}

/// Ошибки здесь не мешают смотреть: окно откроется там, где решит система.
fn place(window: &WebviewWindow, kept: Option<Kept>) {
    let areas = areas(window);
    if let Some(k) = kept.filter(|k| k.reachable(&areas)) {
        let _ = window.set_size(PhysicalSize::new(k.w, k.h));
        let _ = window.set_position(PhysicalPosition::new(k.x, k.y));
    } else {
        let main = window.primary_monitor().ok().flatten();
        if let Some(m) = main {
            let r = m.work_area();
            let area = Area { x: r.position.x, y: r.position.y, w: r.size.width, h: r.size.height };
            let (w, h) = first_size(area, m.scale_factor());
            let _ = window.set_size(PhysicalSize::new(w, h));
        }
        let _ = window.center();
    }
    if let Some(k) = kept {
        if k.pinned {
            let _ = pin(window, true);
        }
        if k.maximized {
            let _ = window.maximize();
        }
        if k.fullscreen {
            let _ = window.set_fullscreen(true);
        }
    }
}

/// Запоминает обычное окно, пока его двигают и растягивают.
fn follow(window: &WebviewWindow, kept: &Mutex<Kept>) {
    let is = |v: tauri::Result<bool>| v.unwrap_or(false);
    if is(window.is_maximized()) || is(window.is_fullscreen()) || is(window.is_minimized()) {
        return;
    }
    let (Ok(at), Ok(size)) = (window.outer_position(), window.inner_size()) else { return };
    // Пока окно уходит на весь экран, система уже растянула его, но ещё не назвала полноэкранным.
    let whole = window.current_monitor().ok().flatten().is_some_and(|m| *m.size() == size);
    if whole || size.width < 320 || size.height < 180 {
        return;
    }
    let mut k = kept.lock().unwrap_or_else(|e| e.into_inner());
    (k.x, k.y, k.w, k.h) = (at.x, at.y, size.width, size.height);
}

fn save(window: &WebviewWindow, kept: &Mutex<Kept>, file: &Path) {
    let mut k = *kept.lock().unwrap_or_else(|e| e.into_inner());
    if k.w == 0 {
        return;
    }
    k.fullscreen = window.is_fullscreen().unwrap_or(false);
    k.pinned = PINNED.load(Ordering::Relaxed);
    k.maximized = window.is_maximized().unwrap_or(false) && !k.fullscreen;
    if let Ok(json) = serde_json::to_string(&k) {
        let _ = std::fs::write(file, json);
    }
}

pub fn open(app: &AppHandle, paths: &Paths, bridge: &str) -> tauri::Result<WebviewWindow> {
    // `layout=tv`: на компьютере всегда вид телевизора, каким бы ни было окно.
    let window = WebviewWindowBuilder::new(app, "main", WebviewUrl::App("index.html?layout=tv".into()))
        .title("SkMate IPTV")
        .inner_size(WIDTH, HEIGHT)
        .min_inner_size(960.0, 540.0)
        // Полосу с кнопками рисует страница: у системной нет места для «поверх окон» и полного экрана.
        .decorations(false)
        .visible(false)
        .data_directory(paths.web.clone())
        // Страница прозрачна там, где под ней картинка.
        .background_color(Color(0, 0, 0, 0))
        .initialization_script(bridge)
        .build()?;
    let file: PathBuf = paths.data.join("window.json");
    let old = read(&file);
    allow_paste(&window);
    place(&window, old);
    window.show()?;
    let _ = window.set_focus();
    let (w, kept) = (window.clone(), Mutex::new(old.unwrap_or_default()));
    window.on_window_event(move |e| match e {
        WindowEvent::Resized(_) | WindowEvent::Moved(_) => follow(&w, &kept),
        WindowEvent::Focused(false) | WindowEvent::CloseRequested { .. } => save(&w, &kept, &file),
        _ => {}
    });
    Ok(window)
}

/// Адрес страниц самой программы.
const OWN: &str = if cfg!(windows) { "http://tauri.localhost" } else { "tauri://localhost" };

/// Читать буфер обмена можно без вопроса, если просит страница самой программы и только что нажал человек.
fn paste_allowed(from: &str, clipboard: bool, by_person: bool) -> bool {
    let own = from.strip_prefix(OWN).is_some_and(|rest| rest.is_empty() || rest.starts_with('/'));
    own && clipboard && by_person
}

/// На остальные просьбы WebView2 отвечает как обычно. Не вышло подписаться: останется вопрос системы.
#[cfg(windows)]
fn allow_paste(window: &WebviewWindow) {
    use webview2_com::{
        CoTaskMemPWSTR,
        Microsoft::Web::WebView2::Win32::{
            COREWEBVIEW2_PERMISSION_KIND, COREWEBVIEW2_PERMISSION_KIND_CLIPBOARD_READ, COREWEBVIEW2_PERMISSION_STATE_ALLOW,
            ICoreWebView2PermissionRequestedEventArgs3,
        },
        PermissionRequestedEventHandler, take_pwstr,
    };
    use windows_core::{BOOL, Interface};
    let _ = window.with_webview(|w| {
        let answer = PermissionRequestedEventHandler::create(Box::new(|_, args| {
            let Some(args) = args else { return Ok(()) };
            let mut from = CoTaskMemPWSTR::default().take();
            let (mut kind, mut by_person) = (COREWEBVIEW2_PERMISSION_KIND::default(), BOOL::default());
            unsafe {
                args.Uri(&mut from)?;
                args.PermissionKind(&mut kind)?;
                args.IsUserInitiated(&mut by_person)?;
            }
            let clipboard = kind == COREWEBVIEW2_PERMISSION_KIND_CLIPBOARD_READ;
            if paste_allowed(&take_pwstr(from), clipboard, by_person.as_bool()) {
                // Ответ на один раз: сохранённый разрешил бы читать буфер и без нажатия. Старый WebView2 так не умеет,
                // там вопрос задаст он сам.
                let Ok(once) = args.cast::<ICoreWebView2PermissionRequestedEventArgs3>() else { return Ok(()) };
                unsafe {
                    once.SetSavesInProfile(false)?;
                    args.SetState(COREWEBVIEW2_PERMISSION_STATE_ALLOW)?;
                }
            }
            Ok(())
        }));
        let mut token = 0;
        let _ = unsafe { w.controller().CoreWebView2().and_then(|v| v.add_PermissionRequested(&answer, &mut token)) };
    });
}

/// WebKitGTK вопроса не показывает: без ответа программы он отказывает и после нажатия. О чтении буфера без нажатия
/// он не спрашивает вовсе, отказывает сам. Своего типа у этой просьбы в `webkit2gtk` нет, поэтому узнаём её по имени.
#[cfg(target_os = "linux")]
fn allow_paste(window: &WebviewWindow) {
    use webkit2gtk::{PermissionRequestExt, WebViewExt, glib::prelude::ObjectExt};
    let _ = window.with_webview(|w| {
        w.inner().connect_permission_request(|view, request| {
            let clipboard = request.type_().name() == "WebKitClipboardPermissionRequest";
            let yes = paste_allowed(view.uri().as_deref().unwrap_or_default(), clipboard, true);
            if yes {
                request.allow();
            }
            yes
        });
    });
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
    match ask["what"].as_str() {
        // Через обычное закрытие: размер и место успевают записаться.
        Some("close") => window.close().map_err(|e| e.to_string())?,
        Some("drag") => window.start_dragging().map_err(|e| e.to_string())?,
        Some("minimize") => window.minimize().map_err(|e| e.to_string())?,
        Some("maximize") => {
            let big = window.is_maximized().unwrap_or(false);
            if big { window.unmaximize() } else { window.maximize() }.map_err(|e| e.to_string())?;
        }
        Some("pin") => pin(&window, !PINNED.load(Ordering::Relaxed)).map_err(|e| e.to_string())?,
        Some("state") => {
            let maximized = window.is_maximized().unwrap_or(false);
            return Ok(serde_json::json!({ "pinned": PINNED.load(Ordering::Relaxed), "maximized": maximized }));
        }
        _ => return Err(format!("окно не знает такой просьбы: {ask}")),
    }
    Ok(serde_json::Value::Null)
}

#[cfg(test)]
mod tests {
    use super::*;

    const SCREEN: Area = Area { x: 0, y: 0, w: 1920, h: 1040 };

    #[test]
    fn a_window_left_on_a_missing_monitor_is_not_reachable() {
        let k = Kept { x: 2200, y: 100, w: 1280, h: 720, ..Default::default() };
        assert!(!k.reachable(&[SCREEN]));
        assert!(k.reachable(&[SCREEN, Area { x: 1920, y: 0, w: 1920, h: 1040 }]));
        assert!(!Kept { y: -400, x: 0, ..k }.reachable(&[SCREEN]));
        assert!(Kept { x: -8, y: 0, ..k }.reachable(&[SCREEN]));
    }

    #[test]
    fn only_the_app_reads_the_clipboard_and_only_after_a_press() {
        let page = format!("{OWN}/index.html?layout=tv");
        assert!(paste_allowed(OWN, true, true));
        assert!(paste_allowed(&page, true, true));
        assert!(!paste_allowed(&page, true, false));
        assert!(!paste_allowed(&page, false, true));
        assert!(!paste_allowed(&format!("{OWN}.example.com/"), true, true));
        assert!(!paste_allowed("https://example.com/", true, true));
    }

    #[test]
    fn the_first_window_fits_the_screen() {
        assert_eq!(first_size(SCREEN, 1.0), (1280, 756));
        assert_eq!(first_size(Area { w: 3840, h: 2080, ..SCREEN }, 2.0), (2560, 1512));
        let (w, h) = first_size(Area { w: 1366, h: 728, ..SCREEN }, 1.0);
        assert!(w <= 1230 && h <= 656 && w > 1100);
    }
}
