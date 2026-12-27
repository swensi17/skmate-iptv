//! Один поток за раз: новый канал открывается, только когда mpv отпустил прошлый, так что у провайдера одно подключение.
use crate::{mpv::{Mpv, MpvEvent}, why::why};
use skmate_types::{
    journal::note,
    player::{Ask, Event, Facts, News, Stream, Track, TrackKind},
};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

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
    // Раньше, чем сдастся страница: тогда известна причина.
    ("network-timeout", "10"),
    // Последний кадр остаётся: фильм можно отмотать назад с конца, а у эфира нет чёрной вспышки.
    ("keep-open", "yes"),
    ("keep-open-pause", "no"),
];
/// Перемотка дольше этого показывает ожидание.
const SLOW_SEEK: Duration = Duration::from_millis(400);
/// Сервер принял подключение и молчит. Чуть раньше `network-timeout`: тот причины не называет, а curl его не слушает.
const SILENCE: Duration = Duration::from_secs(9);
/// Журнал mpv приходит после события об ошибке, а причина в нём.
const LAST_WORDS: Duration = Duration::from_millis(60);
/// Столько строк журнала mpv хранится и пишется на одно открытие.
const LINES: usize = 40;

#[derive(Default)]
struct Now {
    /// Номер потока у страницы и его запись у mpv.
    asked: u64,
    entry: Option<i64>,
    live: bool,
    /// mpv взялся за эту запись: всё, что пришло раньше, было о прошлой.
    started: bool,
    ready: bool,
    ended: bool,
    opened: Option<Instant>,
    /// Не открылось: что сказал mpv и когда. Странице это уйдёт вместе с причиной.
    failed: Option<(String, Instant)>,
    seek: Option<Instant>,
    /// О долгой перемотке странице уже сказано.
    slow: bool,
    log: Vec<String>,
}

pub struct Player {
    mpv: Arc<Mpv>,
    now: Arc<Mutex<Now>>,
}

fn yes(on: bool) -> &'static str {
    if on { "yes" } else { "no" }
}

