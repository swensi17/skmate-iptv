//! Страница ↔ `skmate-data`. Адреса провайдеров страница открывает через свою схему `net` (см. `ui/bridge/data.js`).
use percent_encoding::percent_decode_str;
use skmate_data::net::{self, Block, Head, Request};
use skmate_types::{Fail, journal::note};
use tauri::{Builder, Wry, http};

pub const BRIDGE: &str = include_str!("../../ui/bridge/data.js");

pub fn register(b: Builder<Wry>) -> Builder<Wry> {
    b.register_asynchronous_uri_scheme_protocol("net", |_, ask, answer| {
        let what = ask.uri().path().trim_matches('/').to_owned();
        let query = percent_decode_str(ask.uri().query().unwrap_or_default()).decode_utf8_lossy().into_owned();
        tauri::async_runtime::spawn(async move { answer.respond(reply(&what, &query).await) });
    })
}

/// `open?{запрос}`, `next?{id}`, `drop?{id}`.
async fn reply(what: &str, query: &str) -> http::Response<Vec<u8>> {
    match what {
        "open" => match serde_json::from_str::<Request>(query) {
            Err(_) => pack(None, Err(Fail::Invalid("request".into()))),
            Ok(r) => {
                let url = r.url.clone();
                match net::open(r).await {
                    Ok((head, first)) => pack(Some(head), Ok(first)),
                    Err(e) => {
                        note("net", &format!("{url} {e}"));
                        pack(None, Err(e))
                    }
                }
            }
        },
        // К имени загрузки страница дописывает номер части, чтобы адреса не повторялись.
        "next" => pack(None, net::next(query.split('/').next().unwrap_or_default()).await),
        "drop" => {
            net::cancel(query);
            pack(None, Ok(Block::default()))
        }
        _ => pack(None, Err(Fail::Unsupported("path".into()))),
    }
}

/// Сведения об ответе стоят в самом теле: длина (4 байта), JSON, байты. Так они не зависят от того,
/// какие статусы и заголовки движок страницы пропускает у своих схем.
fn pack(head: Option<Head>, block: Result<Block, Fail>) -> http::Response<Vec<u8>> {
    let mut about = serde_json::Map::new();
    if let Some(h) = head {
        about.insert("status".into(), h.status.into());
        about.insert("url".into(), h.url.into());
        about.insert("headers".into(), serde_json::json!(h.headers));
    }
    let bytes = match block {
        Ok(b) => {
            about.insert("more".into(), b.more.into());
            b.body
        }
        Err(e) => {
            about.insert("fail".into(), if matches!(&e, Fail::Network(why) if why == "timeout") { "timeout" } else { "network" }.into());
            vec![]
        }
    };
    let about = serde_json::Value::Object(about).to_string().into_bytes();
    let mut body = Vec::with_capacity(4 + about.len() + bytes.len());
    body.extend_from_slice(&(about.len() as u32).to_be_bytes());
    body.extend_from_slice(&about);
    body.extend_from_slice(&bytes);
    http::Response::builder()
        .header("Content-Type", "application/octet-stream")
        .header("Access-Control-Allow-Origin", "*")
        .header("Cache-Control", "no-store")
        .body(body)
        .unwrap_or_default()
}
