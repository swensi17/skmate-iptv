// Плеер программы говорит со страницей как плеер Samsung (webapis.avplay): страница это уже умеет, картинка тоже стоит
// под ней. Договор с Rust: `skmate_types::player`.
// Просьбы идут строго по очереди: программа разбирает их параллельно, и «стоп» прошлого канала закрыл бы новый.
let queue = Promise.resolve();
const ask = (what) => {
  const of = id;
  queue = queue.then(() => window.skmateHost.ask("player_ask", { ask: what })).catch((e) => {
    if (what.do === "open" && of === id) failed(String(e)); else console.warn("player", what.do, e);
  });
  return queue;
};

let id = 0;
let url = "";
let headers = {};
let live = true;
let state = "NONE";
let muted = false;
// Громкость программы: одна на все каналы, помнится между запусками. «Без звука» человека отдельно от предпросмотра.
const KEPT = "skmate.desktop.volume";
let sound = { volume: 100, mute: false };
try { sound = { ...sound, ...JSON.parse(localStorage.getItem(KEPT)) }; } catch { /* ещё не меняли */ }
const heard = new Set();
let hushed = false;
let seeks = 0;
let at = 0;
let duration = 0;
let from = null;
let tracks = [];
let facts = null;
let speed = 1;
let listener = {};
let opened = null;
let refused = null;

function failed(why) {
  const no = refused;
  opened = refused = null;
  if (no) no(why); else listener.onerror?.(why);
}

const kinds = { audio: "AUDIO", subtitle: "TEXT" };
const asTrack = (t) => ({ index: t.id, type: kinds[t.kind], extra_info: JSON.stringify({ language: t.lang, name: t.label }) });
const video = () => (facts?.width ? [{ index: 0, type: "VIDEO", extra_info: JSON.stringify({ Width: facts.width, Height: facts.height }) }] : []);

function hush() {
  const now = muted || sound.mute;
  if (now === hushed) return;
  hushed = now;
  ask({ do: "mute", on: now });
}
function setSound(change) {
  const was = sound;
  sound = { ...sound, ...change };
  if (sound.volume !== was.volume) ask({ do: "volume", value: sound.volume });
  hush();
  try { localStorage.setItem(KEPT, JSON.stringify(sound)); } catch { /* до следующего запуска */ }
  heard.forEach((l) => l({ ...sound }));
}

window.skmateMpv = {
  facts: () => facts,
  awake: () => !!lock && !lock.released,
  // Для кнопок и клавиш громкости: docs/pleer.md.
  sound: () => ({ ...sound }),
  setVolume(value) { const volume = Math.round(Math.min(100, Math.max(0, value))); setSound({ volume, mute: volume === 0 ? sound.mute : false }); },
  setMute(on) { setSound({ mute: !!on }); },
  onSound(l) { heard.add(l); return () => heard.delete(l); },
  hear(e) {
    if (e.id !== id) return; // о канале, с которого уже ушли
    switch (e.is) {
      case "ready": {
        facts = e.facts;
        state = "READY";
        const yes = opened;
        opened = refused = null;
        yes?.();
        break;
      }
      case "time": if (seeks) break; at = e.at * 1000; duration = (e.duration ?? 0) * 1000; listener.oncurrentplaytime?.(at); break;
      case "buffering": (e.on ? listener.onbufferingstart : listener.onbufferingcomplete)?.(); break;
      case "paused": if (state === "PLAYING" || state === "PAUSED") state = e.on ? "PAUSED" : "PLAYING"; break;
      case "tracks": tracks = e.tracks; listener.ontracks?.(); break;
      case "ended": listener.onstreamcompleted?.(); break;
      case "failed": failed(e.why); break;
    }
  },
};

