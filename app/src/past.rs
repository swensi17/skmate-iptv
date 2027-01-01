//! Другая версия программы: список выпусков, загрузка и замена себя. Договор в `web/apps/tv/src/state/desktop.ts`.
//!
//! Windows: установщик того выпуска ставится поверх. Linux: новый файл встаёт на место AppImage. И то и другое
//! начинается, когда окно уже закрыто и всё записано.
use skmate_data::past::{self, FILE, Fault, Release, Work};
use skmate_types::{journal::note, paths::Paths};
use std::{
    fs,
    path::{Path, PathBuf},
    process::Command,
    sync::{Arc, Mutex, atomic::Ordering},
};
use tauri::{State, WebviewWindow};

/// Как заменить эту копию программы.
#[derive(Debug, Clone, PartialEq)]
enum Way {
    /// Поставлена установщиком Windows.
    Setup,
    /// Запущена из этого файла AppImage.
    Image(PathBuf),
    /// Версия без установки, пакет deb или папка только для чтения: меняет человек.
    Hand,
}

fn way(paths: &Paths, exe_dir: Option<&Path>, image: Option<PathBuf>) -> Way {
    if cfg!(windows) {
        let set_up = !paths.portable && exe_dir.is_some_and(|d| d.join("uninstall.exe").is_file());
        return if set_up { Way::Setup } else { Way::Hand };
    }
    match image.filter(|f| f.is_file()) {
        Some(f) if fs::File::create(part(&f)).is_ok() => {
            let _ = fs::remove_file(part(&f));
            Way::Image(f)
        }
        _ => Way::Hand,
    }
}

fn own_way(paths: &Paths) -> Way {
    let exe = std::env::current_exe().ok();
    way(paths, exe.as_deref().and_then(Path::parent), std::env::var_os("APPIMAGE").map(PathBuf::from))
}

/// Рядом с файлом, чтобы замена была одним переименованием.
fn part(image: &Path) -> PathBuf {
    let name = image.file_name().unwrap_or_default().to_string_lossy();
    image.with_file_name(format!(".{name}.part"))
}

fn place(way: &Way, paths: &Paths) -> Option<PathBuf> {
    match way {
        Way::Setup => Some(paths.data.join("release").join(FILE)),
        Way::Image(f) => Some(part(f)),
        Way::Hand => None,
    }
}

/// Что странице нужно знать сразу. Заодно убирает файл, которым эту версию поставили.
pub fn script(paths: &Paths) -> String {
    let _ = fs::remove_dir_all(paths.data.join("release"));
    let hand = own_way(paths) == Way::Hand;
    format!("window.skmateProgram = {{ version: \"{}\", byHand: {hand} }};\n", env!("CARGO_PKG_VERSION"))
}

#[derive(Default)]
struct Now {
    all: Vec<Release>,
    work: Arc<Work>,
    /// Скачанный и сверенный файл.
    ready: Option<(Way, PathBuf)>,
    /// Запустить, когда окно закроется.
    start: Option<(Way, PathBuf)>,
}

fn now<T>(work: impl FnOnce(&mut Now) -> T) -> T {
    static NOW: Mutex<Option<Now>> = Mutex::new(None);
    work(NOW.lock().unwrap_or_else(|e| e.into_inner()).get_or_insert_default())
}

#[tauri::command]
pub async fn past_list() -> Result<Vec<Release>, Fault> {
    let all = past::list().await?;
    now(|n| n.all.clone_from(&all));
    Ok(all)
}

/// Готовность загрузки от 0 до 1.
#[tauri::command]
pub async fn past_share() -> f64 {
    f64::from(now(|n| n.work.share.load(Ordering::Relaxed))) / 1000.0
}

#[tauri::command]
pub async fn past_drop() {
    now(|n| n.work.stop.notify_one());
}

#[tauri::command]
pub async fn past_fetch(version: String, paths: State<'_, Paths>) -> Result<(), Fault> {
    let way = own_way(&paths);
    let to = place(&way, &paths).ok_or_else(|| Fault::Start("by hand".into()))?;
    let work = Arc::new(Work::default());
    let release = now(|n| {
        n.work.stop.notify_one();
        n.work = work.clone();
        n.ready = None;
        n.all.iter().find(|r| r.version == version).cloned()
    });
    let release = release.ok_or_else(|| Fault::Check("no such release".into()))?;
    if let Err(e) = past::fetch(&release, &to, &work).await {
        note("release", &format!("{version} not fetched: {e:?}"));
        return Err(e);
    }
    note("release", &format!("{version} fetched, sha-256 is right"));
    now(|n| n.ready = Some((way, to)));
    Ok(())
}

