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
    AppHandle, Manager, Monitor, PhysicalPosition, PhysicalSize, WebviewUrl, WebviewWindow, WebviewWindowBuilder,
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

    fn middle_in(&self, a: Area) -> bool {
        let (x, y) = (i64::from(self.x) + i64::from(self.w / 2), i64::from(self.y) + i64::from(self.h / 2));
        let within = |v: i64, from: i32, len: u32| v >= i64::from(from) && v < i64::from(from) + i64::from(len);
        within(x, a.x, a.w) && within(y, a.y, a.h)
    }

    /// Окно больше экрана: экран сменили на меньший. Тогда оно встаёт в его пределы, иначе остаётся где было.
    fn fitted(self, a: Area) -> Self {
        if self.w <= a.w && self.h <= a.h {
            return self;
        }
        let (w, h) = (self.w.min(a.w), self.h.min(a.h));
        let into = |at: i32, len: u32, from: i32, all: u32| at.clamp(from, from + (all - len) as i32);
        Self { x: into(self.x, w, a.x, a.w), y: into(self.y, h, a.y, a.h), w, h, ..self }
    }

    /// Развёрнутое окно унесли на другой экран: обычное встаёт посередине того же, чтобы открыться там же.
    fn moved_to(self, a: Area) -> Self {
        if self.middle_in(a) {
            return self;
        }
        let k = Self { w: self.w.min(a.w), h: self.h.min(a.h), ..self };
        Self { x: a.x + ((a.w - k.w) / 2) as i32, y: a.y + ((a.h - k.h) / 2) as i32, ..k }
    }
}

/// Самое маленькое окно в точках страницы.
const LEAST: (f64, f64) = (960.0, 540.0);

/// Самое маленькое окно в точках экрана. При масштабе 200% на экране 1920×1080 обычное вышло бы за его край.
fn least(area: Area, scale: f64) -> (u32, u32) {
    let fit = (f64::from(area.w) * 0.85 / LEAST.0).min(f64::from(area.h) * 0.85 / LEAST.1).min(scale);
    ((LEAST.0 * fit).round() as u32, (LEAST.1 * fit).round() as u32)
}

/// Размер первого окна: 1280×720, а на маленьком экране девять десятых свободного места.
fn first_size(area: Area, scale: f64) -> (u32, u32) {
    let fit = (f64::from(area.w) * 0.9 / WIDTH).min(f64::from(area.h) * 0.9 / HEIGHT).min(scale);
    ((WIDTH * fit).round() as u32, (HEIGHT * fit).round() as u32)
}

fn area(m: &Monitor) -> Area {
    let r = m.work_area();
    Area { x: r.position.x, y: r.position.y, w: r.size.width, h: r.size.height }
}

/// Самое маленькое окно зависит от экрана, на котором оно стоит, и от его масштаба.
fn limit(window: &WebviewWindow, m: &Monitor) {
    let (w, h) = least(area(m), m.scale_factor());
    let _ = window.set_min_size(Some(PhysicalSize::new(w, h)));
}

fn read(file: &Path) -> Option<Kept> {
    let kept: Kept = serde_json::from_str(&std::fs::read_to_string(file).ok()?).ok()?;
    (kept.w >= 320 && kept.h >= 180).then_some(kept)
}

/// Ошибки здесь не мешают смотреть: окно откроется там, где решит система.
fn place(window: &WebviewWindow, kept: Option<Kept>) {
    let all = window.available_monitors().unwrap_or_default();
    let areas: Vec<_> = all.iter().map(area).collect();
    if let Some(k) = kept.filter(|k| k.reachable(&areas)) {
        // Экран, на котором окно стоит серединой, а если её не видно, то хотя бы полосой.
        let on = areas.iter().position(|a| k.middle_in(*a)).or_else(|| areas.iter().position(|a| k.reachable(&[*a])));
        let k = on.map_or(k, |i| k.fitted(areas[i]));
        if let Some(i) = on {
            limit(window, &all[i]);
        }
        // Сначала место: у другого экрана может быть свой масштаб, и переезд изменил бы размер.
        let _ = window.set_position(PhysicalPosition::new(k.x, k.y));
        let _ = window.set_size(PhysicalSize::new(k.w, k.h));
    } else {
        let main = window.primary_monitor().ok().flatten();
        if let Some(m) = main {
            limit(window, &m);
            let (w, h) = first_size(area(&m), m.scale_factor());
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
    if window.is_maximized().unwrap_or(false) || window.is_fullscreen().unwrap_or(false) {
        k = window.current_monitor().ok().flatten().map_or(k, |m| k.moved_to(area(&m)));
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
        .min_inner_size(LEAST.0, LEAST.1)
        // Полосу с кнопками рисует страница: у системной нет места для «поверх окон» и полного экрана.
        .decorations(false)
        .visible(false)
        .data_directory(paths.web.clone())
        // Страница прозрачна там, где под ней картинка.
        .background_color(Color(0, 0, 0, 0))
        .initialization_script(bridge)
        .initialization_script_for_all_frames(concat!("(() => {\n", include_str!("../../ui/bridge/frames.js"), "\n})();"))
        // Файл, брошенный в окно, получает страница, а не Tauri.
        .disable_drag_drop_handler()
        .build()?;
    let file: PathBuf = paths.data.join("window.json");
    let old = read(&file);
    allow_paste(&window);
    place(&window, old);
    window.show()?;
    let _ = window.set_focus();
    let (w, kept) = (window.clone(), Mutex::new(old.unwrap_or_default()));
    follow(&window, &kept);
    window.on_window_event(move |e| match e {
        WindowEvent::Resized(_) | WindowEvent::Moved(_) => follow(&w, &kept),
        WindowEvent::ScaleFactorChanged { .. } => {
            if let Ok(Some(m)) = w.current_monitor() {
                limit(&w, &m);
            }
        }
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
    fn a_window_bigger_than_the_screen_is_brought_inside() {
        let k = Kept { x: 300, y: 200, w: 2560, h: 1440, ..Default::default() }.fitted(SCREEN);
        assert_eq!((k.x, k.y, k.w, k.h), (0, 0, 1920, 1040));
        // Край за экраном выбрал человек.
        let own = Kept { x: 1000, y: 300, w: 1280, h: 756, ..Default::default() };
        assert_eq!(own.fitted(SCREEN), own);
    }

    #[test]
    fn a_maximized_window_opens_on_the_screen_it_was_left_on() {
        let right = Area { x: 1920, ..SCREEN };
        let k = Kept { x: 100, y: 100, w: 1280, h: 756, maximized: true, ..Default::default() };
        assert_eq!(k.moved_to(SCREEN), k);
        let there = k.moved_to(right);
        assert!(there.middle_in(right) && there.maximized);
        assert_eq!((there.w, there.h), (1280, 756));
    }

    #[test]
    fn the_smallest_window_fits_a_scaled_screen() {
        assert_eq!(least(SCREEN, 1.0), (960, 540));
        assert_eq!(least(SCREEN, 1.5), (1440, 810));
        let (w, h) = least(SCREEN, 2.0);
        assert!(w < 1920 && h <= 936);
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
