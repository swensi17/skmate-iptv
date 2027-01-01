#![cfg_attr(windows, windows_subsystem = "windows")]
//! SkMate IPTV для Windows и Linux: готовые экраны телевизора в своём окне, всё остальное на Rust.
//!
//! Каждая часть живёт в своём файле и сама регистрирует свои команды и свой кусок моста страницы:
//! `window` (окно и экраны), `player` (картинка и звук), `data` (сеть, списки, телегид, база), `past` (другие версии).
#[cfg(feature = "check")]
mod check;
mod data;
mod past;
mod player;
mod window;

use skmate_types::{journal, paths::Paths};
use tauri::Manager;

/// Скрипт, который страница получает до своего кода. WebView2 выполняет его и в чужих вставках страницы (трейлер), а там
/// ему делать нечего: он забрал бы себе их запросы.
fn bridge(paths: &Paths) -> String {
    #[allow(unused_mut)]
    let mut parts = vec![include_str!("../../ui/bridge/base.js"), player::BRIDGE, data::BRIDGE, window::BRIDGE];
    #[cfg(feature = "check")]
    parts.push(include_str!("../../ui/bridge/check.js"));
    let mut all: String = parts.iter().map(|p| format!("(() => {{\nif (window !== window.top) return;\n{p}\n}})();\n")).collect();
    all.insert_str(0, &past::script(paths));
    #[cfg(feature = "check")]
    all.push_str(&check::script());
    all.push('\n');
    all
}

/// Wayland без видеокарты: видео там падало, а через XWayland играет. Нет XWayland: остаёмся на Wayland.
#[cfg(target_os = "linux")]
fn choose_display() {
    let set = |k: &str| std::env::var_os(k).is_some_and(|v| !v.is_empty());
    if set("WAYLAND_DISPLAY") && set("DISPLAY") && !set("GDK_BACKEND") && !skmate_player::surface::has_gpu() {
        // SAFETY: первая строка программы, других потоков ещё нет.
        unsafe { std::env::set_var("GDK_BACKEND", "x11") };
    }
}

/// Без WebView2 окно не открыть, а консоли у программы нет: говорим человеку сами.
/// Установщик ставит WebView2, версия без установки этого не может.
#[cfg(windows)]
fn tell_no_webview() {
    #[link(name = "user32")]
    unsafe extern "system" {
        fn MessageBoxW(owner: *const std::ffi::c_void, text: *const u16, title: *const u16, kind: u32) -> i32;
    }
    const ERROR_ICON: u32 = 0x10;
    let wide = |s: &str| s.encode_utf16().chain([0]).collect::<Vec<u16>>();
    let text = wide(
        "Для SkMate IPTV нужен Microsoft Edge WebView2 Runtime. Скачайте его на сайте Microsoft или поставьте SkMate установщиком.\n\n\
         SkMate IPTV needs Microsoft Edge WebView2 Runtime. Download it from the Microsoft website or use the SkMate installer.",
    );
    let title = wide("SkMate IPTV");
    // SAFETY: обе строки кончаются нулём и живут до закрытия сообщения.
    unsafe { MessageBoxW(std::ptr::null(), text.as_ptr(), title.as_ptr(), ERROR_ICON) };
}

fn main() {
    #[cfg(target_os = "linux")]
    choose_display();
    #[cfg(windows)]
    if tauri::webview_version().is_err() {
        tell_no_webview();
        std::process::exit(1);
    }
    let app = tauri::Builder::default()
        // Первым: вторая копия программы только показывает окно первой.
        .plugin(tauri_plugin_single_instance::init(|app, _, _| window::raise(app)))
        .setup(|app| {
        let exe = std::env::current_exe().ok();
        let paths = Paths::find(exe.as_deref().and_then(|p| p.parent()), app.path().app_local_data_dir()?);
        std::fs::create_dir_all(&paths.web)?;
        journal::open(paths.data.join("journal.log"));
        journal::note("app", &format!("start {} {}", env!("CARGO_PKG_VERSION"), std::env::consts::OS));
        app.manage(paths.clone());
        window::open(app.handle(), &paths, &bridge(&paths))?;
        Ok(())
    });
    let app = data::register(player::register(app));
    #[cfg(feature = "check")]
    let app = check::register(app);
    let done = app
        .invoke_handler(tauri::generate_handler![
            player::player_ask,
            data::data_keep,
            past::past_list,
            past::past_fetch,
            past::past_share,
            past::past_drop,
            past::past_go,
            window::fullscreen_set,
            window::fullscreen_get,
            window::window_ask,
            #[cfg(feature = "check")]
            check::check_mark,
        ])
        .build(tauri::generate_context!());
    match done {
        Ok(app) => app.run(|_, event| {
            if matches!(event, tauri::RunEvent::Exit) {
                past::launch();
            }
        }),
        Err(e) => {
            journal::note("app", &format!("stopped: {e}"));
            std::process::exit(1);
        }
    }
}
