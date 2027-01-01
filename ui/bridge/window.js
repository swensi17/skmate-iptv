// То, что страница спрашивает у настольной программы: договор в `web/apps/tv/src/state/desktop.ts`.
const ask = window.skmateHost.ask;
const listeners = new Set();
let full = false;

async function read() {
  const now = await ask("fullscreen_get");
  if (now === full) return;
  full = now;
  listeners.forEach((l) => l(full));
}
const toggle = () => ask("fullscreen_set", { on: !full }).then(read);
const watchers = new Set();
const win = (what) => ask("window_ask", { ask: { what } });
const tellWindow = () => win("state").then((is) => watchers.forEach((l) => l(is)));
addEventListener("resize", () => { read(); tellWindow(); });

// Ошибка приходит как { fault, detail }: слова к ней подбирает страница.
const past = (command, args) => ask(command, args).catch((e) => { throw Object.assign(new Error(e?.detail ?? String(e)), { fault: e?.fault ?? "start" }); });

window.skmateDesktop = {
  version: window.skmateProgram.version,
  // Другие версии: `app/src/past.rs`.
  past: {
    byHand: window.skmateProgram.byHand,
    list: () => past("past_list"),
    fetch: async (version, share) => {
      const look = setInterval(() => ask("past_share").then(share, () => undefined), 400);
      try { await past("past_fetch", { version }); } finally { clearInterval(look); }
    },
    drop: () => ask("past_drop"),
    go: () => past("past_go"),
  },
  // Чего программа ещё не умеет, того страница не предлагает.
  can: { record: false, stalker: false, companion: false },
  leave: () => win("close"),
  // Полоса окна нарисована страницей (`views/WindowBar.tsx`): своей у окна нет.
  window: {
    drag: () => win("drag"),
    minimize: () => win("minimize"),
    maximize: () => win("maximize").then(tellWindow),
    close: () => win("close"),
    pin: () => win("pin").then(tellWindow),
    watch: (l) => { watchers.add(l); tellWindow(); return () => watchers.delete(l); },
  },
  toggleFullScreen: toggle,
  isFullScreen: async () => { await read(); return full; },
  onFullScreen: (l) => { listeners.add(l); return () => listeners.delete(l); },
  players: async () => [],
  openInPlayer: async () => false,
  startRecording: async () => false,
  stopRecording: async () => false,
  onRecording: () => () => undefined,
  openRecordings: async () => false,
  revealRecording: async () => false,
  stalkerPlaylist: async () => null,
  startCompanion: () => Promise.reject(new Error("not yet")),
  stopCompanion: async () => true,
  onCompanion: () => () => undefined,
  syncRequest: () => Promise.reject(new Error("not yet")),
};


// ---- Клавиатура: клавиши компьютера переводятся в то, что экраны телевизора уже понимают ----
const typing = (el = document.activeElement) => el instanceof HTMLTextAreaElement || (el instanceof HTMLInputElement && !/^(checkbox|radio|button|range|file)$/.test(el.type));
const player = () => document.querySelector(".player:not(.closing)");
// Дизайн Lite: канал на весь экран, когда его списки закрыты.
const lite = () => { const p = document.querySelector(".drm .d-panel"); return !!p && !p.offsetHeight; };
const over = () => document.querySelector("[data-modal], .st-sheet:not(.out), .tp:not(.out)");
const ours = new WeakSet();
function press(key, repeat = false) {
  for (const type of repeat ? ["keydown"] : ["keydown", "keyup"]) {
    const e = new KeyboardEvent(type, { key, bubbles: true, cancelable: true, repeat });
    ours.add(e);
    (document.activeElement || document.body).dispatchEvent(e);
  }
}
const drop = (e) => { e.preventDefault(); e.stopImmediatePropagation(); };
// Клавиши самого движка страницы: перезагрузка, печать, поиск по тексту и прочее в программе ни к чему.
const browser = (e) => /^F(3|5|7)$/.test(e.key) || ((e.ctrlKey || e.metaKey) && /^Key[FGJOPRSU]$/.test(e.code));

