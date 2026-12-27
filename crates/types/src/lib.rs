//! Общие типы: их видят плеер, данные, окно и страница. Меняет их только ведущая ветка `desktop`.
pub mod journal;
pub mod list;
pub mod paths;
pub mod player;

/// Ошибка, которую можно показать или записать: адреса в ней уже урезаны до хоста.
#[derive(Debug, Clone, serde::Serialize)]
#[serde(tag = "kind", content = "detail", rename_all = "camelCase")]
pub enum Fail {
    Network(String),
    Http(u16),
    Invalid(String),
    Storage(String),
    Player(String),
    Unsupported(String),
}

impl std::fmt::Display for Fail {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Fail::Network(s) => write!(f, "network: {s}"),
            Fail::Http(n) => write!(f, "http: {n}"),
            Fail::Invalid(s) => write!(f, "invalid: {s}"),
            Fail::Storage(s) => write!(f, "storage: {s}"),
            Fail::Player(s) => write!(f, "player: {s}"),
            Fail::Unsupported(s) => write!(f, "unsupported: {s}"),
        }
    }
}
impl std::error::Error for Fail {}
