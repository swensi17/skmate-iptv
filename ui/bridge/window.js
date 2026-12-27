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
addEventListener("resize", () => { read(); });

window.skmateDesktop = {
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

addEventListener("keydown", (e) => {
  if (e.key !== "F11" && !(e.altKey && e.key === "Enter")) return;
  e.preventDefault();
  e.stopImmediatePropagation();
  toggle();
}, true);