addEventListener("keydown", (e) => {
  if (ours.has(e)) return;
  if (e.key === "F11" || (e.altKey && e.key === "Enter")) { drop(e); if (!e.repeat) toggle(); return; }
  // Один Alt увёл бы ввод в меню окна, которого у программы нет.
  if (e.key === "Alt") { drop(e); return; }
  if (browser(e)) {
    drop(e);
    if (e.code === "KeyF" && !e.repeat && !player() && !over()) document.querySelector('[data-focus="nav-search"]')?.click();
    return;
  }
  if (typing()) return;
  if (e.ctrlKey && e.code === "KeyV") { drop(e); if (!e.repeat) navigator.clipboard?.readText().then((text) => bring({ text }), () => undefined); return; }
  if (e.ctrlKey || e.altKey || e.metaKey) return;
  // Esc в плеере на весь экран: сначала уходит панель (это делает сам плеер), потом весь экран, потом плеер. Удержание не считается.
  if (e.key === "Escape" && full && player() && !over()) {
    if (e.repeat) { drop(e); return; }
    if (!document.querySelector(".tb-hud:not(.out), .vod-upnext")) { drop(e); toggle(); return; }
  }
  if (e.key === "Backspace") { drop(e); press("Escape", e.repeat); return; }
  if (e.key === " " && (player() || lite()) && !over()) { drop(e); if (!e.repeat) press("MediaPlayPause"); return; }
  if (e.key === "+" || e.key === "=") { drop(e); louder(5); return; }
  if (e.key === "-") { drop(e); louder(-5); return; }
  if (e.code === "KeyF") { drop(e); if (!e.repeat) toggle(); return; }
  if (e.code === "KeyM") { drop(e); if (!e.repeat) hush(); }
}, true);
addEventListener("keyup", (e) => { if (e.key === "Alt") drop(e); }, true);
// Пробел, взятый на нажатии, не должен нажать кнопку под курсором, когда его отпустят.
addEventListener("keyup", (e) => { if (e.key === " " && !typing() && (player() || lite()) && !over()) drop(e); }, true);

// ---- Громкость программы: её держит плеер, здесь клавиши, колесо и подпись ----
const mpv = window.skmateMpv;
const louder = (by) => mpv.setVolume(mpv.sound().volume + by);
const hush = () => mpv.setMute(!mpv.sound().mute);
mpv.onSound((s) => dispatchEvent(new CustomEvent("skmate:volume", { detail: s.mute ? 0 : s.volume })));

// ---- Мышь ----
const picture = (e) => { const p = player(); return !!p && p.contains(e.target) && !over() && !e.target.closest("button, a, input, .tb-tiles, .tb-time, .tb-side, .tr-row"); };
let turned = 0;
addEventListener("wheel", (e) => {
  if (e.ctrlKey) { e.preventDefault(); return; } // масштаб страницы
  if (!e.deltaY || !(picture(e) || (lite() && !over()))) return;
  e.preventDefault();
  // Тачпад шлёт мелкие шаги десятками: один шаг громкости на щелчок колеса.
  turned += e.deltaMode === 1 ? e.deltaY * 33 : e.deltaY;
  const steps = Math.trunc(turned / 60);
  if (steps) { turned = 0; louder(-5 * Math.sign(steps)); }
}, { capture: true, passive: false });
addEventListener("dblclick", (e) => { if (picture(e)) toggle(); }, true);
// Кнопка «назад» на мыши.
addEventListener("mouseup", (e) => { if (e.button === 3) { drop(e); press("Escape"); } }, true);
addEventListener("dragstart", (e) => e.preventDefault(), true);

// ---- Плейлист, который бросили в окно или вставили Ctrl+V: страница спросит название и добавит (`views/Bring.tsx`) ----
const bring = (detail) => dispatchEvent(new CustomEvent("skmate:bring", { detail }));
const carries = (e) => [...(e.dataTransfer?.types ?? [])].some((t) => /^(Files|text\/(uri-list|plain))$/.test(t));
// Без этого страница ушла бы на брошенный файл или ссылку.
for (const type of ["dragenter", "dragover"]) addEventListener(type, (e) => { e.preventDefault(); if (e.dataTransfer) e.dataTransfer.dropEffect = carries(e) ? "copy" : "none"; }, true);
addEventListener("drop", (e) => {
  drop(e);
  const file = e.dataTransfer?.files[0];
  const text = e.dataTransfer?.getData("text/uri-list") || e.dataTransfer?.getData("text/plain");
  if (file) bring({ file }); else if (text) bring({ text });
}, true);

// Курсор прячется над каналом, если мышь не двигали.
let still = 0;
const root = () => document.documentElement;
function moved(e) {
  if (e.type === "mousemove" && !e.movementX && !e.movementY) return;
  root().classList.remove("mouse-still");
  clearTimeout(still);
  still = setTimeout(() => { if (player() && !over()) root().classList.add("mouse-still"); }, 3000);
}
for (const type of ["mousemove", "mousedown", "wheel"]) addEventListener(type, moved, { capture: true, passive: true });

addEventListener("DOMContentLoaded", () => {
  const s = document.createElement("style");
  s.textContent = `body{-webkit-user-select:none;user-select:none}
input,textarea{-webkit-user-select:text;user-select:text}
.mouse-still:has(.player:not(.closing)),.mouse-still:has(.player:not(.closing)) *{cursor:none!important}`;
  document.head.appendChild(s);
});
