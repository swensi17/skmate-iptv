import { useCallback, useEffect, useMemo, useRef, useState } from "preact/hooks";
import { asKind, guidesInHeader, kindOf, parseM3UChunked, type Channel, type PlaylistKind } from "@skmate/core";
import { t, type Key } from "../i18n";
import { bigGet, cacheAt, cacheDrop, cacheGet, cacheOld, cachePut, cacheStale, fetchPlaylist, hasChannels, playlistDue, PlaylistError } from "./fetchPlaylist";
import { playlistOpener } from "./guideTransport";
import { fileDrop, fileGet, fileKeep, isLocal, localUrl, readPlaylistFile } from "./localFiles";
import { desktop } from "./desktop";
import { note } from "./journal";
import { during } from "../platform/smooth";
import { textOf } from "./textOf";
import { printOf, samePrint, type TextPrint } from "./textPrint";
import { saveHas } from "./films";
import { addPlaylist, updatePlaylist, isStalker, isVportal, xtreamGuide, loadStore, nextActive, normalizeUrl, playlistFromSearch, removePlaylist, saveStore, ALL_PLAYLISTS, joinPlaylists, splitLists, type PlaylistEntry, type PlaylistStore } from "./playlists";

export type Status = { kind: "idle" } | { kind: "loading" } | { kind: "error"; message: string };

const ERRORS: Record<PlaylistError["kind"], Key> = {
  cors: "playlistErrCors",
  network: "playlistErrNetwork", http: "playlistErrHttp", invalid: "playlistErrInvalid", empty: "playlistErrEmpty", timeout: "playlistErrTimeout",
};
/** What to say. A bad certificate looks to an app like no network at all, so an https link that failed names it too (#6426). */
export const errorKey = (e: unknown, url: string): Key => {
  const kind = e instanceof PlaylistError ? e.kind : "network";
  return kind === "network" && /^\s*https:/i.test(url) ? "playlistErrHttps" : ERRORS[kind];
};


const NONE: Channel[] = [];
/** A link that failed is asked again by itself no sooner than this. */
const RETRY_MS = 30 * 60_000;
/** A refused channel asks for the playlist again no sooner than this (its addresses may hold a token that ran out). */
const RECHECK_MS = 5 * 60_000;
/** One in use that did not open is asked again after these, then every half hour: with every playlist update left "at start" it was not asked again at all. */
const RETRIES = [15_000, 60_000, 3 * 60_000, 10 * 60_000, RETRY_MS] as const;

/** The playlists, the one in use and its channels: everything the screens need, nothing about how they look. */
/**
 * [every]: Settings › playlist update (0 never by itself, -1 at each start, else hours). The playlist in use is read
 * again from its link at start (unless never and a copy is kept), whenever [every] hours have passed while open, and
 * at once by [refresh] ("Update now").
 */
