//! Страница ↔ `skmate-player`.
use skmate_player::{Player, surface};
use skmate_types::{journal::note, player::{Ask, Event, News, Place}};
use std::sync::{Arc, Mutex};
#[cfg(windows)]
use tauri::WindowEvent;
use tauri::{Builder, WebviewWindow, Wry};

pub const BRIDGE: &str = include_str!("../../ui/bridge/player.js");

struct Live {
    player: Arc<Player>,
    #[cfg(windows)]
    surface: Arc<surface::Surface>,
}
/// Плеер заводится с первым каналом: без него запуск быстрее и памяти меньше.
#[derive(Default)]
pub struct Slot(Mutex<Option<Live>>, Mutex<Early>);
/// Сказанное до первого канала: страница ставит место картинки раньше, чем открывает поток.
#[derive(Default)]
struct Early {
    place: Option<Place>,
    volume: Option<f64>,
}

pub fn register(b: Builder<Wry>) -> Builder<Wry> {
    b.manage(Slot::default())
}

fn tell(window: &WebviewWindow, e: &Event) {
    #[cfg(feature = "check")]
    if !matches!(e.news, News::Time { .. }) {
        crate::check::mark("player", &format!("{e:?}"));
    }
    if let News::Failed { why } = &e.news {
        note("player", &format!("failed {why}"));
    }
    if let Ok(json) = serde_json::to_string(e) {
        let _ = window.eval(format!("window.skmateMpv?.hear({json})"));
    }
}

fn refs<'a>(o: &'a [(&'static str, String)]) -> Vec<(&'static str, &'a str)> {
    o.iter().map(|(k, v)| (*k, v.as_str())).collect()
}

#[cfg(windows)]
fn start(window: &WebviewWindow) -> Result<Live, String> {
    let top = window.hwnd().map_err(|e| e.to_string())?.0 as isize;
    let (tx, rx) = std::sync::mpsc::channel();
    window.run_on_main_thread(move || drop(tx.send(surface::Surface::new(top)))).map_err(|e| e.to_string())?;
    let surface = Arc::new(rx.recv().map_err(|e| e.to_string())??);
    let follow = surface.clone();
    window.on_window_event(move |e| {
        if matches!(e, WindowEvent::Resized(_) | WindowEvent::ScaleFactorChanged { .. }) {
            follow.follow();
        }
    });
    let w = window.clone();
    let player = Player::new(&refs(&surface.options()), move |e| tell(&w, &e))?;
    Ok(Live { player: Arc::new(player), surface })
}

#[cfg(target_os = "linux")]
fn start(window: &WebviewWindow) -> Result<Live, String> {
    let w = window.clone();
    let player = Arc::new(Player::new(&refs(&surface::options()), move |e| tell(&w, &e))?);
    let (tx, rx) = std::sync::mpsc::channel();
    let mpv = player.mpv();
    window.with_webview(move |p| drop(tx.send(surface::install(&p.inner(), mpv)))).map_err(|e| e.to_string())?;
    rx.recv().map_err(|e| e.to_string())??;
    Ok(Live { player })
}

#[cfg(windows)]
fn put(live: &Live, _: &WebviewWindow, place: Place) -> Result<(), String> {
    live.surface.place(place);
    live.player.ask(Ask::Place { place })
}

#[cfg(target_os = "linux")]
fn put(live: &Live, window: &WebviewWindow, place: Place) -> Result<(), String> {
    window.run_on_main_thread(move || surface::place(place)).map_err(|e| e.to_string())?;
    live.player.ask(Ask::Place { place })
}

#[tauri::command]
pub async fn player_ask(ask: Ask, window: WebviewWindow, slot: tauri::State<'_, Slot>) -> Result<(), String> {
    let mut live = slot.0.lock().unwrap_or_else(|e| e.into_inner());
    if live.is_none() {
        let mut early = slot.1.lock().unwrap_or_else(|e| e.into_inner());
        match ask {
            Ask::Open { .. } => {}
            Ask::Place { place } => {
                early.place = Some(place);
                return Ok(());
            }
            Ask::Volume { value } => {
                early.volume = Some(value);
                return Ok(());
            }
            _ => return Ok(()),
        }
        let made = start(&window).inspect_err(|e| note("player", e))?;
        if let Some(p) = early.place {
            put(&made, &window, p)?;
        }
        if let Some(value) = early.volume {
            made.player.ask(Ask::Volume { value })?;
        }
        *live = Some(made);
    }
    let Some(live) = live.as_ref() else { return Ok(()) };
    if let Ask::Place { place } = ask {
        return put(live, &window, place);
    }
    #[cfg(feature = "check")]
    let report = matches!(ask, Ask::Volume { .. } | Ask::Mute { .. } | Ask::Pause { .. });
    live.player.ask(ask)?;
    #[cfg(feature = "check")]
    if report {
        crate::check::mark("report", &live.player.report());
    }
    Ok(())
}
