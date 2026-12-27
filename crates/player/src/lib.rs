//! Плеер: libmpv под прозрачной страницей. Страница только говорит, что открыть и где стоит картинка.
pub mod mpv;
mod player;
#[cfg(target_os = "linux")]
#[path = "surface_linux.rs"]
pub mod surface;
#[cfg(windows)]
#[path = "surface_windows.rs"]
pub mod surface;

pub use player::Player;
