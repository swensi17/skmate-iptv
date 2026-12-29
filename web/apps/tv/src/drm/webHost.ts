import { hasArchive, type Channel } from "@skmate/core";
import { FAV, type DrmBox, type DrmDetails, type DrmEvent, type DrmHost, type DrmNow, type DrmPlay, type DrmProgramme, type DrmTrack, type DrmTrackKind } from "@skmate/drm";
import type { Programme } from "@skmate/epg";
import { OLD_TV } from "../platform/oldTv";
import { resumeMoment, SCRUB_FROM } from "../state/archiveResume";
import { hideCategory, loadCategories, saveCategories } from "../state/categories";
import { editKey } from "../state/channelEdits";
import { FAV_ORDER, loadChannelOrder, mergeOrder, saveChannelOrder } from "../state/channelOrder";
import { scrubUrl } from "../state/leftArchive";
import { lookupArt, loadPoster, peekArt } from "../state/tmdb";
import { openedAt } from "../views/archiveSeek";
import { dataMaker, type WebState } from "./data";

/** The picture's side: DrmPicture draws the video and answers these. */
export interface Picture {
  play: Omit<DrmPlay, "category">;
  /** The programme's address on the screen, for a recording. */
  url: string | null;
  moment(): number;
  /** Winds inside the recording that plays; false when it must be opened again. */
  wind(to: number): boolean;
  pause(on: boolean): void;
  restart(): void;
  zoom(): string;
  tracks(kind: DrmTrackKind): DrmTrack[];
  pickTrack(kind: DrmTrackKind, id: string | null): void;
}

export interface WebActions {
  play(c: Channel, list: readonly Channel[], category: string): void;
  archive(c: Channel, p: Programme, url: string): void;
  live(): void;
  favorite(c: Channel): void;
  hide(c: Channel): void;
  /** The order of the channels or the categories was changed in the storage. */
  arranged(): void;
  playlist(id: string): void;
  reload(): void;
  settings(page: "all" | "playlists"): void;
  leave(): void;
  exit(): void;
  ready(): void;
  failed(message: string): void;
  /** The channel to start with and its category, once; null when the list should open. */
  last(): { channel: Channel; category: string } | null;
  box(b: DrmBox | null): void;
  loadPrefs(): string | null;
  savePrefs(text: string): void;
  language(): string;
  text(): number;
  popup(): number;
  window(): number;
  rows(): number;
  colours: boolean;
}

const IDLE: Omit<DrmPlay, "category"> = { phase: "idle", id: null, paused: false, archive: null };

/** Opens [c]'s recording from the moment [at]; false when the provider keeps none there. */
export function openMoment(c: Channel, list: readonly Programme[], at: number, archive: WebActions["archive"]): boolean {
  const found = scrubUrl(c, list, at, Date.now());
  if (!found) return false;
  SCRUB_FROM.set(found.url, openedAt(found.url, at));
  archive(c, found.programme, found.url);
  return true;
}

