//! Где лежат данные. Рядом с программой есть папка `data` или файл `portable`: версия без установки, всё хранится в `data`.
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
        // Блокнот сам дописывает `.txt`, а проводник это прячет.
        let marked = |d: &Path| ["portable", "portable.txt"].iter().any(|f| d.join(f).is_file());
        let own = exe_dir.filter(|d| d.join("data").is_dir() || marked(d)).map(|d| d.join("data"));
        let portable = own.is_some();
        let data = own.unwrap_or(system);
        Self { web: data.join("web"), data, portable }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_portable_mark_keeps_the_data_beside_the_program() {
        let dir = std::env::temp_dir().join(format!("skmate-paths-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let find = || Paths::find(Some(&dir), PathBuf::from("system"));
        assert!(!find().portable);
        assert_eq!(find().data, PathBuf::from("system"));
        for mark in ["portable", "portable.txt"] {
            std::fs::write(dir.join(mark), "").unwrap();
            assert_eq!(find().data, dir.join("data"));
            std::fs::remove_file(dir.join(mark)).unwrap();
        }
        std::fs::create_dir(dir.join("data")).unwrap();
        assert!(find().portable);
        std::fs::remove_dir_all(&dir).unwrap();
    }
}
