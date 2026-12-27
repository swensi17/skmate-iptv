import type { DrmChannel, DrmData, DrmDetails, DrmEvent, DrmHost, DrmNow, DrmPlay, DrmProgramme, DrmTrack } from "../contract";
import type { KeyName } from "../keys";
import type { FromApp, ProgrammeRow, ToApp } from "./protocol";

const DAY = 86400000;
/** Programmes of this many channels are kept at hand. */
const NOW_KEPT = 600;
const programme = (r: ProgrammeRow | null): DrmProgramme | null => (r ? { start: r[0], stop: r[1], title: r[2], archive: r[3] === 1 } : null);

export interface AndroidHost {
  host: DrmHost;
  /** A text from the app. */
  take(text: string): void;
  /** The app has introduced itself: the design may be put on the screen. */
  greeted(): boolean;
}

/**
 * The design's contract over a message port. The app sends its state as it changes and the page keeps the last of it,
 * so every question of the design is answered at once, and only actions go back.
 */
export function makeAndroidHost(send: (text: string) => void, on: { key(k: KeyName, down: boolean, repeat: boolean): void; suspend(on: boolean): void; hello(): void }): AndroidHost {
  let listeners: Array<(e: DrmEvent) => void> = [];
  let data: DrmData = { channels: [], categories: [], playlists: [], loading: true };
  let coming: DrmChannel[] = [];
  let days: Record<string, number> = {};
  let play: DrmPlay = { phase: "idle", id: null, category: "~all", paused: false, archive: null };
  let moment = 0, momentAt = 0;
  let now: Record<string, DrmNow> = {};
  let known: string[] = [];
  let hello: Extract<FromApp, { t: "hello" }> | null = null;
  let prefs: string | null = null;
  let asked: { id: string; done: (list: readonly DrmProgramme[]) => void } | null = null;
  let n = 0;
  let size = 1, popup = 1;
  let onDetails: { n: number; done: (d: DrmDetails) => void } | null = null;
  let onGrid: { n: number; done: (id: string, list: readonly DrmProgramme[]) => void } | null = null;
  let onTracks: { n: number; done: (l: readonly DrmTrack[]) => void } | null = null;
  let onZoom: { n: number; done: (name: string) => void } | null = null;
  const out = (m: ToApp): void => send(JSON.stringify(m));
  const tell = (e: DrmEvent): void => listeners.forEach((f) => f(e));

  const take = (m: FromApp): void => {
    switch (m.t) {
      case "hello": hello = m; prefs = m.prefs; on.hello(); return;
      case "channels": {
        if (m.from === 0) { coming = []; days = {}; }
        m.list.forEach((r) => { coming.push({ id: r[0], name: r[1], logo: r[2] || undefined, days: r[3] }); days[`$${r[0]}`] = r[3]; });
        return; // shown with the lists that follow
      }
      case "lists":
        data = { channels: coming, categories: m.categories, playlists: m.playlists, loading: m.loading, error: m.error };
        tell("data");
        return;
      case "play":
        play = Object.assign({}, m.play, { archive: programme(m.play.archive) });
        moment = m.moment; momentAt = Date.now() - Math.max(0, Math.min(2000, Date.now() - m.at));
        tell("play");
        return;
      case "now": {
        let changed = false;
        Object.keys(m.list).forEach((id) => {
          const r = m.list[id] as [ProgrammeRow | null, ProgrammeRow | null];
          const next: DrmNow = { now: programme(r[0]), next: programme(r[1]) };
          if (JSON.stringify(now[`$${id}`]) === JSON.stringify(next)) return;
          if (!now[`$${id}`]) known.push(`$${id}`);
          now[`$${id}`] = next;
          changed = true;
        });
        while (known.length > NOW_KEPT) delete now[known.shift() as string];
        if (changed) tell("guide");
        return;
      }
      case "day": if (asked && asked.id === m.id) asked.done(m.list.map((r) => programme(r) as DrmProgramme)); return;
      case "details": if (onDetails && onDetails.n === m.n) onDetails.done({ text: m.text, poster: m.poster, next: m.next ? m.next.map((r) => programme(r) as DrmProgramme) : undefined }); return;
      case "grid": if (onGrid && onGrid.n === m.n) onGrid.done(m.id, m.list.map((r) => programme(r) as DrmProgramme)); return;
      case "tracks": if (onTracks && onTracks.n === m.n) onTracks.done(m.list); return;
      case "zoom": if (onZoom && onZoom.n === m.n) onZoom.done(m.name); return;
      case "key": on.key(m.key, m.down, m.repeat); return;
      case "suspend":
        if ((m.text || size) !== size || (m.popup || popup) !== popup) { size = m.text || size; popup = m.popup || popup; tell("look"); }
        on.suspend(m.on);
        return;
      default:
    }
  };

  const host: DrmHost = {
    data: () => data, play: () => play,
    moment() { return play.archive || play.paused ? moment + (play.paused ? 0 : Date.now() - momentAt) : moment > 0 && play.id ? moment + Date.now() - momentAt : Date.now(); },
    on(f) { listeners = listeners.concat([f]); return () => { listeners = listeners.filter((x) => x !== f); }; },
    now: (id) => now[`$${id}`],
    want: (ids) => out({ t: "want", ids: ids.slice() }),
    day(id, done) { asked = { id, done }; out({ t: "day", id }); },
    details(id, p, done) { onDetails = { n: ++n, done }; out({ t: "details", n, id, start: p.start, title: p.title }); },
    last: () => (hello ? hello.last : null),
    get again() { return !!hello && !!hello.again; },
    open: (id, category) => out({ t: "open", id, category }),
    openAt(id, at, exact) {
      const keeps = days[`$${id}`] || 0;
      if (keeps <= 0 || at < Date.now() - keeps * DAY || at >= Date.now()) return false;
      out({ t: "openAt", id, at, exact });
      return true;
    },
    live: () => out({ t: "live" }), pause: (p) => out({ t: "pause", on: p }), restart: () => out({ t: "restart" }),
    zoom(done) { onZoom = { n: ++n, done }; out({ t: "zoom", n }); },
    tracks(kind, done) { onTracks = { n: ++n, done }; out({ t: "tracks", n, kind }); },
    pickTrack: (kind, id) => out({ t: "pickTrack", kind, id }),
    picture: (box, open) => out({ t: "picture", box, open, width: window.innerWidth, height: window.innerHeight }),
    move: (key, id, before) => out({ t: "move", key, id, before }), moveCategory: (key, before) => out({ t: "moveCategory", key, before }),
    hide: (id) => out({ t: "hide", id }), hideCategory: (key) => out({ t: "hideCategory", key }), search: () => out({ t: "search" }),
    grid(ids, from, to, done) { onGrid = { n: ++n, done }; out({ t: "grid", n, ids: ids.slice(), from, to }); },
    favorite: (id) => out({ t: "favorite", id }), playlist: (id) => out({ t: "playlist", id }), reload: () => out({ t: "reload" }),
    loadPrefs: () => prefs, savePrefs(text) { prefs = text; out({ t: "prefs", text }); },
    language: () => (hello ? hello.language : "en"),
    text: () => size, popup: () => popup,
    colours: false, // most boxes have none: they are named once one is pressed
    settings: (page) => out({ t: "settings", page }), leave: () => out({ t: "leave" }), exit: () => out({ t: "exit" }),
    ready: () => out({ t: "ready" }), failed: (message) => out({ t: "failed", message }),
  };
  return { host, take: (text) => take(JSON.parse(text) as FromApp), greeted: () => hello !== null };
}
