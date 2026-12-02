import { useCallback, useEffect, useRef, useState } from "preact/hooks";
import { guidesInHeader, parseM3UChunked, type Channel } from "@skmate/core";
import { t, type Key } from "../i18n";
import { cacheAt, cacheDrop, cacheGet, cachePut, fetchPlaylist, PlaylistError } from "./fetchPlaylist";
import { playlistOpener } from "./guideTransport";
import { fileDrop, fileGet, filePut, isLocal, localUrl, readPlaylistFile } from "./localFiles";
import { AUTHOR_CHECK_MS, AUTHOR_URL, AUTHOR_VERSION_URL, needsReload, versionOf, type AuthorVersion } from "./authorPlaylist";
import { desktop } from "./desktop";
import { note } from "./journal";
import { addPlaylist, updatePlaylist, isStalker, xtreamGuide, loadStore, nextActive, normalizeUrl, playlistFromSearch, removePlaylist, saveStore, ALL_PLAYLISTS, joinPlaylists, type PlaylistEntry, type PlaylistStore } from "./playlists";

export type Status = { kind: "idle" } | { kind: "loading" } | { kind: "error"; message: string };

const ERRORS: Record<PlaylistError["kind"], Key> = {
  cors: "playlistErrCors",
  network: "playlistErrNetwork", http: "playlistErrHttp", invalid: "playlistErrInvalid", timeout: "playlistErrTimeout",
};