/** The design's contract over the web app's own state. [picture] is null while nothing plays. */
export function makeWebHost(state: () => WebState, picture: () => Picture | null, category: () => string, act: WebActions): { host: DrmHost; emit(what: DrmEvent): void; programmes(id: string): readonly Programme[] } {
  let listeners: Array<(what: DrmEvent) => void> = [];
  const data = dataMaker(state);
  let byId: { of: readonly Channel[]; map: Map<string, Channel> } | null = null;
  const channel = (id: string): Channel | undefined => {
    const list = state().channels;
    if (!byId || byId.of !== list) { const map = new Map<string, Channel>(); list.forEach((c) => { map.set(c.id, c); }); byId = { of: list, map }; }
    return byId.map.get(id);
  };
  /** The programme asked for last: more of it may still be read from the storage. */
  let asked: { id: string; count: number; done: (list: readonly DrmProgramme[]) => void } | null = null;
  /** The whole programme of one channel, the last asked for; the app's own memory keeps only the hours around now. */
  let whole: { id: string; of: string; list: readonly Programme[] | null } | null = null;
  const programmes = (id: string): readonly Programme[] => (whole && whole.id === id && whole.list) || state().guide.of(id);
  /** Reads it, once for each guide the app has. */
  const read = (id: string): void => {
    const g = state().guide, of = `${state().activeId} ${g.updatedAt} ${g.of(id).length}`;
    if (whole && whole.id === id && whole.of === of) return;
    const mine = whole = { id, of, list: whole && whole.id === id ? whole.list : null };
    g.whole(id).then((list) => {
      if (whole !== mine) return;
      whole.list = list;
      tell();
    }, () => undefined);
  };
  const dayOf = (c: Channel): DrmProgramme[] => {
    const now = Date.now();
    return programmes(c.id).slice().sort((a, b) => a.start - b.start)
      .map((p) => ({ start: p.start, stop: p.stop, title: p.title, archive: p.start <= now && (p.stop > now ? (c.catchupDays ?? 0) > 0 : hasArchive(c, p.start, p.stop, now)) }));
  };
  /** The three programmes that follow the moment [from]. */
  const dayOf2 = (id: string, from: number): DrmProgramme[] =>
    programmes(id).filter((p) => p.start >= from).sort((a, b) => a.start - b.start).slice(0, 10).map((p) => ({ start: p.start, stop: p.stop, title: p.title }));
  const ask = (): void => { if (asked) { tell(); read(asked.id); } };
  const tell = (): void => {
    if (!asked) return;
    const c = channel(asked.id);
    if (!c) return;
    const list = dayOf(c);
    if (list.length === asked.count) return;
    asked.count = list.length;
    asked.done(list);
  };
  const host: DrmHost = {
    data,
    play: () => Object.assign({ category: category() }, picture()?.play ?? IDLE),
    moment: () => picture()?.moment() ?? Date.now(),
    on(f) { listeners = listeners.concat([f]); return () => { listeners = listeners.filter((x) => x !== f); }; },
    now(id): DrmNow | undefined {
      const g = state().guide;
      if (!g.links.has(id)) return undefined;
      const n = g.nowNext(id, Date.now());
      return { now: n.now, next: n.next };
    },
    want: () => undefined, // the app keeps what is on now in memory
    day(id, done) { asked = { id, count: -1, done }; ask(); },
    details(id, p, done) {
      const s = state();
      const out: DrmDetails = { next: dayOf2(id, p.stop) };
      const tell = (): void => done(Object.assign({}, out));
      if (out.next && out.next.length) tell();
      s.guide.describe(id, p).then((text) => { if (text) { out.text = text; tell(); } }, () => undefined);
      if (!s.settings.programmePosters || !s.settings.metadataOn) return;
      const known = peekArt(p.title, s.settings);
      const art = known ? Promise.resolve(known) : lookupArt(p.title, s.settings);
      art.then((a) => (a ? loadPoster(a.posterUrl).then((from) => {
        if (!from) return;
        out.poster = from;
        if (!out.text && a.overview) out.text = a.overview;
        tell();
      }) : undefined)).catch(() => undefined);
    },
    last() { const l = act.last(); return l ? { id: l.channel.id, category: l.category } : null; },
    open(id, key) {
      const c = channel(id);
      if (!c) return;
      const cat = data().categories.filter((x) => x.key === key)[0];
      const all = state().channels;
      const list = cat && cat.items ? cat.items.map((i) => all[i] as Channel) : all;
      act.play(c, list.indexOf(c) >= 0 ? list : all, key);
    },
    openAt(id, at, exact) {
      const c = channel(id);
      if (!c || !((c.catchupDays ?? 0) > 0)) return false;
      const now = Date.now();
      const list = programmes(id);
      if (asked && asked.id !== id) asked = null;
      read(id); // the programmes around it, for what is wound to next
      const p = list.filter((x) => x.start <= at && at < x.stop)[0];
      const from = !exact && p ? resumeMoment(id, p) : at;
      const on = picture();
      // Inside the piece that plays the picture is only wound.
      if (on && on.play.id === id && on.play.archive && on.wind(from)) return true;
      const same = scrubUrl(c, list, from, now);
      if (on && same && on.url === same.url) { on.restart(); return true; }
      return openMoment(c, list, from, act.archive);
    },
    live: () => act.live(),
    pause: (on) => picture()?.pause(on),
    restart: () => picture()?.restart(),
    zoom: (done) => done(picture()?.zoom() ?? ""),
    tracks: (kind, done) => done(picture()?.tracks(kind) ?? []),
    pickTrack: (kind, id) => picture()?.pickTrack(kind, id),
    picture: act.box,
    favorite(id) { const c = channel(id); if (c) act.favorite(c); },
    hide(id) { const c = channel(id); if (c) act.hide(c); },
    move(key, id, before) {
      const cat = data().categories.filter((x) => x.key === key)[0], all = state().channels;
      if (!cat || !cat.items) return;
      const list = cat.items.map((i) => all[i] as Channel), from = list.map((c) => c.id).indexOf(id);
      if (from < 0) return;
      const one = list.splice(from, 1)[0] as Channel, to = before === null ? -1 : list.map((c) => c.id).indexOf(before);
      list.splice(to < 0 ? list.length : to, 0, one);
      const order = loadChannelOrder(), at = key === FAV ? FAV_ORDER : key;
      saveChannelOrder({ ...order, [at]: mergeOrder(order[at], list.map(editKey)) });
      act.arranged();
    },
    moveCategory(key, before) {
      const names = data().categories.map((c) => c.key).filter((k) => k.charAt(0) !== "~" && k !== key);
      const to = before === null ? -1 : names.indexOf(before);
      names.splice(to < 0 ? names.length : to, 0, key);
      const s = state(), was = loadCategories(s.activeId);
      saveCategories({ ...was, order: names.concat(was.order.filter((k) => names.indexOf(k) < 0)) }, s.activeId);
      act.arranged();
    },
    hideCategory(key) { const s = state(); saveCategories(hideCategory(loadCategories(s.activeId), key), s.activeId); act.arranged(); },
    grid(ids, from, to, done) {
      state().guide.need(from, to);
      ids.forEach((id) => { const c = channel(id); if (c) done(id, dayOf(c).filter((p) => p.stop > from && p.start < to)); });
    },
    playlist: act.playlist, reload: act.reload, loadPrefs: act.loadPrefs, savePrefs: act.savePrefs, language: act.language, text: act.text, popup: act.popup, window: act.window, rows: act.rows, colours: act.colours,
    settings: act.settings, leave: act.leave, exit: act.exit, ready: act.ready, failed: act.failed, weak: OLD_TV,
  };
  return { host, programmes, emit(what) { if (what === "guide") ask(); listeners.forEach((f) => f(what)); } };
}
