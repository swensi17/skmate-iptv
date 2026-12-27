//! Один поток за раз: новый канал открывается, только когда mpv отпустил прошлый, так что у провайдера одно подключение.
use crate::mpv::{Mpv, MpvEvent};
use skmate_types::{
    journal::note,
    player::{Ask, Event, Facts, News, Stream, Track, TrackKind},
};
use std::sync::{Arc, Mutex};

const COMMON: &[(&str, &str)] = &[
    ("hwdec", "auto-safe"),
    ("force-window", "no"),
    ("input-default-bindings", "no"),
    ("input-vo-keyboard", "no"),
    ("osc", "no"),
    ("ytdl", "no"),
    ("load-scripts", "no"),
    ("config", "no"),
    ("audio-client-name", "SkMate IPTV"),
    // Нет звуковой карты или её вынули: канал идёт дальше без звука.
    ("audio-fallback-to-null", "yes"),
    ("cache", "yes"),
    ("demuxer-max-bytes", "48MiB"),
    ("demuxer-max-back-bytes", "8MiB"),
    ("network-timeout", "15"),
];

#[derive(Default)]
struct Now {
    /// Номер потока у страницы и его запись у mpv.
    asked: u64,
    entry: Option<i64>,
    ready: bool,
}

pub struct Player {
    mpv: Arc<Mpv>,
    now: Arc<Mutex<Now>>,
}

impl Player {
    /// `surface`: настройки mpv, которых просит место для картинки. `tell` зовётся из потока плеера.
    pub fn new(surface: &[(&str, &str)], tell: impl Fn(Event) + Send + 'static) -> Result<Self, String> {
        let options: Vec<_> = COMMON.iter().chain(surface).copied().collect();
        let mpv = Arc::new(Mpv::new(&options)?);
        for key in ["time-pos", "duration", "pause", "paused-for-cache", "track-list/count", "aid", "sid"] {
            mpv.observe(key);
        }
        let now = Arc::new(Mutex::new(Now::default()));
        let (m, n) = (mpv.clone(), now.clone());
        std::thread::Builder::new().name("player".into()).spawn(move || listen(&m, &n, tell)).map_err(|e| e.to_string())?;
        Ok(Self { mpv, now })
    }

    pub fn mpv(&self) -> Arc<Mpv> {
        self.mpv.clone()
    }

    /// `Place` здесь не разбирается: картинку ставит `surface`.
    pub fn ask(&self, ask: Ask) -> Result<(), String> {
        let m = &self.mpv;
        let on = |v: bool| if v { "yes" } else { "no" };
        match ask {
            Ask::Open { id, stream } => self.open(id, &stream),
            Ask::Stop => {
                *self.lock() = Now::default();
                m.command(&["stop"]).map(drop)
            }
            Ask::Pause { on: v } => m.set("pause", on(v)),
            Ask::Seek { to } => m.command(&["seek", &to.to_string(), "absolute"]).map(drop),
            Ask::Track { kind, id } => {
                let key = if kind == TrackKind::Audio { "aid" } else { "sid" };
                m.set(key, &id.map_or("no".into(), |i| i.to_string()))
            }
            Ask::Volume { value } => m.set("volume", &value.clamp(0.0, 100.0).to_string()),
            Ask::Mute { on: v } => m.set("mute", on(v)),
            Ask::Speed { value } => m.set("speed", &value.clamp(0.25, 4.0).to_string()),
            Ask::Place { .. } => Ok(()),
        }
    }