/** One playlist's text for "All playlists": the kept copy (unless [fresh]), its file, or its link; the copy if the link fails. */
async function textOf(p: PlaylistEntry, fresh: boolean): Promise<string | null> {
  const cached = cacheGet(p.id);
  if (cached && !fresh) return cached;
  try {
    if (isLocal(p.url)) return await fileGet(p.url);
    const address = isStalker(p.url) ? await (desktop()?.stalkerPlaylist(p.url) ?? Promise.resolve(null)) : p.url;
    if (!address) return cached;
    const text = await fetchPlaylist(address, playlistOpener());
    cachePut(p.id, text);
    return text;
  } catch { return cached; }
}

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
  const [store, setStore] = useState<PlaylistStore>(() => {
    const stored = loadStore();
    const fromAddress = typeof location === "undefined" ? null : playlistFromSearch(location.search);
    if (!fromAddress) return stored;
    // The link leaves the address bar at once: it often carries a personal key.
    try { history.replaceState(null, "", location.pathname + (/[?&]msx=1/.test(location.search) ? "?msx=1" : "")); } catch { /* the address just stays as it is */ }
    const list = addPlaylist(stored.list, fromAddress);
    return { list, activeId: list.find((p) => p.url === fromAddress)?.id ?? stored.activeId };
  });
  const [channels, setChannels] = useState<Channel[]>([]);
  const [status, setStatus] = useState<Status>({ kind: "idle" });
  const [headerGuides, setHeaderGuides] = useState<string[]>([]);
  /** False while a stored copy is still being read in slices (the first channels show at once); the guide waits for the whole list. */
  // At the start a stored copy is going to be read: the list is not "empty" meanwhile (no "add a playlist" screen flashing before the channels).
  const [loaded, setLoaded] = useState(() => { const a = store.list.find((x) => x.id === store.activeId); return !(a && cacheGet(a.id)); });
  /** The text the channels on screen were read from: the same text again is not read again. */
  const shownText = useRef<string | null>(null);
  /** The text being read now, and a count of readings: see [show]. */
  const reading = useRef<{ text: string; live: () => boolean; done: Promise<boolean>; progressive: boolean } | null>(null);
  const readings = useRef(0);

  const together = store.activeId === ALL_PLAYLISTS && store.list.length > 1;
  const active: PlaylistEntry | null = together
    ? { id: ALL_PLAYLISTS, name: t("allPlaylists"), url: ALL_PLAYLISTS }
    : store.list.find((p) => p.id === store.activeId) ?? null;
  /** What "All playlists" is made of: a playlist added, removed or re-linked is read again. */
  const members = together ? store.list.map((p) => p.url).join("\n") : "";

  useEffect(() => { saveStore(store); }, [store]);

  /**
   * Reads [text] in short slices (the keys and the picture stay smooth) and puts the whole list on screen at the end.
   * With [progressive] the first channels appear while the rest is read (a stored copy shown at start); otherwise the
   * list on screen stays until the new one is ready. Resolves false when [live] turned false (another playlist chosen).
   */
  const show = (text: string, live: () => boolean, progressive: boolean): Promise<boolean> => {
    if (shownText.current === text) { setLoaded(true); return Promise.resolve(live()); }
    // The network copy often is the stored copy still being read: it is not read a second time.
    const now = reading.current;
    if (now && now.text === text && now.live === live) return now.done;
    // It replaces a stored copy still coming onto the screen part by part: it comes the same way, not all at the end.
    if (now && now.live === live && now.progressive) progressive = true;
    // Only the newest reading may put channels on screen: an older one (the stored copy, slower than the network on
    // an old TV) would otherwise end after it and put the stale list back.
    const mine = ++readings.current;
    const current = () => live() && readings.current === mine;
    const done = (async () => {
      if (progressive) setLoaded(false);
      const all = await parseM3UChunked(text, {
        cancelled: () => !current(),
        ...(progressive ? { onPartial: (part: Channel[]) => { if (current()) setChannels(part); } } : {}),
      });
      if (!all || !current()) return false;
      shownText.current = text;
      setChannels(all);
      setLoaded(true);
      return true;
    })();
    reading.current = { text, live, done, progressive };
    void done.then(() => { if (reading.current?.done === done) reading.current = null; });
    return done;
  };

  // Load the active playlist: the cached copy shows at once, the network copy replaces it.
  useEffect(() => {
    if (!active) { setChannels([]); setLoaded(true); shownText.current = null; setStatus({ kind: "idle" }); return; }
    let live = true;
    const isLive = () => live;
    shownText.current = null;
    // All playlists: read one after another and put on screen as each arrives; read only while this is chosen, so one
    // playlist alone costs no more memory than before.
    if (active.id === ALL_PLAYLISTS) {
      const fresh = forced.current;
      forced.current = false;
      setStatus({ kind: "loading" });
      setLoaded(false);
      void (async () => {
        const parts: Array<{ playlist: string; channels: Channel[] }> = [];
        const guides: string[] = [];
        for (const p of store.list) {
          const text = await textOf(p, fresh);
          if (!live) return;
          if (text === null) continue;
          const channels = await parseM3UChunked(text, { cancelled: () => !live });
          if (!channels || !live) return;
          const own = xtreamGuide(p.url);
          for (const g of own ? [...guidesInHeader(text), own] : guidesInHeader(text)) if (!guides.includes(g)) guides.push(g);
          parts.push({ playlist: p.id, channels });
          setChannels(joinPlaylists(parts));
        }
        if (!live) return;
        setHeaderGuides(guides);
        setLoaded(true);
        if (parts.length === 0) { setChannels([]); setStatus({ kind: "error", message: t(ERRORS.network) }); return; }
        if (fresh) setRenewed((n) => n + 1);
        setStatus({ kind: "idle" });
      })();
      return () => { live = false; };
    }
    const cached = cacheGet(active.id);
    if (cached) {
      const own = xtreamGuide(active.url);
      const named = guidesInHeader(cached);
      setHeaderGuides(own && !named.includes(own) ? [...named, own] : named);
      void show(cached, isLive, true);
    }
    // A playlist from a file is read from this device: there is nothing to fetch.
    if (isLocal(active.url)) {
      fileGet(active.url).then((text) => {
        if (!live) return;
        if (text === null) { setStatus({ kind: "error", message: t("srcFileBad") }); return; }
        setHeaderGuides(guidesInHeader(text));
        void show(text, isLive, true).then(() => { if (live) setStatus({ kind: "idle" }); });
      });
      return () => { live = false; };
    }
    // Never by itself: the kept copy stays until "Update now" (a first start still reads the link).
    const force = forced.current;
    forced.current = false;
    if (cached && !force && (every === 0 || (every > 0 && Date.now() - cacheAt(active.id) < every * 3_600_000))) {
      setStatus({ kind: "idle" });
      return () => { live = false; };
    }
    setStatus(cached && !force ? { kind: "idle" } : { kind: "loading" });
    // A Stalker portal is read by the Windows app, which hands back an ordinary M3U on this computer.
    const stalker = isStalker(active.url);
    const address = stalker ? (desktop()?.stalkerPlaylist(active.url) ?? Promise.resolve(null)) : Promise.resolve(active.url);
    address.then((u) => (u ? fetchPlaylist(u, playlistOpener()) : Promise.reject(new PlaylistError("network")))).then(
      (text) => {
        if (!live) return;
        // "Update now" brings the guide too. A list that only differs a little at a start (tokens in Xtream links) does
        // not: the guide links again by itself when its channels really changed (useGuide, at most every few hours).
        if (force) setRenewed((n) => n + 1);
        cachePut(active.id, text, text === cached);
        // An Xtream login brings its own guide for the same account, even when the list does not name it.
        const own = xtreamGuide(active.url);
        const named = guidesInHeader(text);
        setHeaderGuides(own && !named.includes(own) ? [...named, own] : named);
        // The status turns idle only when every channel is in: the screens that wait for the list wait for all of it.
        void show(text, isLive, false).then(() => { if (live) setStatus({ kind: "idle" }); });
      },
      (e: unknown) => {
        if (!live) return;
        if (cached) { setStatus({ kind: "idle" }); return; } // a stale list beats an error screen
        // A portal says 401 when it refuses the MAC (desktop/stalker.cjs), anything else when it cannot be reached.
        if (stalker) { setStatus({ kind: "error", message: t(e instanceof PlaylistError && e.message === "http: 401" ? "stkMacRefused" : "stkPortalFailed") }); return; }
        setStatus({ kind: "error", message: t(ERRORS[e instanceof PlaylistError ? e.kind : "network"]) });
      },
    );
    return () => { live = false; };
  }, [active?.id, active?.url, members, tick]);

  // Every [every] hours while the app is open: read again (asked every 10 minutes, nothing while the screen is off).
  useEffect(() => {
    if (!active || active.id === ALL_PLAYLISTS || every <= 0) return;
    const id = active.id;
    const timer = setInterval(() => {
      if (typeof document !== "undefined" && document.hidden) return;
      if (Date.now() - cacheAt(id) >= every * 3_600_000) setTick((n) => n + 1);
    }, 10 * 60_000);
    return () => clearInterval(timer);
  }, [active?.id, every]);

  // The author's playlist stays current while the app is open, as on Android: its fingerprint is asked every few
  // seconds (a few bytes). The author's own change brings the whole list at once; what the background checks change
  // comes now and then (needsReload). Nothing is asked while the screen is off.
  useEffect(() => {
    if (!active || active.url !== AUTHOR_URL) return;
    const id = active.id;
    let seen: AuthorVersion | null = null;
    let loadedAt = Date.now();
    let busy = false;
    const check = async () => {
      if (busy || (typeof document !== "undefined" && document.hidden)) return;
      busy = true;
      try {
        const res = await fetch(AUTHOR_VERSION_URL, { cache: "no-store" });
        const v = res.ok ? versionOf(await res.json()) : null;
        if (!v) return;
        if (seen === null) { seen = v; return; } // the list loaded at start is this version or one just before it
        if (!needsReload(seen, v, Date.now() - loadedAt)) { if (v.v === seen.v) seen = v; return; }
        const text = await fetchPlaylist(AUTHOR_URL, playlistOpener());
        loadedAt = Date.now();
        if (text !== cacheGet(id)) {
          cachePut(id, text);
          setHeaderGuides(guidesInHeader(text));
          await show(text, () => true, false);
        }
        seen = v;
      } catch { /* offline for a moment: asked again on the next round */ } finally {
        busy = false;
      }
    };
    void check();
    const timer = setInterval(() => { void check(); }, AUTHOR_CHECK_MS);
    return () => clearInterval(timer);
  }, [active?.id, active?.url]);

  /** Returns an error text when the link is not usable, null when the playlist was added. */
  const add = useCallback((input: string, name?: string): string | null => {
    const url = isStalker(input) ? input : normalizeUrl(input);
    if (!url) return t("playlistBadUrl");
    setStore((s) => {
      const list = addPlaylist(s.list, url, name);
      const id = list.find((p) => p.url === url)?.id ?? null;
      return { list, activeId: id };
    });
    return null;
  }, []);

  /** A playlist from a file of this device (Windows, a browser): an error text, or null when it was added. */
  const addFile = useCallback(async (fileName: string, text: string): Promise<string | null> => {
    const { name, ok } = readPlaylistFile(fileName, text);
    if (!ok) { note("file", fileShape(fileName, text)); return t("srcFileBad"); }
    const url = localUrl();
    try { await filePut(url, text); } catch (e) { note("file", `could not keep ${text.length} chars: ${String((e as { message?: string } | null)?.message ?? e)}`); return t("srcFileBad"); }
    setStore((s) => {
      const list = addPlaylist(s.list, url, name);
      return { list, activeId: list.find((p) => p.url === url)?.id ?? s.activeId };
    });
    return null;
  }, []);

  /** A playlist's name and link changed: an error text, or null when saved. A playlist from a file keeps its link. */
  const update = useCallback((id: string, name: string, input: string): string | null => {
    const old = store.list.find((p) => p.id === id);
    if (!old) return null;
    const url = isLocal(old.url) ? old.url : isStalker(input) ? input : normalizeUrl(input);
    if (!url) return t("playlistBadUrl");
    const list = updatePlaylist(store.list, id, name, url);
    if (!list) return t("playlistBadUrl");
    if (url !== old.url) cacheDrop(id); // another link is another list: the copy kept for the old one is not shown
    setStore((s) => ({ ...s, list: updatePlaylist(s.list, id, name, url) ?? s.list }));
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

  return { store, active, channels, loaded, status, headerGuides, add, addFile, select, update, remove, refresh, renewed };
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
