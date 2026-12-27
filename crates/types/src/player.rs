//! Договор между страницей и плеером. Имена полей на странице в camelCase (`ui/bridge/player.js`).
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

/// Что открыть.
#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Stream {
    pub url: String,
    /// Заголовки, которых просит провайдер: User-Agent, Referer и другие.
    pub headers: BTreeMap<String, String>,
    /// С какой секунды начать; запись открывается с нуля, а не с конца.
    pub start: Option<f64>,
    pub live: bool,
    pub muted: bool,
}

/// Место картинки в долях ширины страницы, чтобы не зависеть от масштаба экрана: `x`, `y`, `w`, `h` делятся на одну
/// и ту же ширину.
#[derive(Debug, Clone, Copy, Default, PartialEq, Serialize, Deserialize)]
pub struct Place {
    pub x: f64,
    pub y: f64,
    pub w: f64,
    pub h: f64,
    /// Растянуть на всё место вместо полей по краям.
    #[serde(default)]
    pub fill: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum TrackKind {
    Audio,
    Subtitle,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Track {
    pub kind: TrackKind,
    pub id: i64,
    pub label: String,
    pub lang: String,
    pub selected: bool,
}

/// Просьба страницы. `id` в `Open` придумывает страница, с ним же вернутся события этого потока.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(tag = "do", rename_all = "camelCase", rename_all_fields = "camelCase")]
pub enum Ask {
    Open { id: u64, stream: Stream },
    Stop,
    Pause { on: bool },
    Seek { to: f64 },
    Place { place: Place },
    /// `None` выключает субтитры.
    Track { kind: TrackKind, id: Option<i64> },
    /// 0..=100
    Volume { value: f64 },
    Mute { on: bool },
    Speed { value: f64 },
}

/// Сведения о потоке для строки качества.
#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Facts {
    pub video: String,
    pub audio: String,
    pub width: u32,
    pub height: u32,
    pub fps: f64,
    /// Чем декодирует: `d3d11va`, `vaapi`, пусто для процессора.
    pub hwdec: String,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(tag = "is", rename_all = "camelCase", rename_all_fields = "camelCase")]
pub enum News {
    /// Первый кадр на экране.
    Ready { facts: Facts },
    /// `duration` нет у прямого эфира.
    Time { at: f64, duration: Option<f64> },
    Buffering { on: bool },
    Paused { on: bool },
    Tracks { tracks: Vec<Track> },
    Ended,
    Failed { why: String },
}

/// Событие плеера о потоке `id`.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct Event {
    pub id: u64,
    #[serde(flatten)]
    pub news: News,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_page_speaks_camel_case() {
        let ask: Ask = serde_json::from_str(r#"{"do":"open","id":3,"stream":{"url":"http://a/b.ts","live":true}}"#).unwrap();
        assert_eq!(ask, Ask::Open { id: 3, stream: Stream { url: "http://a/b.ts".into(), live: true, ..Default::default() } });
        let off: Ask = serde_json::from_str(r#"{"do":"track","kind":"subtitle","id":null}"#).unwrap();
        assert_eq!(off, Ask::Track { kind: TrackKind::Subtitle, id: None });
        let e = Event { id: 3, news: News::Buffering { on: true } };
        assert_eq!(serde_json::to_string(&e).unwrap(), r#"{"id":3,"is":"buffering","on":true}"#);
    }
}