export function usePlaylists(every = -1) {
  const [tick, setTick] = useState(0);
  const forced = useRef(false);
  const refresh = useCallback(() => { forced.current = true; setTick((n) => n + 1); }, []);
  /** Bumped when the playlist was read again by "Update now": the guide is downloaded again after it (#668). */
  const [renewed, setRenewed] = useState(0);
  /** Bumped when a link answered with a list of no channels and the kept ones stayed: said in a line, not at the quiet tries after it. */
  const [cameEmpty, setCameEmpty] = useState(0);
  const [store, setStore] = useState<PlaylistStore>(() => {
    const stored = loadStore();
    const fromAddress = typeof location === "undefined" ? null : playlistFromSearch(location.search);
    if (!fromAddress) return stored;
    // The link leaves the address bar at once: it often carries a personal key.
    try { history.replaceState(null, "", location.pathname + (/[?&]msx=1/.test(location.search) ? "?msx=1" : "")); } catch { /* the address just stays as it is */ }
    const list = addPlaylist(stored.list, fromAddress);
    return { list, activeId: list.find((p) => p.url === fromAddress)?.id ?? stored.activeId };
  });
  /** The channels read and whose they are: until the chosen playlist's own come, the ones before it are nobody's (#5450). */
  const [held, setHeld] = useState<{ of: string; list: Channel[] }>({ of: "", list: NONE });
  const [status, setStatus] = useState<Status>({ kind: "idle" });
  const [headerGuides, setHeaderGuides] = useState<string[]>([]);
  /** False while a stored copy is still being read in slices (the first channels show at once); the guide waits for the whole list. */
  // At the start a stored copy is going to be read: the list is not "empty" meanwhile (no "add a playlist" screen flashing before the channels).
  const [loaded, setLoaded] = useState(() => { const a = store.list.find((x) => x.id === store.activeId); return !(a && cacheGet(a.id)); });
  /** The print of the text the channels on screen were read from (the text itself until it is taken): the same text again is not read again. */
  const shownText = useRef<string | TextPrint | null>(null);
  /** Which playlist is on screen, and whether the whole of it: the same one read again must not start over from its first channels. */
  const shownKey = useRef("");
  const whole = useRef(false);
  /** What "All playlists" is made of on screen: a playlist that does not answer keeps its channels. */
  const partsNow = useRef<Array<{ playlist: string; channels: Channel[] }>>([]);
  /** When a playlist last failed to answer: its time to update stays due, and it must not be asked again every ten minutes. */
  const missed = useRef(new Map<string, number>());
  const mayAsk = (id: string) => Date.now() - (missed.current.get(id) ?? 0) >= RETRY_MS;
  const heard = (id: string, ok: boolean) => { if (ok) missed.current.delete(id); else missed.current.set(id, Date.now()); };
  /** Tries by itself after a link that failed, and whether the reading under way is one of them (nothing on screen changes for it). */
  const retry = useRef<{ of: string; n: number; timer: number; now: boolean }>({ of: "", n: 0, timer: 0, now: false });
  const tryLater = (key: string, e: unknown) => {
    const r = retry.current;
    // What another try does not mend: a refusal, a page instead of a list.
    if (e instanceof PlaylistError && (e.kind === "invalid" || e.kind === "cors" || (e.kind === "http" && !/: (429|5\d\d)$/.test(e.message)))) return;
    if (r.of !== key) { r.of = key; r.n = 0; }
    const wait = RETRIES[Math.min(r.n++, RETRIES.length - 1)] as number;
    clearTimeout(r.timer);
    r.timer = window.setTimeout(() => { r.timer = 0; r.now = true; setTick((n) => n + 1); }, wait);
  };
  /** The text being read now, and a count of readings: see [show]. */
  const reading = useRef<{ text: string; live: () => boolean; done: Promise<boolean>; progressive: boolean } | null>(null);
  const readings = useRef(0);

  // The playlists of films are not among the channels (state/films.ts); all there are, when there are no others.
  const { live: lives, films } = useMemo(() => splitLists(store.list), [store.list]);
  const together = store.activeId === ALL_PLAYLISTS && lives.length > 1;
  const active: PlaylistEntry | null = together
    ? { id: ALL_PLAYLISTS, name: t("allPlaylists"), url: ALL_PLAYLISTS }
    : store.list.find((p) => p.id === store.activeId) ?? null;
  /** What "All playlists" is made of: a playlist added, removed or re-linked is read again. */
  const owner = active ? `${active.id}\n${active.url}` : "";
  const mine = held.of === owner;
  const read = mine ? held.list : NONE;
  const members = together ? lives.map((p) => p.url).join("\n") : "";

  useEffect(() => { saveStore(store); }, [store]);

  /** Sorted into channels, films and series as each playlist says; another answer sorts them anew, nothing is read again. */
  const kinds = together ? lives.map((p) => `${p.id}:${p.kind ?? ""}`).join(" ") : kindOf(active?.kind);
  const channels = useMemo(() => {
    if (!together) return asKind(read, kinds as PlaylistKind);
    const of = new Map(lives.map((p) => [p.id, kindOf(p.kind)]));
    return asKind(read, (c) => of.get(c.id.slice(c.id.lastIndexOf("@") + 1)) ?? "auto");
  }, [read, kinds, together]);

  /**
   * Reads [text] in short slices (the keys and the picture stay smooth) and puts the whole list on screen at the end.
   * With [progressive] the first channels appear while the rest is read (a stored copy shown at start); otherwise the
   * list on screen stays until the new one is ready. Resolves false when [live] turned false (another playlist chosen).
   */
  const show = (text: string, live: () => boolean, progressive: boolean): Promise<boolean> => {
    const setChannels = (list: Channel[]) => setHeld({ of: owner, list });
    const was = shownText.current;
    if (was !== null && (typeof was === "string" ? was === text : samePrint(was, text))) { setLoaded(true); return Promise.resolve(live()); }
    // The network copy often is the stored copy still being read: it is not read a second time.
    const now = reading.current;
    if (now && now.text === text && now.live === live) return now.done;
    // It replaces a stored copy still coming onto the screen part by part: it comes the same way, not all at the end.
    if (now && now.live === live && now.progressive) progressive = true;
    // Only the newest reading may put channels on screen: an older one (the stored copy, slower than the network on
    // an old TV) would otherwise end after it and put the stale list back.
    const turn = ++readings.current;
    const current = () => live() && readings.current === turn;
    const done = (async () => {
      if (progressive) setLoaded(false);
      const all = await parseM3UChunked(text, {
        cancelled: () => !current(),
        ...(progressive ? { onPartial: (part: Channel[]) => { if (current()) setChannels(part); } } : {}),
      });
      if (!all || !current()) return false;
      shownText.current = text;
      void printOf(text).then((print) => { if (shownText.current === text) shownText.current = print; });
      whole.current = true;
      setChannels(all);
      setLoaded(true);
      return true;
    })();
    void during("download", done);
    reading.current = { text, live, done, progressive };
    void done.then(() => { if (reading.current?.done === done) reading.current = null; });
    return done;
  };

  // Load the active playlist: the cached copy shows at once, the network copy replaces it.
  useEffect(() => {
    clearTimeout(retry.current.timer);
    retry.current.timer = 0;
    const quiet = retry.current.now;
    retry.current.now = false;
    if (!active) { setHeld({ of: "", list: NONE }); setLoaded(true); shownText.current = null; shownKey.current = ""; setStatus({ kind: "idle" }); return; }
    let live = true;
    const isLive = () => live;
    const setChannels = (list: Channel[]) => setHeld({ of: owner, list });
    // The same playlist once more (its time to update came, "Update now"): what is on screen stays whole until the new
    // list is ready. It used to shrink to the first channels under the viewer's hands and fill up again.
    const key = `${active.id}\n${active.url}\n${members}`;
    const again = shownKey.current === key && whole.current;
    shownKey.current = key;
    if (!again) { whole.current = false; shownText.current = null; }
    // All playlists: read one after another and put on screen as each arrives; read only while this is chosen, so one
    // playlist alone costs no more memory than before.
    if (active.id === ALL_PLAYLISTS) {
      const fresh = forced.current;
      forced.current = false;
      if ((!again || fresh) && !quiet) setStatus({ kind: "loading" });
      if (!again) { setLoaded(false); partsNow.current = []; }
      void (async () => {
        const parts: Array<{ playlist: string; channels: Channel[] }> = [];
        const guides = new Map<string, string[]>();
        const read = new Set<string>();
        let blank = false;
        /** One playlist's channels put in its place among the others; false when another choice was made meanwhile. */
        const take = async (p: PlaylistEntry, text: string): Promise<boolean> => {
          const channels = await during("download", parseM3UChunked(text, { cancelled: () => !live }));
          if (!channels || !live) return false;
          const own = xtreamGuide(p.url);
          guides.set(p.id, own ? [...guidesInHeader(text), own] : guidesInHeader(text));
          const old = parts.find((x) => x.playlist === p.id);
          if (old) old.channels = channels; else parts.push({ playlist: p.id, channels });
          return true;
        };
        const named = () => {
          const all: string[] = [];
          for (const p of lives) for (const g of guides.get(p.id) ?? []) if (!all.includes(g)) all.push(g);
          setHeaderGuides(all);
        };
        for (const p of lives) {
          const got = await textOf(p, fresh, fresh);
          if (!live) return;
          if (got.empty && !quiet) blank = true;
          if (got.read) { read.add(p.id); if (!isLocal(p.url)) heard(p.id, !got.failed); }
          if (got.text === null) {
            const old = partsNow.current.find((x) => x.playlist === p.id);
            if (old) parts.push(old);
            continue;
          }
          if (!(await take(p, got.text))) return;
          if (!again) setChannels(joinPlaylists(parts));
        }
        if (!live) return;
        named();
        if (again && parts.length > 0) setChannels(joinPlaylists(parts));
        whole.current = parts.length > 0;
        partsNow.current = parts;
        setLoaded(true);
        if (parts.length === 0) { setChannels([]); setStatus({ kind: "error", message: t(ERRORS.network) }); tryLater(key, null); return; }
        if (fresh) setRenewed((n) => n + 1);
        setStatus({ kind: "idle" });
        // The kept copies are on screen; the ones whose time has come are read from their links behind them. Together,
        // the playlists were never read again by themselves: only by "Update now", or each chosen alone.
        let changed = false;
        for (const p of lives) {
          if (read.has(p.id) || isLocal(p.url) || !playlistDue(every, cacheAt(p.id), Date.now(), !again) || !mayAsk(p.id)) continue;
          // A long list's copy is in IndexedDB: taken for "none", the same list was laid out and linked to the guide anew each time.
          const old = (cacheOld(p.id) ? null : cacheGet(p.id)) ?? await bigGet(p.id);
          const got = await textOf(p, true);
          if (!live) return;
          heard(p.id, !got.failed);
          if (got.empty && !quiet) blank = true;
          if (got.text === null || got.text === old) continue;
          if (!(await take(p, got.text))) return;
          changed = true;
        }
        if (changed) { named(); setChannels(joinPlaylists(parts)); }
        if (blank) setCameEmpty((n) => n + 1);
      })();
      return () => { live = false; };
    }
    let cached = cacheGet(active.id);
    if (cached && !hasChannels(cached)) cached = null; // an empty answer kept by a version before this one
    const old = cacheOld(active.id);
    const guidesOf = (text: string) => {
      const own = xtreamGuide(active.url);
      const named = guidesInHeader(text);
      setHeaderGuides(own && !named.includes(own) ? [...named, own] : named);
    };
    /** It did not open and there is no copy: the channels of the playlist before it must not stand under its name. */
    const nothing = () => { setChannels([]); setHeaderGuides([]); setLoaded(true); };
    // A long list's copy is in IndexedDB: it comes a moment later, and only if the network was not there first.
    let fromLink = false;
    let long: string | null = null;
    const copied = !!cached;
    /** The kept copies were read and compared: megabytes that everything below would hold on to for as long as this playlist is open. */
    const letGo = () => { cached = null; long = null; };
    const longCopy: Promise<boolean> = again || isLocal(active.url) || (cached && !old) ? Promise.resolve(false) : bigGet(active.id).then((text) => {
      long = text;
      const first = text ?? cached;
      if (!first || !live || fromLink) { if (!live || fromLink) letGo(); return false; }
      guidesOf(first);
      return show(first, isLive, true).then((ok) => { if (ok && live && !fromLink) setStatus({ kind: "idle" }); return ok; });
    });
    if (cached && !old && !again) {
      guidesOf(cached);
      void show(cached, isLive, true);
    }
    // A playlist from a file is read from this device: there is nothing to fetch.
    if (isLocal(active.url)) {
      fileGet(active.url).then((text) => {
        if (!live) return;
        if (text === null) { if (!again) nothing(); setStatus({ kind: "error", message: t("srcFileBad") }); return; }
        setHeaderGuides(guidesInHeader(text));
        void show(text, isLive, true).then(() => { if (live) setStatus({ kind: "idle" }); });
      });
      return () => { live = false; };
    }
    // Never by itself: the kept copy stays until "Update now" (a first start still reads the link).
    const force = forced.current;
    forced.current = false;
    const due = force || quiet || cacheStale(active.id) || playlistDue(every, cacheAt(active.id), Date.now(), true);
    if (cached && !old && !due) {
      letGo();
      setStatus({ kind: "idle" });
      return () => { live = false; };
    }
    if (!quiet) setStatus((copied || again) && !force ? { kind: "idle" } : { kind: "loading" });
    // A Stalker portal is read by the Windows app, which hands back an ordinary M3U on this computer.
    const stalker = isStalker(active.url);
    const link = () => { const address = stalker ? (desktop()?.stalkerPlaylist(active.url) ?? Promise.resolve(null)) : Promise.resolve(active.url);
    return address.then((u) => (u ? during("download", fetchPlaylist(u, playlistOpener(force))) : Promise.reject(new PlaylistError("network")))).then(
      (text) => {
        if (!live) return;
        fromLink = true;
        heard(active.id, true);
        retry.current.n = 0;
        // "Update now" brings the guide too. A list that only differs a little at a start (tokens in Xtream links) does
        // not: the guide links again by itself when its channels really changed (useGuide, at most every few hours).
        if (force) setRenewed((n) => n + 1);
        cachePut(active.id, text, text === (long ?? (old ? null : cached)));
        letGo();
        // An Xtream login brings its own guide for the same account, even when the list does not name it.
        guidesOf(text);
        // The status turns idle only when every channel is in: the screens that wait for the list wait for all of it.
        void show(text, isLive, false).then(() => { if (live) setStatus({ kind: "idle" }); });
      },
      async (e: unknown) => {
        const kept = await longCopy;
        letGo();
        if (!live) return;
        heard(active.id, false);
        tryLater(key, e);
        if (copied || kept || again) { setStatus({ kind: "idle" }); if (!quiet && e instanceof PlaylistError && e.kind === "empty") setCameEmpty((n) => n + 1); return; } // a stale list beats an error screen
        nothing();
        // A portal says 401 when it refuses the MAC (desktop/stalker.cjs), anything else when it cannot be reached.
        if (stalker) { setStatus({ kind: "error", message: t(e instanceof PlaylistError && e.message === "http: 401" ? "stkMacRefused" : "stkPortalFailed") }); return; }
        setStatus({ kind: "error", message: t(errorKey(e, active.url)) });
      },
    ); };
    // Not its time yet: a long list's copy is enough too, the link only when there is none.
    if (due) void link(); else void longCopy.then((ok) => { if (!live) return; if (!ok || long === null) void link(); else letGo(); });
    return () => { live = false; letGo(); };
  }, [active?.id, active?.url, members, tick]);

  // Every [every] hours while the app is open: read again (asked every 10 minutes, nothing while the screen is off).
  useEffect(() => {
    if (!active || every <= 0) return;
    const ids = (active.id === ALL_PLAYLISTS ? lives : [active]).filter((p) => !isLocal(p.url)).map((p) => p.id);
    const timer = setInterval(() => {
      if (typeof document !== "undefined" && document.hidden) return;
      if (ids.some((id) => mayAsk(id) && playlistDue(every, cacheAt(id), Date.now(), false))) setTick((n) => n + 1);
    }, 10 * 60_000);
    return () => clearInterval(timer);
  }, [active?.id, members, every]);

  // A playlist of films just added or marked so is opened to be read once (a bad link says so in the settings); then the
  // channels open before it come back, its films stand in their sections.
  const opened = useRef<string[]>([]);
  useEffect(() => { const id = store.activeId; if (id) opened.current = [id, ...opened.current.filter((x) => x !== id)].slice(0, 8); }, [store.activeId]);
  const read1 = !!active && films.some((p) => p.id === active.id) && mine && loaded && status.kind === "idle" && channels.length > 0;
  useEffect(() => {
    if (!read1 || !active) return;
    saveHas(active.id, { movies: channels.some((c) => c.media === "movie"), series: channels.some((c) => c.media === "series") });
    const back = opened.current.find((x) => (x === ALL_PLAYLISTS ? lives.length > 1 : lives.some((p) => p.id === x)));
    setStore((s) => ({ ...s, activeId: nextActive(s.list, back ?? null) }));
  }, [read1]);

  /** Returns an error text when the link is not usable, null when the playlist was added. */
  const add = useCallback((input: string, name?: string, kind?: PlaylistKind): string | null => {
    const url = isStalker(input) ? input : normalizeUrl(input);
    if (!url) return t(isVportal(input) ? "playlistVportal" : "playlistBadUrl");
    setStore((s) => {
      const list = addPlaylist(s.list, url, name, kind);
      const id = list.find((p) => p.url === url)?.id ?? null;
      if (id && s.list.some((p) => p.id === id && p.url !== url)) cacheDrop(id); // the same file by a newer link is read anew
      return { list, activeId: id };
    });
    return null;
  }, []);

  /** A playlist from a file of this device (Windows, a browser): an error text, or null when it was added. */
  const addFile = useCallback(async (fileName: string, text: string, kind?: PlaylistKind, given?: string): Promise<string | null> => {
    const { name, ok } = readPlaylistFile(fileName, text);
    if (!ok) { note("file", fileShape(fileName, text)); return t("srcFileBad"); }
    const url = localUrl();
    try { await fileKeep(url, text); } catch (e) { note("file", `could not keep ${text.length} chars: ${String((e as { message?: string } | null)?.message ?? e)}`); return t("fxTooBig"); }
    setStore((s) => {
      const list = addPlaylist(s.list, url, given?.trim() || name, kind);
      return { list, activeId: list.find((p) => p.url === url)?.id ?? s.activeId };
    });
    return null;
  }, []);

  /** A playlist's name and link changed: an error text, or null when saved. A playlist from a file keeps its link. */
  const update = useCallback((id: string, name: string, input: string, kind?: PlaylistKind): string | null => {
    const old = store.list.find((p) => p.id === id);
    if (!old) return null;
    const url = isLocal(old.url) ? old.url : isStalker(input) ? input : normalizeUrl(input);
    if (!url) return t(isVportal(input) ? "playlistVportal" : "playlistBadUrl");
    const list = updatePlaylist(store.list, id, name, url, kind);
    if (!list) return t("playlistBadUrl");
    if (url !== old.url) cacheDrop(id); // another link is another list: the copy kept for the old one is not shown
    setStore((s) => ({ ...s, list: updatePlaylist(s.list, id, name, url, kind) ?? s.list }));
    return null;
  }, [store.list]);

  const select = useCallback((id: string) => setStore((s) => ({ ...s, activeId: id })), []);

  const remove = useCallback((id: string) => {
    cacheDrop(id);
    setStore((s) => {
      const gone = s.list.find((p) => p.id === id);
      if (gone && isLocal(gone.url)) void fileDrop(gone.url); // the only copy goes with the playlist
      const list = removePlaylist(s.list, id);
      return { list, activeId: nextActive(list, s.activeId === id ? null : s.activeId) };
    });
  }, []);

  /** A channel was refused by its address: the link is read again quietly, no sooner than RECHECK_MS after the last time. */
  const rechecked = useRef(0);
  const recheck = useCallback(() => {
    if (!active || active.id === ALL_PLAYLISTS || isLocal(active.url)) return;
    const n = Date.now();
    if (n - Math.max(rechecked.current, cacheAt(active.id) ?? 0) < RECHECK_MS) return;
    rechecked.current = n;
    retry.current.now = true;
    setTick((x) => x + 1);
  }, [active?.id, active?.url]);

  return { store, lives, films, active, channels, loaded: loaded && mine, status, headerGuides, add, addFile, select, update, remove, refresh, recheck, renewed, cameEmpty };
}