window.webapis = window.webapis || {};
window.webapis.avplay = {
  open(u) { this.setSpeed(1); url = u; headers = {}; live = true; state = "IDLE"; at = duration = seeks = 0; from = null; tracks = []; facts = null; },
  close() { this.stop(); state = "NONE"; },
  stop() { if (state !== "NONE" && state !== "IDLE") ask({ do: "stop" }); if (state !== "NONE") state = "IDLE"; id++; opened = refused = null; },
  prepareAsync(yes, no) {
    opened = yes; refused = no; state = "PREPARING"; id++;
    hushed = muted || sound.mute;
    ask({ do: "open", id, stream: { url, headers, live, muted: hushed, start: from } });
  },
  play() { if (state === "PAUSED") ask({ do: "pause", on: false }); state = "PLAYING"; awake(); },
  pause() { state = "PAUSED"; ask({ do: "pause", on: true }); },
  // Пока просьба не дошла, приходит время со старого места.
  seekTo(ms, yes) { at = ms; seeks++; const of = id; ask({ do: "seek", to: ms / 1000 }).then(() => { if (of === id) seeks--; yes?.(); }); },
  getState: () => state,
  getCurrentTime: () => at,
  getDuration: () => duration,
  setListener(l) { listener = l; },
  setDisplayMethod(m) { fill = m === "PLAYER_DISPLAY_MODE_FULL_SCREEN"; place(); },
  // Страница считает в кадре шириной 1920.
  setDisplayRect(x, y, w, h) { box = [x, y, w, h].map((n) => n / 1920); place(); },
  // Чего нет у Samsung: любые заголовки и запись, которая играет с начала, даже если ещё идёт.
  setSource(s) { headers = { ...s.headers }; live = s.live ?? !s.fromStart; },
  setStreamingProperty(name, value) { if (name === "USER_AGENT") headers = { ...headers, "User-Agent": value }; },
  setBufferingParam() {},
  // Скорость фильма. Страница по этому полю понимает, что её можно менять.
  setSpeed(value) { if (value !== speed) { speed = value; ask({ do: "speed", value }); } },
  getSpeed: () => speed,
  setMuted(on) { muted = on; if (state !== "NONE" && state !== "IDLE") hush(); },
  getTotalTrackInfo: () => [...video(), ...tracks.map(asTrack)],
  getCurrentStreamInfo: () => [...video(), ...tracks.filter((t) => t.selected).map(asTrack)],
  setSelectTrack(type, track) { ask({ do: "track", kind: type === "AUDIO" ? "audio" : "subtitle", id: track < 0 ? null : track }); },
};

if (sound.volume !== 100) ask({ do: "volume", value: sound.volume });

// Экран не гаснет, пока идёт канал. На Windows об этом просит систему сам mpv, на Linux он рисует в чужое окно и не может.
// Страница получает такое право только сразу после нажатия, поэтому просит, когда канал заиграл, и при каждом нажатии.
let lock = null;
async function awake() {
  if (!navigator.userAgent.includes("Linux") || !navigator.wakeLock) return;
  const on = state === "PLAYING" && !document.hidden;
  if (on && (!lock || lock.released)) lock = await navigator.wakeLock.request("screen").catch(() => null);
  else if (!on && lock) { const was = lock; lock = null; was.release(); }
}
setInterval(awake, 5000);
for (const type of ["keydown", "mousedown"]) addEventListener(type, () => setTimeout(awake, 100), true);

let box = [0, 0, 1, 0.5625];
let fill = false;
function place() {
  const [x, y, w, h] = box;
  ask({ do: "place", place: { x, y, w, h, fill } });
}

// На месте <object> от Samsung страница Chromium рисует серую заглушку.
addEventListener("DOMContentLoaded", () => {
  const s = document.createElement("style");
  // Там, где под страницей стоит картинка (data-see), карточка с чёрным дном её не закрывает: на Samsung это делают
  // правила data-platform="tizen". Углы скруглены в самом вырезе страницы (videoPlane.ts).
  const card = (name, logo) => `.${name}[data-see]{background:transparent!important}
.${name}[data-see] .${logo}{visibility:hidden}`;
  s.textContent = `object[type="application/avplayer"]{opacity:0}
${card("hp-card", "hp-logo")}
${card("gd-video", "gd-logo")}
${card("sr-frame", "sr-frame-logo")}
.hp-card[data-see] .hp-skeleton{opacity:0;transition:none}`;
  document.head.appendChild(s);
});