/// Закрывает окно; остальное делает [`launch`].
#[tauri::command]
pub async fn past_go(window: WebviewWindow) -> Result<(), Fault> {
    let ready = now(|n| n.ready.take()).filter(|(_, f)| f.is_file()).ok_or_else(|| Fault::Check("no file".into()))?;
    now(|n| n.start = Some(ready));
    window.close().map_err(|e| {
        now(|n| n.start = None);
        Fault::Start(e.to_string())
    })
}

/// Последнее, что делает программа: ставит скачанное и просит открыть его.
pub fn launch() {
    let Some((way, file)) = now(|n| n.start.take()) else { return };
    let done = match way {
        // Те же ключи, что у обновлений Tauri: только полоса хода, без вопросов и новых ярлыков, потом запуск.
        Way::Setup => Command::new(&file).args(["/P", "/R", "/UPDATE"]).spawn().map(drop),
        Way::Image(image) => swap(&file, &image).and_then(|()| after(&image)),
        Way::Hand => Ok(()),
    };
    note("release", &done.map_or_else(|e| format!("not started: {e}"), |()| "started".into()));
}

fn swap(new: &Path, image: &Path) -> std::io::Result<()> {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        fs::set_permissions(new, fs::Permissions::from_mode(0o755))?;
    }
    fs::rename(new, image)
}

/// Новая копия ждёт, пока закроется эта: при живой она только показала бы её окно и вышла.
fn after(image: &Path) -> std::io::Result<()> {
    let wait = "n=0; while kill -0 \"$1\" 2>/dev/null && [ $n -lt 100 ]; do sleep 0.1; n=$((n+1)); done; exec \"$2\"";
    let mut ask = Command::new("/bin/sh");
    ask.args(["-c", wait, "sh", &std::process::id().to_string()]).arg(image).current_dir("/");
    // Это пути внутрь старого AppImage: после выхода его папки уже нет.
    let inside = std::env::var("APPDIR").unwrap_or_default();
    for (k, v) in std::env::vars_os() {
        let own = ["APPDIR", "APPIMAGE", "ARGV0", "OWD"].iter().any(|n| k == *n);
        if own || (!inside.is_empty() && k != "PATH" && v.to_string_lossy().contains(&inside)) {
            ask.env_remove(k);
        }
    }
    ask.spawn().map(drop)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn folder(name: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!("skmate-way-{}-{name}", std::process::id()));
        fs::create_dir_all(&d).unwrap();
        d
    }
    fn paths(d: &Path, portable: bool) -> Paths {
        Paths { data: d.join("data"), web: d.join("web"), portable }
    }

    #[cfg(windows)]
    #[test]
    fn only_an_installed_copy_is_replaced() {
        let d = folder("win");
        assert_eq!(way(&paths(&d, false), Some(&d), None), Way::Hand);
        fs::write(d.join("uninstall.exe"), "").unwrap();
        assert_eq!(way(&paths(&d, false), Some(&d), None), Way::Setup);
        assert_eq!(way(&paths(&d, true), Some(&d), None), Way::Hand);
        fs::remove_dir_all(&d).unwrap();
    }

    #[cfg(unix)]
    #[test]
    fn an_appimage_is_replaced_where_it_lies() {
        use std::os::unix::fs::PermissionsExt;
        let d = folder("image");
        let image = d.join("SkMate IPTV.AppImage");
        assert_eq!(way(&paths(&d, false), Some(&d), Some(image.clone())), Way::Hand);
        fs::write(&image, "old").unwrap();
        let found = way(&paths(&d, false), Some(&d), Some(image.clone()));
        assert_eq!(found, Way::Image(image.clone()));
        let new = place(&found, &paths(&d, false)).unwrap();
        assert!(!new.exists() && new.parent() == image.parent());
        fs::write(&new, "new").unwrap();
        swap(&new, &image).unwrap();
        assert_eq!(fs::read_to_string(&image).unwrap(), "new");
        assert!(!new.exists() && fs::metadata(&image).unwrap().permissions().mode() & 0o111 == 0o111);
        assert_eq!(way(&paths(&d, false), Some(&d), None), Way::Hand);
        fs::remove_dir_all(&d).unwrap();
    }
}