/** How a file starts, as a word: never its own text (a first line can hold a login or a key). */
function startKind(text: string): string {
  if (text === "") return "empty";
  const c0 = text.charCodeAt(0);
  const c1 = text.charCodeAt(1);
  if (c0 === 0xfeff) return "bom";
  if (c0 === 0xfffd && c1 === 0xfffd) return "utf16-mark";
  if (c0 === 0 || c1 === 0) return "nul-bytes";
  if (text.startsWith("#EXTM3U")) return "extm3u";
  if (text.startsWith("#EXTINF")) return "extinf";
  if (/^\s*(?:https?|rtmp|rtsp|udp|rtp|mms):\/\//i.test(text)) return "address";
  if (text.startsWith("{") || text.startsWith("[")) return "json";
  if (text.startsWith("<")) return "markup";
  return "other";
}

/** What a file that gave no channels looked like, for the journal: its size, counts and how it starts, never its text. */
export function fileShape(fileName: string, text: string): string {
  let extinf = 0;
  for (let i = text.indexOf("#EXTINF"); i >= 0 && extinf < 1_000_000; i = text.indexOf("#EXTINF", i + 7)) extinf++;
  const urls = (text.match(/^\s*(?:https?|rtmp|rtsp|udp|rtp|mms):\/\//gim) ?? []).length;
  const lines = text.indexOf("\n") >= 0 ? "lf" : text.indexOf("\r") >= 0 ? "cr" : "none";
  return `file ${fileName.replace(/^.*\./, ".").slice(0, 8)} gave no channels: ${text.length} chars, ${extinf} entries, ${urls} addresses, starts ${startKind(text)}, line ends ${lines}`;
}
