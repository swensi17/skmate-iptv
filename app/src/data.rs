//! Страница ↔ `skmate-data`. Адреса провайдеров страница открывает через свою схему `net` (см. `ui/bridge/data.js`).
use skmate_data::net::{self, Request};
use skmate_types::journal::note;
use tauri::{Builder, Wry, http};

pub const BRIDGE: &str = include_str!("../../ui/bridge/data.js");

pub fn register(b: Builder<Wry>) -> Builder<Wry> {
    b.register_asynchronous_uri_scheme_protocol("net", |_, ask, answer| {
        let query = ask.uri().query().unwrap_or_default().to_owned();
        tauri::async_runtime::spawn(async move { answer.respond(reply(&query).await) });
    })
}

async fn reply(query: &str) -> http::Response<Vec<u8>> {
    let json = percent_encoding::percent_decode_str(query).decode_utf8_lossy().into_owned();
    let open = http::Response::builder().header("Access-Control-Allow-Origin", "*").header("Access-Control-Expose-Headers", "*").header("Cache-Control", "no-store");
    let made = match serde_json::from_str::<Request>(&json) {
        Err(_) => open.status(400).body(vec![]),
        Ok(r) => {
            let url = r.url.clone();
            match net::fetch(r).await {
                Ok(a) => a.headers.iter().fold(open.status(a.status), |b, (k, v)| b.header(k, v)).body(a.body),
                // Страница узнаёт обрыв сети по этому заголовку: ответа с таким статусом сервер дать не мог.
                Err(e) => {
                    note("net", &format!("{url} {e}"));
                    open.status(502).header("X-Net-Fail", "1").body(vec![])
                }
            }
        }
    };
    made.unwrap_or_default()
}
