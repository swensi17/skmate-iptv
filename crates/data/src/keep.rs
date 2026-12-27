//! Вторая копия хранилища страницы: профили, плейлисты, избранное, настройки.
//!
//! WebView2 пишет `localStorage` на диск с опозданием до минуты: пропало питание, и человек снова в мастере.
//! Поэтому каждая правка сразу дописывается сюда, а при запуске страница забирает то, чего движок не сохранил.
//! Строка файла: `{"n":7,"set":{"ключ":"значение","удалённый":null}}`.
use serde::{Deserialize, Serialize};
use std::{
    collections::BTreeMap,
    fs, io,
    io::Write,
    path::{Path, PathBuf},
    sync::Mutex,
};

/// Файл пережимается, когда вырастает на столько сверх последнего сжатия.
const GROWTH: u64 = 8 << 20;

#[derive(Debug, Default, Serialize, Deserialize)]
pub struct Change {
    pub n: u64,
    pub set: BTreeMap<String, Option<String>>,
}

pub struct Keep {
    file: PathBuf,
    /// Размер после последнего сжатия.
    packed: Mutex<u64>,
}

impl Keep {
    pub fn new(file: PathBuf) -> Self {
        Self { file, packed: Mutex::new(0) }
    }

    /// Всё, что записано. Заодно сжимает файл до одной строки.
    pub fn read(&self) -> Change {
        let mut packed = self.packed.lock().unwrap_or_else(|e| e.into_inner());
        self.pack(&mut packed)
    }

    /// Возвращается, когда запись уже на диске.
    pub fn write(&self, change: &Change) -> io::Result<()> {
        let mut packed = self.packed.lock().unwrap_or_else(|e| e.into_inner());
        let mut f = own(fs::OpenOptions::new().append(true)).open(&self.file)?;
        f.write_all(&line(change)?)?;
        f.sync_data()?;
        if f.metadata()?.len() > *packed + GROWTH {
            drop(f);
            self.pack(&mut packed);
        }
        Ok(())
    }

    fn pack(&self, packed: &mut u64) -> Change {
        let text = fs::read(&self.file).unwrap_or_default();
        let mut all = Change::default();
        let mut lines = 0;
        // Оборванная на полуслове строка не разбирается и пропускается, следующая начинается с новой.
        for c in text.split(|b| *b == b'\n').filter(|l| !l.is_empty()) {
            lines += 1;
            let Ok(c) = serde_json::from_slice::<Change>(c) else { continue };
            all.n = all.n.max(c.n);
            all.set.extend(c.set);
        }
        all.set.retain(|_, v| v.is_some());
        *packed = text.len() as u64;
        if lines > 1 && let Ok(size) = replace(&self.file, &all) {
            *packed = size;
        }
        all
    }
}

/// Перевод строки стоит впереди: так запись не приклеится к оборванной.
fn line(change: &Change) -> io::Result<Vec<u8>> {
    let mut out = vec![b'\n'];
    serde_json::to_writer(&mut out, change)?;
    Ok(out)
}

fn replace(file: &Path, all: &Change) -> io::Result<u64> {
    let fresh = file.with_extension("new");
    let bytes = line(all)?;
    let mut f = own(fs::OpenOptions::new().write(true).truncate(true)).open(&fresh)?;
    f.write_all(&bytes)?;
    f.sync_all()?;
    drop(f);
    fs::rename(&fresh, file)?;
    Ok(bytes.len() as u64)
}

/// Внутри логины плейлистов: на Linux файл читает только его хозяин.
fn own(o: &mut fs::OpenOptions) -> &mut fs::OpenOptions {
    #[cfg(unix)]
    std::os::unix::fs::OpenOptionsExt::mode(o, 0o600);
    o.create(true)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn place(name: &str) -> PathBuf {
        let f = std::env::temp_dir().join(format!("skmate-keep-{}-{name}.log", std::process::id()));
        let _ = fs::remove_file(&f);
        f
    }
    fn change(n: u64, set: &[(&str, Option<&str>)]) -> Change {
        Change { n, set: set.iter().map(|(k, v)| (k.to_string(), v.map(Into::into))).collect() }
    }
    fn values(c: &Change) -> Vec<(&str, &str)> {
        c.set.iter().map(|(k, v)| (k.as_str(), v.as_deref().unwrap_or_default())).collect()
    }

    #[test]
    fn the_last_value_of_every_key_comes_back() {
        let f = place("last");
        let k = Keep::new(f.clone());
        assert_eq!(k.read().n, 0);
        k.write(&change(1, &[("профиль", Some("Я")), ("старое", Some("1"))])).unwrap();
        k.write(&change(2, &[("профиль", Some("Ты\nи я")), ("старое", None)])).unwrap();
        for _ in 0..2 {
            let all = Keep::new(f.clone()).read();
            assert_eq!((all.n, values(&all)), (2, vec![("профиль", "Ты\nи я")]));
        }
        fs::remove_file(f).unwrap();
    }

    #[cfg(unix)]
    #[test]
    fn only_the_owner_reads_it() {
        use std::os::unix::fs::PermissionsExt;
        let f = place("mode");
        let k = Keep::new(f.clone());
        for n in 1..3 {
            k.write(&change(n, &[("a", Some("1"))])).unwrap();
            assert_eq!(fs::metadata(&f).unwrap().permissions().mode() & 0o777, 0o600);
        }
        k.read();
        assert_eq!(fs::metadata(&f).unwrap().permissions().mode() & 0o777, 0o600);
        fs::remove_file(f).unwrap();
    }

    #[test]
    fn a_torn_line_costs_only_itself() {
        let f = place("torn");
        let k = Keep::new(f.clone());
        k.write(&change(1, &[("a", Some("1"))])).unwrap();
        let mut torn = fs::read(&f).unwrap();
        torn.extend_from_slice(b"\n{\"n\":2,\"set\":{\"a\":\"2");
        fs::write(&f, torn).unwrap();
        k.write(&change(3, &[("b", Some("3"))])).unwrap();
        let all = k.read();
        assert_eq!((all.n, values(&all)), (3, vec![("a", "1"), ("b", "3")]));
        fs::remove_file(f).unwrap();
    }

    #[test]
    fn the_file_does_not_grow_without_end() {
        let f = place("grow");
        let k = Keep::new(f.clone());
        let big = "x".repeat(1 << 20);
        for n in 1..=20 {
            k.write(&change(n, &[("список", Some(&big))])).unwrap();
        }
        assert!(fs::metadata(&f).unwrap().len() < 11 << 20);
        assert_eq!(k.read().n, 20);
        assert!(fs::metadata(&f).unwrap().len() < 2 << 20);
        fs::remove_file(f).unwrap();
    }
}
