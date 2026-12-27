//! Плейлисты, каналы и программа. Поля названы как в веб-версии (`packages/core/src/m3u`), чтобы отдавать странице без перевода.
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

/// Откуда берётся список каналов.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "type", rename_all = "camelCase", rename_all_fields = "camelCase")]
pub enum Source {
    M3u { url: String },
    File { path: String },
    Xtream { server: String, user: String, password: String },
    Stalker { portal: String, mac: String },
}

/// Архив канала, как его описывает плейлист.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Catchup {
    /// `default`, `shift`, `flussonic`, `xc` и другие.
    pub kind: String,
    pub days: u32,
    pub source: String,
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Channel {
    pub id: String,
    pub name: String,
    pub url: String,
    pub group: String,
    pub logo: String,
    pub tvg_id: String,
    pub tvg_name: String,
    pub number: Option<u32>,
    pub catchup: Option<Catchup>,
    pub headers: BTreeMap<String, String>,
}

/// Передача: время в миллисекундах от 1970 года, как на странице.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Programme {
    pub start: i64,
    pub stop: i64,
    pub title: String,
    pub desc: Option<String>,
    pub category: Option<String>,
    pub icon: Option<String>,
}