    fn lock(&self) -> std::sync::MutexGuard<'_, Now> {
        self.now.lock().unwrap_or_else(|e| e.into_inner())
    }

    fn open(&self, id: u64, s: &Stream) -> Result<(), String> {
        let m = &self.mpv;
        let mut now = self.lock();
        *now = Now { asked: id, ..Default::default() };
        let header = |name: &str| s.headers.iter().find(|(k, _)| k.eq_ignore_ascii_case(name)).map(|(_, v)| v.as_str());
        m.set("user-agent", header("user-agent").unwrap_or("SkMate IPTV"))?;
        m.set("referrer", header("referer").unwrap_or(""))?;
        let others: Vec<_> = s
            .headers
            .iter()
            .filter(|(k, _)| !k.eq_ignore_ascii_case("user-agent") && !k.eq_ignore_ascii_case("referer"))
            .map(|(k, v)| format!("{k}: {}", v.replace('\\', "\\\\").replace(',', "\\,")))
            .collect();
        m.set("http-header-fields", &others.join(","))?;
        m.set("start", &s.start.map_or("none".into(), |v| v.to_string()))?;
        m.set("mute", if s.muted { "yes" } else { "no" })?;
        m.set("pause", "no")?;
        note("player", &format!("open {}", s.url));
        now.entry = m.command(&["loadfile", &s.url, "replace"])?;
        Ok(())
    }
}

fn listen(mpv: &Mpv, now: &Mutex<Now>, tell: impl Fn(Event)) {
    let mut told = std::time::Instant::now();
    loop {
        let event = mpv.wait(-1.0);
        let mut n = now.lock().unwrap_or_else(|e| e.into_inner());
        let id = n.asked;
        let say = |news| if id != 0 { tell(Event { id, news }) };
        match event {
            MpvEvent::Shutdown => return,
            MpvEvent::Log { level, text } => note("mpv", &format!("{level} {text}")),
            MpvEvent::End { entry, stopped, failed } if Some(entry) == n.entry && !stopped => {
                n.ready = false;
                match failed {
                    Some(why) => {
                        note("player", &format!("failed {why}"));
                        say(News::Failed { why });
                    }
                    None => say(News::Ended),
                }
            }
            MpvEvent::Restart if !n.ready => {
                n.ready = true;
                let facts = facts(mpv);
                note("player", &format!("ready {facts:?}"));
                say(News::Ready { facts });
                say(News::Tracks { tracks: tracks(mpv) });
            }
            MpvEvent::Property { name, value } if n.ready => match name.as_str() {
                // Чаще двух раз в секунду странице не нужно.
                "time-pos" if told.elapsed().as_millis() >= 500 => {
                    told = std::time::Instant::now();
                    if let Some(at) = value.and_then(|v| v.parse().ok()) {
                        say(News::Time { at, duration: mpv.number("duration").filter(|d| *d > 0.0) });
                    }
                }
                "pause" => say(News::Paused { on: value.as_deref() == Some("yes") }),
                "paused-for-cache" => say(News::Buffering { on: value.as_deref() == Some("yes") }),
                "track-list/count" | "aid" | "sid" => say(News::Tracks { tracks: tracks(mpv) }),
                _ => {}
            },
            _ => {}
        }
    }
}

fn facts(mpv: &Mpv) -> Facts {
    let s = |k: &str| mpv.get(k).unwrap_or_default();
    let n = |k: &str| mpv.number(k).unwrap_or_default();
    Facts {
        video: s("video-format"),
        audio: s("audio-codec-name"),
        width: n("width") as u32,
        height: n("height") as u32,
        fps: n("container-fps"),
        hwdec: Some(s("hwdec-current")).filter(|v| v != "no").unwrap_or_default(),
    }
}

fn tracks(mpv: &Mpv) -> Vec<Track> {
    let count = mpv.number("track-list/count").unwrap_or_default() as usize;
    (0..count)
        .filter_map(|i| {
            let get = |k: &str| mpv.get(&format!("track-list/{i}/{k}"));
            let kind = match get("type")?.as_str() {
                "audio" => TrackKind::Audio,
                "sub" => TrackKind::Subtitle,
                _ => return None,
            };
            Some(Track {
                kind,
                id: get("id")?.parse().ok()?,
                label: get("title").unwrap_or_default(),
                lang: get("lang").unwrap_or_default(),
                selected: get("selected").as_deref() == Some("yes"),
            })
        })
        .collect()
}

impl Drop for Player {
    fn drop(&mut self) {
        // Поток плеера держит mpv: без выхода он ждал бы события вечно.
        let _ = self.mpv.command(&["quit"]);
        self.mpv.wake();
    }
}