impl Player {
    /// `surface`: настройки mpv, которых просит место для картинки. `tell` зовётся из потока плеера.
    pub fn new(surface: &[(&str, &str)], tell: impl Fn(Event) + Send + 'static) -> Result<Self, String> {
        let options: Vec<_> = COMMON.iter().chain(surface).copied().collect();
        let mpv = Arc::new(Mpv::new(&options)?);
        for key in ["time-pos", "pause", "paused-for-cache", "eof-reached", "track-list/count", "aid", "sid"] {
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

    /// Чем и как играет сейчас: для журнала и проверки, без адреса.
    pub fn report(&self) -> String {
        ["current-vo", "hwdec-current", "current-ao", "volume", "mute", "pause", "aid", "sid", "time-pos", "keepaspect", "osd-dimensions/w", "osd-dimensions/h", "frame-drop-count"]
            .iter()
            .map(|k| format!("{k}={}", self.mpv.get(k).unwrap_or_default()))
            .collect::<Vec<_>>()
            .join(" ")
    }

    /// Из `Place` здесь берётся только `fill`: картинку ставит `surface`.
    pub fn ask(&self, ask: Ask) -> Result<(), String> {
        let m = &self.mpv;
        match ask {
            Ask::Open { id, stream } => self.open(id, &stream),
            Ask::Stop => {
                *self.lock() = Now::default();
                m.command(&["stop"]).map(drop)
            }
            Ask::Pause { on } => m.set("pause", yes(on)),
            Ask::Seek { to } => {
                let mut now = self.lock();
                m.command(&["seek", &to.max(0.0).to_string(), "absolute"])?;
                now.seek = Some(Instant::now());
                now.ended = false;
                drop(now);
                // Поток плеера ждёт событие без срока, а о долгой перемотке надо сказать вовремя.
                m.wake();
                Ok(())
            }
            Ask::Track { kind, id } => {
                let key = if kind == TrackKind::Audio { "aid" } else { "sid" };
                m.set(key, &id.map_or("no".into(), |i| i.to_string()))
            }
            Ask::Volume { value } => m.set("volume", &value.clamp(0.0, 100.0).to_string()),
            Ask::Mute { on } => m.set("mute", yes(on)),
            Ask::Speed { value } => m.set("speed", &value.clamp(0.25, 4.0).to_string()),
            Ask::Place { place } => m.set("keepaspect", yes(!place.fill)),
        }
    }

    fn lock(&self) -> std::sync::MutexGuard<'_, Now> {
        self.now.lock().unwrap_or_else(|e| e.into_inner())
    }

    fn open(&self, id: u64, s: &Stream) -> Result<(), String> {
        let m = &self.mpv;
        let mut now = self.lock();
        *now = Now { asked: id, live: s.live, opened: Some(Instant::now()), ..Default::default() };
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
        // Запись передачи, которая ещё идёт, выглядит как эфир: без этого она открывается у своего конца.
        let _ = m.set("demuxer-lavf-o", if s.live { "" } else { "live_start_index=0" });
        m.set("start", &s.start.map_or("none".into(), |v| v.to_string()))?;
        m.set("mute", yes(s.muted))?;
        m.set("pause", "no")?;
        // Выбор дорожки на прошлом канале к этому не относится. Субтитры включает только человек.
        m.set("aid", "auto")?;
        m.set("sid", "no")?;
        note("player", &format!("open {}", s.url));
        now.entry = m.command(&["loadfile", &s.url, "replace"])?;
        Ok(())
    }
}

fn listen(mpv: &Mpv, now: &Mutex<Now>, tell: impl Fn(Event)) {
    let mut told = Instant::now();
    loop {
        let left = now.lock().unwrap_or_else(|e| e.into_inner()).left();
        let event = mpv.wait(left.map_or(-1.0, |d| d.as_secs_f64()));
        let mut n = now.lock().unwrap_or_else(|e| e.into_inner());
        let id = n.asked;
        let say = |news| if id != 0 { tell(Event { id, news }) };
        if n.seek_left().is_some_and(|d| d.is_zero()) {
            n.slow = true;
            say(News::Buffering { on: true });
        }
        if n.failed.as_ref().is_some_and(|(_, at)| at.elapsed() >= LAST_WORDS)
            && let Some((said, _)) = n.failed.take()
        {
            say(News::Failed { why: why(&said, &n.log) });
        }
        if n.silence_left().is_some_and(|d| d.is_zero()) {
            n.opened = None;
            // Формат уже известен: данные идут, картинка вот-вот будет.
            if mpv.get("file-format").is_none_or(|f| f.is_empty()) {
                n.ended = true;
                note("player", "silent server");
                let _ = mpv.command(&["stop"]);
                say(News::Failed { why: "network timeout".into() });
            }
        }
        match event {
            MpvEvent::Shutdown => return,
            MpvEvent::Log { level, text } => {
                if n.log.len() < LINES {
                    note("mpv", &format!("{level} {text}"));
                    n.log.push(text);
                }
            }
            MpvEvent::Start { entry } => n.started |= Some(entry) == n.entry,
            MpvEvent::Moved { entry, to } if Some(entry) == n.entry => {
                n.entry = Some(to);
                n.started = false;
            }
            MpvEvent::End { entry, stopped, failed } if Some(entry) == n.entry && !stopped => {
                let ended = std::mem::replace(&mut n.ended, true);
                n.ready = false;
                match failed {
                    Some(said) => n.failed = Some((said, Instant::now())),
                    None if !ended => say(News::Ended),
                    None => {}
                }
            }
            MpvEvent::Restart if n.started && !n.ready => {
                n.ready = true;
                n.seek = None;
                let facts = facts(mpv);
                note("player", &format!("ready {facts:?} ao={}", mpv.get("current-ao").unwrap_or_default()));
                say(News::Ready { facts });
                say(News::Tracks { tracks: tracks(mpv) });
            }
            // Картинка с нового места: до этого часы показывали бы старое.
            MpvEvent::Restart if n.started => {
                n.seek = None;
                if std::mem::take(&mut n.slow) {
                    say(News::Buffering { on: false });
                }
                if let Some(at) = mpv.number("time-pos") {
                    told = Instant::now();
                    say(time(mpv, &n, at));
                }
            }
            MpvEvent::Property { name, value } if n.ready => match name.as_str() {
                // Чаще двух раз в секунду странице не нужно.
                "time-pos" if n.seek.is_none() && told.elapsed().as_millis() >= 500 => {
                    if let Some(at) = value.and_then(|v| v.parse().ok()) {
                        told = Instant::now();
                        say(time(mpv, &n, at));
                    }
                }
                "pause" => say(News::Paused { on: value.as_deref() == Some("yes") }),
                "paused-for-cache" => say(News::Buffering { on: value.as_deref() == Some("yes") }),
                "eof-reached" if value.as_deref() == Some("yes") && !n.ended => {
                    n.ended = true;
                    note("player", "ended");
                    say(News::Ended);
                }
                "track-list/count" | "aid" | "sid" => say(News::Tracks { tracks: tracks(mpv) }),
                _ => {}
            },
            _ => {}
        }
    }
}

impl Now {
    /// Через сколько проснуться, даже если mpv молчит.
    fn left(&self) -> Option<Duration> {
        let words = self.failed.as_ref().map(|(_, at)| LAST_WORDS.saturating_sub(at.elapsed()));
        [self.seek_left(), self.silence_left(), words].into_iter().flatten().min()
    }

    fn silence_left(&self) -> Option<Duration> {
        self.opened.filter(|_| self.entry.is_some() && !self.ready && !self.ended).map(|at| SILENCE.saturating_sub(at.elapsed()))
    }

    /// Сколько ещё молчать о перемотке.
    fn seek_left(&self) -> Option<Duration> {
        self.seek.filter(|_| self.ready && !self.slow).map(|at| SLOW_SEEK.saturating_sub(at.elapsed()))
    }
}

fn time(mpv: &Mpv, now: &Now, at: f64) -> News {
    News::Time { at, duration: if now.live { None } else { mpv.number("duration").filter(|d| *d > 0.0) } }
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
