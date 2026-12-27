//! Где лежат данные. Рядом с программой есть папка `data`: версия без установки, всё хранится в ней.
use std::path::{Path, PathBuf};

#[derive(Debug, Clone)]
pub struct Paths {
    /// База, настройки, журнал.
    pub data: PathBuf,
    /// Хранилище страницы.
    pub web: PathBuf,
    pub portable: bool,
}

impl Paths {
    /// `system`: папка данных, которую даёт система (`%LOCALAPPDATA%\uz.skmate.desktop`, `~/.local/share/uz.skmate.desktop`).
    pub fn find(exe_dir: Option<&Path>, system: PathBuf) -> Self {
        let own = exe_dir.map(|d| d.join("data")).filter(|d| d.is_dir());
        let portable = own.is_some();
        let data = own.unwrap_or(system);
        Self { web: data.join("web"), data, portable }
    }
}
