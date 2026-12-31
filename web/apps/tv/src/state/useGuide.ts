import { pruneStaleGuides } from "./memory";
import { note } from "./journal";
import { cacheGet } from "./fetchPlaylist";
import { OLD_TV } from "../platform/oldTv";
import { guideKey, parseM3UChunked } from "@skmate/core";
import { useCallback, useEffect, useMemo, useRef, useState } from "preact/hooks";
import { resolveArchiveZone, setArchiveZone, type Channel } from "@skmate/core";
import {
  BASE_AHEAD_MS, BRIEF_AHEAD_MS, BRIEF_BUDGET_OLD, clearStoredGuide, DAY_MS, GuideCache, GuideData, GuideWriter, MEMORY_PAST_MS, MemoryKv,
  copyGuide, isQuotaError, noteGuide, packText, unpackNow, unpackText, openGuideKv, readGuideMeta, STORED_PAST_MS, syncGuides, syncGuidesOn, WorkerLost, type WorkerLike, type EpgSource, type GuideKv, type GuideMeta, type SourceOutcome,
} from "@skmate/epg";
import { dropOldDays, oldDaysOff, oldPast, oldRoom } from "./oldDays";
import { t } from "../i18n";
import { guardedOpener, guideOpener, stampOf } from "./guideTransport";
import { listedGuides } from "./guideChoice";
import { LONGEST_REST, restingOpener, restUntil } from "./guideRest";
import { dropOldBuilds } from "./otaStore";
import { onGuideLeaves, roomHeld } from "./updateRoom";
import { fileDrop, filePut, fileRead, SHORT_GUIDE } from "./localFiles";
import { scoped } from "./scope";
import { busy } from "../platform/smooth";
import type { PlaylistEntry } from "./playlists";
import type { Settings } from "./settings";

/**
 * "restoring": the stored guide is being read (a moment); "syncing": a new one downloads, the old one stays shown.
 * [first]: there was no guide before (a new playlist): it fills in as it downloads (2.5.2).
 */
export type GuideStatus = { kind: "idle" } | { kind: "restoring" } | { kind: "syncing"; text: string; first?: boolean };

/** The playlist's guide key, per profile: the localStorage copy, and the name it is kept under in IndexedDB. */
const legacyKey = (playlistId: string) => scoped(`skmate.epg.${playlistId}`);
const MINUTE = 60_000;
/** The first read is only the hour around now (no descriptions), so the screen has the guide at once; the rest follows. */
const FIRST_AHEAD_MS = 3_600_000;
/** Without IndexedDB the guide lives in memory for the session: two days at most, and half a day in localStorage. */
const MEMORY_DAYS = 2;
/** Descriptions of what is on soon are refreshed every quarter of an hour. */
const NEAR_EVERY_MS = 15 * MINUTE;
/** While a first guide arrives, how often what is written so far is shown (Android LiveViewModel GUIDE_PROGRESS_MS). */
const GUIDE_PROGRESS_MS = 8_000;

/**
 * A TV that gives the app little room (Samsung 2019: 13 MB in all) keeps fewer days, so the guide fits and is read at
 * the next start instead of being downloaded again beside the remote. The second step is for a playlist so large that
 * even the first does not fit; the step that did is remembered.
 * An engine that does not tell its room (Chrome 53) is taken for such a TV once its store was full ("0").
 */
const SMALL_STEPS = [{ ahead: 2, past: DAY_MS }, { ahead: 1, past: STORED_PAST_MS }] as const;
const SMALL_KEY = "skmate.guideSmall";
let smallMark: string | null | undefined;
/** What was kept when the app started. */
let smallBegan: string | null = null;
/** When the step was taken: after two weeks the longer one is tried again, the store may have room by now. */
const SMALL_AT = "skmate.guideSmallAt";
const SMALL_FOR = 14 * DAY_MS;
/** The step to begin this start with, [at] being when it was taken (0: before 2.9.21, counted from now: its short descriptions are sure to go in, a longer guide may not). */
export const eased = (kept: string | null, at: number, now = Date.now()): string | null =>
  ((kept !== "0" && kept !== "1") || at === 0 || (now >= at && now - at < SMALL_FOR) ? kept : kept === "1" ? "0" : null);
const smallKept = (): string | null => {
  if (smallMark === undefined) {
    try {
      const was = localStorage.getItem(SMALL_KEY);
      const at = Number(localStorage.getItem(SMALL_AT)) || 0;
      smallMark = eased(was, at);
      if (smallMark !== was || (was !== null && at === 0)) keepSmall(smallMark);
    } catch { smallMark = null; }
    smallBegan = smallMark;
  }
  return smallMark ?? null;
};
const smallStep = (): number => (smallKept() === null || smallKept()?.charAt(0) === "0" ? 0 : 1);
/** "m<when>": not even the least fitted. The guide stays in memory (a short copy in localStorage for the next start), the store is tried again after a week. */
const MEMORY_FOR = 7 * DAY_MS;
export const memoryOnly = (kept: string | null, now = Date.now()): boolean => { const at = kept?.charAt(0) === "m" ? Number(kept.slice(1)) : 0; return at > 0 && now >= at && now - at < MEMORY_FOR; };
/**
 * The short copy for a TV whose store takes no guide, for the next start: packed, in the app's own files, else in
 * localStorage, as much as goes in. Packed there too: Chromium writes localStorage out late, the later the more was
 * written before (a playlist's megabyte, then three of guide), and a TV switched off within those minutes started
 * without the copy every time, the guide coming only with the download (Tizen 3, #4707).
 */
const shortFile = (pid: string): string => `${SHORT_GUIDE}${pid}`;
const PACKED = "z";
export async function keepCopy(pid: string, data: Pick<GuideData, "serialize">, now = Date.now(), put = filePut, store: Pick<Storage, "setItem" | "removeItem"> = localStorage): Promise<"file" | "local" | null> {
  for (const budget of [4_200_000, 1_200_000, 300_000]) {
    const packed = await packText(data.serialize(now, budget));
    try { await put(shortFile(pid), packed); try { store.removeItem(legacyKey(pid)); } catch { /* nothing stored */ } return "file"; } catch { /* no room, or no store */ }
    try {
      let bin = "";
      for (let i = 0; i < packed.length; i += 8192) bin += String.fromCharCode.apply(null, Array.from(packed.subarray(i, i + 8192)));
      store.setItem(legacyKey(pid), PACKED + btoa(bin));
      return "local";
    } catch { /* full too: a shorter one */ }
  }
  note("guide", "no room for the copy either");
  return null;
}
/** Beside a short copy that has descriptions for half a day (2.9.21); one from before has them for two hours. */
const SHORT_DESC = "skmate.guideDesc.";
/** The short copy of [c], with the descriptions of the hours it holds (in memory only what is on soon has them). */
export async function keepShort(pid: string, c: Pick<GuideCache, "refreshNear" | "snapshot">, now = Date.now(), keep: typeof keepCopy = keepCopy): Promise<void> {
  await c.refreshNear(now, 12 * 3_600_000);
  await keep(pid, c.snapshot(now), now);
  try { localStorage.setItem(SHORT_DESC + pid, "1"); } catch { /* full: asked for once more at the next start */ }
  await c.refreshNear(now);
}
const hoursOf = (m: GuideMeta): number => (m.desc && m.descTo ? Math.max(0, Math.round((m.descTo - Date.now()) / 3_600_000)) : 0);
/** Whether the descriptions of the stored guide [m] have run out before the guide itself, on a TV that keeps short ones. */
export const descsOver = (m: Pick<GuideMeta, "descTo" | "at">, now = Date.now()): boolean => now - m.at > RAN_OUT_GAP && now > (m.descTo ?? 0);
/** A guide stored before 2.9.21 on a TV that dropped its descriptions: read again at once, not when the interval is over (#5286, #5294). */
export const descsNever = (m: Pick<GuideMeta, "desc" | "descTo">, brief: boolean): boolean => m.descTo === undefined && (brief || !m.desc);
const shortOld = (pid: string): boolean => { try { return localStorage.getItem(SHORT_DESC + pid) === null; } catch { return false; } };
async function loadShort(pid: string): Promise<GuideData | null> {
  try {
    const v = await fileRead(shortFile(pid));
    const d = v instanceof Uint8Array ? GuideData.restore(await unpackText(v)) : null;
    return d && d.linked > 0 ? d : null;
  } catch { return null; }
}
/** The text of a copy kept in localStorage, packed or (before 2.9.19) as it is. */
export function copyText(kept: string | null): string | null {
  if (!kept || kept.charAt(0) !== PACKED) return kept;
  const bin = atob(kept.slice(1));
  const b = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) b[i] = bin.charCodeAt(i);
  return unpackNow(b);
}
const keepSmall = (v: string | null) => { smallMark = v; try { if (v === null) localStorage.removeItem(SMALL_KEY); else { localStorage.setItem(SMALL_KEY, v); localStorage.setItem(SMALL_AT, String(Date.now())); } } catch { /* this run only */ } };
/** The step to try after the store was full, given what is kept so far; null when there is none left. */
export const nextSmall = (small: boolean, kept: string | null): "0" | "1" | null => (kept?.charAt(0) === "1" || memoryOnly(kept) ? null : small || kept?.charAt(0) === "0" ? "1" : "0");
/**
 * The steps to try one after another once the guide is in memory, the last of them twice: a store that was full gives its
 * room back only when it is made anew the second time, and a TV already at the last step had one try (and no guide kept).
 */
export const stepsLeft = (small: boolean, kept: string | null): Array<"0" | "1"> => (nextSmall(small, kept) === "0" ? ["0", "1", "1"] : ["1", "1"]);
/**
 * What is kept once no step fitted, given what this start began with. The store was made anew, but under the installed
 * package its room comes back only when the app closes (the package holds a database of its own open): the next start
 * tries the disk again, first the longer step ("0r"), the one after it the shorter ("1r"), and only then a week of memory.
 */
export const givenUp = (began: string | null, small: boolean, now = Date.now()): string => (began === "1r" ? `m${now}` : began === "0r" || small ? "1r" : "0r");

/** The days ahead and the time back this TV stores, out of what the viewer asked for. */
export function keptSpan(kv: Pick<GuideKv, "persistent" | "small"> | null, days: number, archive: number, step = smallStep()): { days: number; past: number; brief: boolean } {
  if (OLD_TV) return { days: OLD_TV_DAYS, past: STORED_PAST_MS, brief: true };
  if (!kv?.persistent) return { days: Math.min(days, MEMORY_DAYS), past: STORED_PAST_MS, brief: true };
  const s = SMALL_STEPS[step] ?? SMALL_STEPS[1];
  return kv.small ? { days: Math.min(days, s.ahead), past: Math.min(archive, s.past), brief: true } : { days, past: archive, brief: false };
}

/** IndexedDB, opened once for the app; the in-memory stand-in where there is none. */
let kvOnce: Promise<GuideKv> | null = null;
export function guideKv(): Promise<GuideKv> {
  if (!kvOnce && (memoryOnly(smallKept()) || roomHeld(__APP_BUILD__))) kvOnce = Promise.resolve(new MemoryKv());
  if (!kvOnce) kvOnce = openGuideKv().then((kv) => kv ?? new MemoryKv(), () => new MemoryKv());
  return kvOnce;
}

/** A worker failed once in this run: the guide is read on the page's thread from then on. */
let noWorker = false;
/** A thread for reading a guide (epg/offthread.ts), or null where there is none: the oldest TVs, an engine that refuses it. */
async function guideWorker(): Promise<Worker | null> {
  if (OLD_TV || noWorker || typeof Worker === "undefined") return null;
  try {
    const { default: GuideWorker } = await import("@skmate/epg/src/guide.worker?worker&inline");
    return new GuideWorker();
  } catch { noWorker = true; return null; }
}

/** The guide localStorage kept before IndexedDB (and still keeps where there is none): shown at once while the rest loads. */
function loadLegacy(id: string | null): GuideData {
  if (!id) return new GuideData();
  try { return GuideData.restore(copyText(localStorage.getItem(legacyKey(id)))); } catch { return new GuideData(); }
}

function mark(name: string): void {
  try { performance.mark(name); } catch { /* an old engine without user timing */ }
}

/**
 * The programme guide of the active playlist, as the Android app keeps it: the stored guide is on screen at once,
 * and a new one downloads in the background when it is older than the chosen interval, from the guides the playlist
 * names, its provider's and the shared ones (plus the user's own), in Android's order.
 *
 * The guide is kept in IndexedDB for the days chosen in Settings (cache.ts); memory holds what is on and the next
 * day, plus the hours the grid asks for. Settings › guide time shift moves every programme, Settings › archive time
 * zone sets the zone archive addresses are written in.
 */
export function useGuide(channels: Channel[], active: PlaylistEntry | null, headerGuides: string[], settings: Settings, laterMin = 0) {
  const [data, setData] = useState<GuideData>(() => loadLegacy(active?.id ?? null).withShift(settings.epgOffsetMin));
  const [status, setStatus] = useState<GuideStatus>({ kind: "restoring" });
  useEffect(() => (status.kind === "idle" ? undefined : busy("download")), [status.kind === "idle"]);
  const [outcomes, setOutcomes] = useState<SourceOutcome[]>([]);
  const [now, setNow] = useState(() => Date.now());
  const [restored, setRestored] = useState(false);
  // Looked at again every 10 minutes while open, so "every N hours" also comes while the app stays on.
  const [hourTick, setHourTick] = useState(0);
  // And at once when the app is shown again or the network comes: LG keeps the app behind the screen, its timers standing.
  useEffect(() => {
    const look = () => { if (!document.hidden) setHourTick((n) => n + 1); };
    const online = () => { misses.current = NO_MISSES; look(); };
    const id = setInterval(look, 10 * 60_000);
    document.addEventListener("visibilitychange", look);
    window.addEventListener("online", online);
    return () => { clearInterval(id); document.removeEventListener("visibilitychange", look); window.removeEventListener("online", online); };
  }, []);
  const running = useRef(false);
  /** The descriptions did not go in beside a full guide: once more at once, with short ones. */
  const again = useRef(false);
  /** Asked for while a download ran (a source added in the middle of it): looked at again when that one ends. */
  const asked = useRef(false);
  /** Downloads in a row that brought nothing for this playlist and these sources, and when the next may start by itself. */
  const misses = useRef(NO_MISSES);
  const soon = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  useEffect(() => () => clearTimeout(soon.current), []);
  const cache = useRef<GuideCache | null>(null);
  const meta = useRef<GuideMeta | null>(null);
  const kvRef = useRef<GuideKv | null>(null);
  const activeId = useRef<string | null>(active?.id ?? null);
  activeId.current = active?.id ?? null;
  const view = useRef<[number, number] | null>(null);
  const nearAt = useRef(0);
  const opts = useRef({ shift: settings.epgOffsetMin, days: settings.guideDays, later: laterMin });
  /** How many channels the guide on screen links: none means a first guide is what downloads (2.5.2). */
  const linkedNow = useRef(0);
  linkedNow.current = data.linked;
  const dataNow = useRef(data);
  dataNow.current = data;
  opts.current = { shift: settings.epgOffsetMin, days: settings.guideDays, later: laterMin };
  /** How far back every channel's programmes are stored: what is on now of a guide moved later aired that much earlier there. */
  const reach = STORED_PAST_MS + (Math.max(0, settings.epgOffsetMin) + laterMin) * 60_000;

  // An old TV reads one of the playlist's guides; one that failed in this run gives way to the next it names.
  const [skipped, setSkipped] = useState<readonly string[]>([]);
  const sources = useMemo<EpgSource[]>(
    () => listedGuides(settings, active, headerGuides, OLD_TV, skipped).filter((g) => g.on).map((g) => ({ id: g.id, name: g.name, url: g.url, ...(g.fill ? { fill: true } : {}) })),
    [settings.epgAuto, settings.epgShared, settings.epgSources, settings.epgOff, settings.epgGone, active?.id, active?.url, headerGuides.join(","), skipped],
  );
  /** Turned off or deleted while it is being read: that download ends at once. */
  const dropped = useRef<readonly string[]>([]);
  dropped.current = (settings.epgOff ?? []).concat(settings.epgGone ?? []);
  /** Films and episodes have no programme: asked for, they were "channels still without one", and every guide was read for them. */
  const onAir = useMemo(() => channels.filter((c) => !c.media), [channels]);

  /** The viewer's own choice of sources, not what a playlist or a failure made of it: another choice is another guide. */
  const chosen = useMemo(() => sourcesPrint(settings.epgAuto, settings.epgShared, settings.epgSources.map((s) => s.url), settings.epgOff, settings.epgGone), [settings.epgAuto, settings.epgShared, settings.epgSources, settings.epgOff, settings.epgGone]);

  // --- Reading the stored guide: what is on and the day after, plus what the grid asked for ---
  const publish = (c: GuideCache) => {
    if (cache.current !== c) return;
    setData(c.snapshot(Date.now(), need.current));
  };
  const reloading = useRef(false);
  const reload = useRef(async (c: GuideCache, first = false): Promise<void> => {
    const at = Date.now();
    const ranges: Array<[number, number]> = [first ? [at - FIRST_AHEAD_MS - opts.current.later * 60_000, at + FIRST_AHEAD_MS] : [at - MEMORY_PAST_MS - opts.current.later * 60_000, at + BASE_AHEAD_MS]];
    if (view.current && !first) ranges.push(view.current);
    let changed = await c.ensure(ranges, at);
    const nearBucket = Math.floor(at / NEAR_EVERY_MS);
    // Descriptions come with the second read; a later day read in for the grid changes nothing near now.
    if (!first && ((changed && c.nearStale) || nearAt.current !== nearBucket)) {
      nearAt.current = nearBucket;
      if (await c.refreshNear(at)) changed = true;
    }
    if (changed || first) publish(c);
  });
  /** The grid scrolled to [from]..[to]: those hours are read in (once per call burst), the ones left behind dropped. */
  const need = useRef((from: number, to: number) => {
    const day = 3_600_000;
    const next: [number, number] = [Math.floor(from / day) * day, Math.ceil(to / day) * day];
    if (view.current && view.current[0] === next[0] && view.current[1] === next[1]) return;
    view.current = next;
    if (reloading.current) return;
    reloading.current = true;
    setTimeout(() => {
      reloading.current = false;
      const c = cache.current;
      if (c) void reload.current(c).catch(() => undefined);
    }, 0);
  });

  /**
   * Makes [m] the guide on screen: the hours ahead first, then the rest of the base window. [light]: a first guide
   * still arriving, shown every few seconds: only the hours around now are read (the grid asks for the rest).
   */
  const adopt = async (kv: GuideKv, pid: string, m: GuideMeta, light = false): Promise<void> => {
    cache.current?.close();
    const c = new GuideCache(kv, legacyKey(pid), m, opts.current.shift, opts.current.days);
    const at = view.current;
    cache.current = c;
    meta.current = m;
    view.current = light ? at : null;
    nearAt.current = 0;
    await reload.current(c, true);
    mark("skmate:guide-cached");
    if (light) { if (at) { view.current = null; need.current(at[0], at[1]); } return; }
    await reload.current(c);
  };

  const mounted = useRef(false);
  useEffect(() => {
    const pid = active?.id ?? null;
    let gone = false;
    cache.current?.close();
    cache.current = null;
    meta.current = null;
    setRestored(false);
    // The first playlist's legacy copy was read by useState already.
    if (mounted.current) setData(loadLegacy(pid).withShift(opts.current.shift));
    mounted.current = true;
    if (!pid) { setStatus({ kind: "idle" }); return; }
    setStatus({ kind: "restoring" });
    mark("skmate:guide-restore");
    void (async () => {
      try {
        const kv = await guideKv();
        kvRef.current = kv;
        if (gone) return;
        // Guides nobody renewed for weeks (a removed playlist, an unused profile) leave the disk, once the screens are up.
        setTimeout(() => { void pruneStaleGuides(kv, legacyKey(pid)).catch(() => undefined); }, 30_000);
        const read = kv.persistent ? await readGuideMeta(kv, legacyKey(pid)) : null;
        if (gone) return;
        // A guide that downloads at every start (#3596): a report says what was found on the TV.
        note("guide", `kept on ${kv.persistent ? "disk" : "memory"}: ${read ? `${read.links.length} channels, ${Math.round((Date.now() - read.at) / 3_600_000)} h old${read.partial ? ", unfinished" : ""}, descriptions ${hoursOf(read)} h ahead` : "nothing"}`);
        // A guide linked before 2.7.0 keeps its channels by their place in the list ("0", "1", …): turned into the
        // lasting ids through the copy of the very list it was linked for, so it shows at once, not after a download.
        // The copy is read in short slices (a whole-list parse was 0.7 s of a frozen screen at the start, while the first channels are scrolled).
        let list: Awaited<ReturnType<typeof parseM3UChunked>> = null;
        if (read && read.links.some(([k]) => /^\d+$/.test(k))) { const text = cacheGet(pid); list = text ? await parseM3UChunked(text, { cancelled: () => gone }) : null; }
        if (gone) return;
        const m = read ? relinkLegacy(read, () => list) : null;
        if (!m) {
          const short = await loadShort(pid);
          if (gone) return;
          if (short) { note("guide", `short copy: ${short.linked} channels`); setData(short.withShift(opts.current.shift)); }
        }
        if (m) {
          await adopt(kv, pid, m);
          // The guide is in IndexedDB now: the old localStorage copy only costs a parse at every start.
          try { localStorage.removeItem(legacyKey(pid)); } catch { /* nothing stored */ }
        }
      } catch {
        // an unreadable store is an empty one: the guide downloads again
      } finally {
        if (!gone) { setRestored(true); setStatus((s) => (s.kind === "restoring" ? { kind: "idle" } : s)); }
      }
    })();
    return () => { gone = true; };
  }, [active?.id]);

  useEffect(() => {
    const id = setInterval(() => {
      setNow(Date.now());
      const c = cache.current;
      if (c) void reload.current(c).catch(() => undefined);
    }, MINUTE);
    return () => clearInterval(id);
  }, []);

  // Settings › guide time shift: every programme moves; the stored guide is not rewritten (Android EpgShift).
  useEffect(() => {
    const c = cache.current;
    if (c) {
      void c.setShift(settings.epgOffsetMin).then((moved) => { if (moved) { nearAt.current = 0; return reload.current(c).then(() => publish(c)); } }).catch(() => undefined);
    } else {
      setData((d) => d.withShift(settings.epgOffsetMin));
    }
  }, [settings.epgOffsetMin]);

  // Settings › days of guide kept: fewer shows (and holds) less at once; more is downloaded (the effect below).
  useEffect(() => {
    const c = cache.current;
    if (!c) return;
    c.setDays(settings.guideDays);
    void reload.current(c).then(() => publish(c)).catch(() => undefined);
  }, [settings.guideDays]);

  // Settings › archive time zone (and the playlist's own): the zone archive addresses are written in.
  const own = active ? settings.catchupPerPlaylist[active.id] : undefined;
  useEffect(() => {
    setArchiveZone(resolveArchiveZone(settings.catchupTz, settings.catchupOffsetMin, own));
  }, [settings.catchupTz, settings.catchupOffsetMin, own]);

  /**
   * The guide is on screen from memory, the store took no more of it: the store is made anew and as much is put in as
   * fits (packed, fewer days), without another download. When nothing does, a short copy goes to localStorage.
   */
  const keepWhatFits = async (kv: GuideKv, memory: MemoryKv, pid: string, m: GuideMeta, days: number, archive: number, stretched = false) => {
    // With the older days on top it was full: first without them, as this TV has kept its guide so far.
    for (const step of [...(stretched ? ["0" as const] : []), ...stepsLeft(!!kv.small, smallKept())]) {
      try {
        keepSmall(step);
        // The room is shared with the app's own builds, 5 MB each: those no longer run go, at the last step the one before too.
        await dropOldBuilds(step === "1").catch(() => undefined);
        await kv.reset?.();
        kv.packed = true;
        const kept = keptSpan({ persistent: true, small: true }, days, archive);
        const stored = await copyGuide(memory, kv, legacyKey(pid), m, { days: kept.days, past: Math.max(kept.past, reach) });
        note("guide", `store was full: kept packed, ${kept.days} day(s), descriptions ${hoursOf(stored)} h`);
        void fileDrop(shortFile(pid));
        return;
      } catch (e) { note("guide", `store still full: ${String((e as { name?: string } | null)?.name ?? e)}`); }
    }
    await kv.reset?.().catch(() => undefined); // half a copy is no guide
    keepSmall(givenUp(smallBegan, !!kv.small));
    kvOnce = Promise.resolve(memory);
    kvRef.current = memory;
    const c = cache.current;
    if (c && activeId.current === pid) await keepShort(pid, c);
  };

  // An update needs the room: the guide goes on from memory, with a short copy for the next start (updateRoom.ts).
  useEffect(() => {
    onGuideLeaves(async () => {
      const kv = kvRef.current, pid = activeId.current;
      const memory = new MemoryKv();
      kvOnce = Promise.resolve(memory);
      kvRef.current = memory;
      const m = meta.current;
      if (!kv?.persistent || !pid || !m) return;
      const kept = keptSpan({ persistent: false }, opts.current.days, STORED_PAST_MS);
      const moved = await copyGuide(kv, memory, legacyKey(pid), m, { days: kept.days, past: reach });
      if (activeId.current !== pid) return;
      await adopt(memory, pid, moved);
      const c = cache.current;
      if (c) await keepShort(pid, c);
    });
    return () => onGuideLeaves(null);
  }, [reach]);

  const missKey = `${active?.id ?? ""}|${chosen}`;
  /** Counts the downloads given up for another playlist (see the end of [sync]). */
  const [freed, setFreed] = useState(0);
  /** An update by hand that waits for the one under way. */
  const askedAnew = useRef(false);
  /** [anew]: the viewer asked for it, a copy on the TV's own disk does not do (guideTransport). */
  const sync = useCallback(async (byHand = false, onlyNewer = false, anew = byHand) => {
    if (running.current) { asked.current = true; askedAnew.current = askedAnew.current || anew; return; }
    if (!active || onAir.length === 0 || sources.length === 0) return;
    running.current = true;
    asked.current = again.current = false;
    const fresh = anew || askedAnew.current;
    askedAnew.current = false;
    const pid = active.id;
    /** [silent]: no server answered at all, as on a TV just switched on, whose network is not up yet. */
    const missed = (silent = false) => {
      const wait = missWait(misses.current.of === missKey ? misses.current : NO_MISSES, silent);
      misses.current = { of: missKey, n: wait.n, quick: wait.quick, until: Date.now() + wait.ms };
      if (!silent) return;
      clearTimeout(soon.current);
      if (wait.ms < MISS_WAITS[0]) soon.current = setTimeout(() => setHourTick((n) => n + 1), wait.ms + 100);
    };
    // Nothing stored yet (a new playlist): the guide fills in on screen as it downloads (2.5.2).
    const first = meta.current === null && cache.current === null && linkedNow.current === 0;
    setStatus({ kind: "syncing", text: t("guideLoading"), first });
    let writer: GuideWriter | null = null;
    /** The archive's older days are kept too (oldDays.ts). */
    let stretched = false;
    let progress: ReturnType<typeof setInterval> | undefined;
    let inflight: Promise<void> = Promise.resolve();
    const off = (url: string) => dropped.current.includes(guideKey(url));
    try {
      const kv = kvRef.current ?? (await guideKv());
      kvRef.current = kv;
      const had = meta.current;
      if (onlyNewer && had && (await sameFiles(had, sources, guideOpener(settings.proxy), () => activeId.current !== pid))) {
        if (activeId.current !== pid) return;
        note("guide", "the sources have nothing newer: the guide kept stays");
        syncedThisRun = true;
        await noteGuide(kv, legacyKey(pid), had, { seen: Date.now() });
        return;
      }
      if (activeId.current !== pid) return;
      if ((kv.small || smallKept() !== null) && (await kv.makeRoom?.())) note("guide", "store was full: made anew");
      const small = !!kv.small || smallKept() !== null;
      kv.packed = small && kv.persistent;
      const kept = keptSpan({ persistent: kv.persistent, small }, settings.guideDays, archiveDepthMs(channels));
      const days = kept.days;
      const at = Date.now();
      // The longer step alone: a TV on the shorter one had its store full already.
      if (small && kv.persistent && !OLD_TV && smallStep() === 0 && !oldDaysOff()) {
        const past = oldPast(onAir, oldRoom(await kv.roomTaken?.().catch(() => null) ?? null, onAir.length), kept.past);
        stretched = past > kept.past;
        kept.past = past;
      }
      writer = new GuideWriter(kv, legacyKey(pid), at);
      writer.past = Math.max(kept.past, reach);
      writer.chans = channelsPrint(channels);
      writer.srcs = chosen;
      const span = descSpan(at, settings.epgEvery);
      writer.descFrom = span.from;
      writer.descUntil = span.until;
      if (kept.brief) { const back = reach - STORED_PAST_MS; writer.brief(back, OLD_TV ? BRIEF_BUDGET_OLD : undefined); writer.descFrom = at - back; writer.descUntil = at + BRIEF_AHEAD_MS; }
      const stamps = new Map<string, string>();
      const read = restingOpener((url) => guardedOpener(guideOpener(settings.proxy, true, fresh), () => activeId.current !== pid || off(url))(url), byHand);
      const open = async (url: string) => { stamps.set(url, NO_ANSWER); const res = await read(url); if (res.ok) stamps.set(url, stampOf(res.headers)); return res; };
      const worker = await guideWorker();
      const order: Parameters<typeof syncGuidesOn>[1] = {
        sources, channels: onAir, now: at, open, isCancelled: () => activeId.current !== pid,
        aheadMs: days * DAY_MS, pastMs: writer.past, sink: writer,
        pastFor: (c) => (OLD_TV ? reach : Math.max(reach, Math.min(kept.past, Math.min(7, c.catchupDays ?? 0) * DAY_MS + 3_600_000))), shortPastMs: reach,
        // Nothing to show yet (a first start): the first source's channels appear while the others still download.
        onSource: async (sofar) => {
          const w = writer;
          if (!w || meta.current !== null || activeId.current !== pid) return;
          await w.flush();
          await w.keepDraft(sofar.links, sofar.logos, at, days);
          if (activeId.current !== pid) return; // chosen while it was written: the other playlist's guide is on screen
          const draft = w.draft(sofar.links, sofar.logos, at, days);
          await adopt(w.store, pid, draft);
          if (meta.current === draft) meta.current = null; // a draft: the stored guide is still missing until the commit
        },
        onProgress: (source, stage) => {
          if (stage !== "done") setStatus({ kind: "syncing", first, text: t(stage === "download" ? "guideStageDownload" : "guideStageMatch", { source: source.name }) });
        },
        // A first guide: its rows at once (a quiet bar each), then every few seconds what has been written so far,
        // so channels fill in as their programmes arrive instead of all at the end (LiveViewModel 2.5.2).
        onLinked: async (sofar) => {
          if (!first || progress !== undefined) return;
          let busy = false;
          const show = async () => {
            const w = writer;
            if (busy || !w || meta.current !== null || activeId.current !== pid) return;
            busy = true;
            try {
              await w.flush();
              await w.keepDraft(sofar.links, sofar.logos, at, days);
              if (activeId.current !== pid) return;
              const draft = w.draft(sofar.links, sofar.logos, at, days);
              await adopt(w.store, pid, draft, true);
              if (meta.current === draft) meta.current = null; // a draft: the stored guide is still missing until the commit
            } catch { /* the next look, or the commit, shows it */ } finally { busy = false; }
          };
          progress = setInterval(() => { inflight = show(); }, GUIDE_PROGRESS_MS);
          inflight = show();
          await inflight;
        },
      };
      const result = worker ? await syncGuidesOn(worker as unknown as WorkerLike, order, { from: writer.descFrom, until: writer.descUntil, brief: kept.brief }) : await syncGuides(order);
      clearInterval(progress);
      progress = undefined;
      await inflight; // a look still reading must not undo the commit below
      // Another playlist was chosen meanwhile: what was read of this guide is half of it, never stored as the whole.
      if (activeId.current !== pid) { await writer.abort(); writer = null; return; }
      result.outcomes = result.outcomes.filter((o) => o.ok || !off(o.source.url)); // its own switch is no failure
      setOutcomes(result.outcomes);
      for (const o of result.outcomes) if (!o.ok) note("guide", `${o.source.url} ${o.error ?? "failed"}`);
      if (result.data.linked === 0) note("guide", `nothing linked from ${result.outcomes.length} source(s), ${channels.length} channels`);
      let nextSource = false; // an old TV goes on to the playlist's next guide at once
      if (OLD_TV && result.data.linked === 0) {
        const gone = result.outcomes.filter((o) => !o.ok && o.source.id.startsWith("auto:")).map((o) => o.source.url);
        nextSource = gone.length > 0;
        if (nextSource) setSkipped((cur) => [...cur, ...gone]);
      }
      // A refresh that found nothing must not wipe a guide that worked: the old one stays then.
      if (result.data.linked === 0) { if (!nextSource) missed(noneAnswered(result.outcomes.filter((o) => restUntil(o.source.url) === 0))); await writer.abort(); return; }
      // Nor may one whose source failed or broke off halfway, when it knows clearly fewer channels than the guide kept,
      // as long as that one still has something to show.
      const kept0 = meta.current;
      if (kept0 && !kept0.partial && result.outcomes.some((o) => !o.ok)) {
        const here = (links: ReadonlyMap<string, string>) => { let n = 0; for (const c of channels) if (links.has(c.id)) n++; return n; };
        if (keepOld(here(dataNow.current.links), here(result.data.links), ranOut(dataNow.current, channels, Date.now()))) {
          note("guide", "a source failed: the guide kept stays");
          missed();
          // The one that asked to be left alone is what is missing: until it may be asked, the same would come again.
          misses.current = { ...misses.current, until: Math.max(misses.current.until, ...result.outcomes.map((o) => restUntil(o.source.url))) };
          await writer.abort();
          await noteGuide(kv, legacyKey(pid), kept0, { tried: Date.now() }).catch(() => undefined);
          return;
        }
      }
      misses.current = NO_MISSES;
      syncedThisRun = true;
      writer.more = {
        asked: sources.map((s) => guideKey(s.url)), none: onAir.filter((c) => !result.data.links.has(c.id)).map((c) => c.id),
        stamps: result.outcomes.map((o): [string, string] => [guideKey(o.source.url), o.ok ? stamps.get(o.source.url) ?? "" : NO_ANSWER]),
      };
      const m = await writer.commit(result.data.links, result.data.logos, at, days);
      const memory = writer.spilled;
      if (writer.lost && !kept.brief && !memory) { note("guide", "no room for descriptions: short ones next time"); keepSmall("0"); m.descTo = 0; again.current = true; }
      if (stretched && (memory || writer.lost)) { note("guide", "no room for the older days"); dropOldDays(); if (!memory) { m.descTo = 0; again.current = true; } }
      writer = null;
      if (activeId.current !== pid) return;
      await adopt(memory ?? kv, pid, m);
      if (memory) { await keepWhatFits(kv, memory, pid, m, settings.guideDays, archiveDepthMs(channels), stretched); return; }
      const fitted = kv.persistent ? smallKept() : null;
      if (fitted?.charAt(1) === "r") keepSmall(fitted.charAt(0)); // fitted after all: the step stays
      if (kv.persistent) {
        try { localStorage.removeItem(legacyKey(pid)); } catch { /* nothing stored */ }
      } else {
        // No IndexedDB: half a day goes to localStorage for the next start, once the new rows have been drawn.
        setTimeout(() => {
          const c = cache.current;
          if (!c || activeId.current !== pid) return;
          void keepShort(pid, c).catch(() => undefined);
        }, 1500);
      }
    } catch (e) {
      if (writer) await writer.abort().catch(() => undefined);
      // The reason is shown under the source (Settings › Playlists and EPG), not swallowed: a TV that never got a guide said nothing.
      // An IndexedDB fault often comes with an empty message: its name (QuotaExceededError, AbortError, ...) says what it was.
      const err = e as { message?: string; name?: string } | null;
      const why = (err?.message || err?.name || String(e) || "unknown").slice(0, 160);
      if (e instanceof WorkerLost) {
        // The thread of its own is not to be had on this TV: read at once on the page's thread, as before, for the rest of the run.
        noWorker = true;
        note("guide", why);
        setFreed((n) => n + 1);
        return;
      }
      missed();
      note("guide", `sync failed: ${why} (store ${kvRef.current?.persistent ? "disk" : "memory"})`);
      const first = sources[0];
      // A full store is not the source's fault, nor the viewer's to mend: it is made room in, or the guide stays in memory.
      if (first && !isQuotaError(e)) setOutcomes([{ source: first, ok: false, error: why, guideChannels: 0, linked: 0, programmes: 0 }]);
      // The disk store refused (an engine that opens IndexedDB but cannot write it): the guide is kept in memory for this run, tried at once.
      // A store that this playlist's guide did not fit in: made anew and tried once more with the shorter span.
      const full = kvRef.current;
      const step = full?.reset && isQuotaError(e) ? nextSmall(!!full.small, smallKept()) : null;
      if (full?.reset && step !== null) {
        keepSmall(step);
        await full.reset().catch(() => undefined);
        misses.current = NO_MISSES;
        setFreed((n) => n + 1);
        return;
      }
      if (kvRef.current?.persistent) {
        if (isQuotaError(e)) keepSmall(givenUp(smallBegan, !!kvRef.current.small));
        const memory = new MemoryKv();
        kvOnce = Promise.resolve(memory);
        kvRef.current = memory;
        misses.current = NO_MISSES; // tried at once
        setFreed((n) => n + 1);
      }
    } finally {
      clearInterval(progress);
      running.current = false;
      setStatus({ kind: "idle" });
      // The playlist chosen while this one ran found the guide busy: it is looked at again now, not in ten minutes.
      if (activeId.current !== pid || asked.current || again.current) setFreed((n) => n + 1);
    }
  }, [active?.id, channels, onAir, sources, missKey, reach, settings.proxy, settings.guideDays, settings.epgEvery]);

  /**
   * How many of this playlist's channels the guide is linked to: a guide linked for another list (another playlist's
   * channels, or this one's before its ids changed) can hold thousands of links and none of these, which showed
   * "no guide" on every channel and never downloaded again (Tizen 4, #1614).
   */
  const linkedHere = useMemo(() => { let n = 0; for (const c of channels) if (data.links.has(c.id)) n++; return n; }, [channels, data.links]);

  // Refresh once the stored guide is read and the channels are in, when it is missing, older than the interval, or
  // holds fewer days than are now asked for.
  useEffect(() => {
    if (!restored || !active || onAir.length === 0 || sources.length === 0) return;
    const m = meta.current;
    const persistent = kvRef.current?.persistent ?? false;
    const kept = keptSpan({ persistent, small: !!kvRef.current?.small || smallKept() !== null }, settings.guideDays, archiveDepthMs(channels));
    // The servers asked to be left alone: a guide that still has something to show stays until then. While one of
    // several rests the others are read all the same: it held up every renewal chosen in Settings (#5548).
    if (m !== null && !m.partial && linkedHere > 0 && (!m.srcs || m.srcs === chosen) && sources.every((s) => restUntil(s.url) > 0) && !ranOut(data, channels, Date.now())) return;
    const over = ranOut(data, channels, Date.now());
    // The last download knew less than the guide kept and was thrown away: the same would come again at every start.
    if (m !== null && !m.partial && linkedHere > 0 && (!m.srcs || m.srcs === chosen) && !over && m.tried !== undefined && Date.now() - m.tried < RAN_OUT_GAP && Date.now() >= m.tried) return;
    // By its age alone: the servers are asked first whether they have a newer one ([sameFiles]).
    const from = m?.seen !== undefined && !fromAhead(m.seen, Date.now()) ? Math.max(data.updatedAt, m.seen) : data.updatedAt;
    // Settings › guide update (2.6.9): never by itself (0), once at each start (-1), or every N hours.
    const aged = (settings.epgEvery > 0 && (Date.now() - from > settings.epgEvery * 3_600_000 || fromAhead(data.updatedAt, Date.now()))) || (settings.epgEvery === -1 && !syncedThisRun);
    const stale = data.linked === 0 || linkedHere === 0 || (persistent && m === null) || (m !== null && m.partial === true)
      || (m !== null && m.days < kept.days && persistent)
      || (m !== null && persistent && (again.current || descsNever(m, kept.brief)))
      || (m === null && !persistent && !syncedThisRun && shortOld(active.id))
      // Short descriptions reach only as far as they went in.
      || (m !== null && persistent && (kept.brief || m.descTo !== undefined) && settings.epgEvery !== 0 && descsOver(m))
      // A guide kept from before 2.6.3 (or for a playlist with a shallower archive) lacks the archive's days.
      || (m !== null && persistent && !OLD_TV && (m.past ?? STORED_PAST_MS) < Math.max(kept.past, reach))
      // What is kept has run out (a week's guide on the next Monday): the sources have the new one, and it came only by
      // "Update now" (#4006). Whatever the interval, but not more often than RAN_OUT_GAP.
      || (settings.epgEvery !== 0 && Date.now() - data.updatedAt > RAN_OUT_GAP && over)
      // Channels added, removed or renamed since the guide was linked: linked again for this playlist (2.6.9). A guide
      // linked before channels had lasting ids (by place in the list) is linked again too.
      // Channels added or removed since: linked again, but never more often than RELINK_GAP (an Xtream list may differ a
      // little at every start) and never for a guide that did not keep which channels it was linked for.
      // The sources were changed since it was downloaded (a new one was not read until the interval passed).
      || (m !== null && persistent && !!m.srcs && m.srcs !== chosen && moreAsked(m, sources))
      || (m !== null && persistent && m.chans !== undefined && (m.none ? manyNew(m, onAir) : m.chans !== channelsPrint(channels)) && Date.now() - data.updatedAt > RELINK_GAP);
    // A playlist no guide knows was downloaded for again every ten minutes: each miss in a row waits longer. "Update now" does not wait.
    if (!(stale || aged) || (misses.current.of === missKey && !missOver(misses.current.until, Date.now()))) return;
    // The channels and the remote first: with a guide on screen a newer one can wait until the start is over. One that
    // has run out shows nothing: it is renewed as soon as if there were none.
    const wait = startedAt + (linkedHere > 0 && !over ? CALM_START_MS : FIRST_GUIDE_MS) - Date.now();
    if (wait <= 0 || wait > CALM_START_MS) { void sync(false, !stale && canAsk(m, Date.now())); return; }
    const timer = setTimeout(() => setHourTick((n) => n + 1), wait); // looked at anew: a download may have run meanwhile
    return () => clearTimeout(timer);
  }, [restored, active?.id, channels, sources, chosen, reach, settings.guideDays, settings.epgEvery, hourTick, freed, linkedHere === 0, skipped.length]);

  const clear = useCallback(() => {
    if (active) {
      try { localStorage.removeItem(legacyKey(active.id)); } catch { /* nothing stored */ }
      void fileDrop(shortFile(active.id));
      const kv = kvRef.current;
      keepSmall(null); // the room is measured anew
      if (kv) void clearStoredGuide(kv, legacyKey(active.id)).catch(() => undefined);
    }
    cache.current?.close();
    cache.current = null;
    meta.current = null;
    setData(new GuideData());
    setOutcomes([]);
  }, [active?.id]);

  return { data, status, outcomes, now, sync, clear, linkedHere };
}

/** The wait before the next download by itself, after one, two, three and more in a row that brought nothing. */
const NO_MISSES = { of: "", n: 0, quick: 0, until: 0 };
const MISS_WAITS = [30 * 60_000, 3_600_000, 3 * 3_600_000] as const;
/** No server answered: a TV just switched on has its network some seconds later, and half an hour on it may be off again (#5548). */
const QUICK_WAITS = [15_000, 30_000, 60_000, 180_000, 600_000] as const;

/** The wait after one more miss, [was] being those before it. */
export function missWait(was: { n: number; quick: number }, silent: boolean): { n: number; quick: number; ms: number } {
  const quick = silent ? QUICK_WAITS[was.quick] : undefined;
  if (quick !== undefined) return { n: was.n, quick: was.quick + 1, ms: quick };
  return { n: was.n + 1, quick: was.quick, ms: MISS_WAITS[Math.min(was.n, MISS_WAITS.length - 1)] as number };
}

/** Whether the wait until [until] is over; one longer than any there is was written by a clock that ran ahead since. */
export const missOver = (until: number, now: number): boolean => now >= until || until - now > LONGEST_REST;

/** Whether not one source was reached: an answer with an error ("HTTP 404") is an answer. */
export const noneAnswered = (list: ReadonlyArray<Pick<SourceOutcome, "ok" | "error">>): boolean =>
  list.length > 0 && list.every((o) => !o.ok && /^no answer$|failed to fetch|network ?error|network request failed|load failed/i.test(o.error ?? ""));

/** A guide dated later than now, read while the TV's clock ran ahead: by its age it would never be renewed. */
export const fromAhead = (at: number, now: number): boolean => at - now > 3_600_000;

/** A download by itself begins this long after the start: a guide is on screen already / there is none yet. */
const CALM_START_MS = 20_000;
const FIRST_GUIDE_MS = 1500;
const startedAt = Date.now();

/** What is kept in place of a file's stamp when its server gave none. */
const NO_ANSWER = "!";
/** A guide this old is downloaded whatever the servers say: channels added a few at a time get theirs. */
const LONGEST_KEPT = 3 * DAY_MS;
const HEAD_MS = 8_000;

/** Whether the servers may be asked instead of downloading: what is kept of the days ahead is not half gone. */
const canAsk = (m: GuideMeta | null, now: number): boolean => m !== null && now >= m.at && now - m.at < Math.min(LONGEST_KEPT, (m.days * DAY_MS) / 2);

/**
 * Whether every file the guide [m] was read from is still the same on its server (the headers alone are asked for). One
 * that says nothing, or cannot be asked this way, counts as new. One that did not answer then and does not now is the same.
 */
export async function sameFiles(m: Pick<GuideMeta, "stamps">, sources: readonly { url: string }[], open: (url: string, init?: RequestInit) => Promise<Response>, cancelled: () => boolean): Promise<boolean> {
  const listed = sources.map((s) => guideKey(s.url));
  const kept = (m.stamps ?? []).filter(([key]) => listed.includes(key));
  if (kept.length === 0 || kept.some(([, was]) => was === "") || kept.every(([, was]) => was === NO_ANSWER)) return false;
  const ask = guardedOpener(open, cancelled, HEAD_MS, 1000, "HEAD");
  for (const [key, was] of kept) {
    const url = (sources.find((s) => guideKey(s.url) === key) as { url: string }).url;
    const now = await ask(url).then((r) => (r.ok ? stampOf(r.headers) : NO_ANSWER), () => NO_ANSWER);
    if (now !== was) return false;
  }
  return true;
}

/** Whether a source is wanted that the guide [m] was not asked of; one turned off since is no reason for a download. */
export const moreAsked = (m: Pick<GuideMeta, "asked">, sources: readonly { url: string }[]): boolean =>
  !m.asked || sources.some((s) => !m.asked?.includes(guideKey(s.url)));

/**
 * Whether enough channels came since to link the guide again before its time. A playlist with a line of the day among its
 * channels ("updated 29.12.2026") had a new one every day, and all its guides were downloaded for it.
 */
export function manyNew(m: Pick<GuideMeta, "links" | "none">, channels: readonly { id: string }[]): boolean {
  const known: Record<string, true> = Object.create(null) as Record<string, true>;
  for (const [id] of m.links) known[id] = true;
  for (const id of m.none ?? []) known[id] = true;
  const enough = Math.max(3, Math.ceil(channels.length / 100));
  let n = 0;
  for (const c of channels) if (!known[c.id] && ++n >= enough) return true;
  return false;
}

/** The viewer's sources as one short text. */
export const sourcesPrint = (auto: boolean, shared: boolean, urls: readonly string[], off: readonly string[] = [], gone: readonly string[] = []): string => {
  const text = [auto ? "a" : "-", shared ? "s" : "-"].concat(urls, off.map((k) => `-${k}`), gone.map((k) => `x${k}`)).join("\n");
  let h = 5381;
  for (let i = 0; i < text.length; i++) h = ((h * 33) ^ text.charCodeAt(i)) | 0;
  return `${urls.length}.${(h >>> 0).toString(36)}`;
};

/** Whether the guide kept ([had] of the playlist's channels) stays over one read with a failed source ([got] of them). */
export const keepOld = (had: number, got: number, over: boolean): boolean => !over && got < had * 0.9;

/** A guide that has run out is read again at most this often: its source may simply have nothing newer yet. */
const RAN_OUT_GAP = 3 * 3_600_000;
/** How many linked channels are asked; enough to judge a list of any size. */
const RAN_OUT_SAMPLE = 200;

/** Fewer than a quarter of the linked channels have anything on now or later. */
export function ranOut(data: Pick<GuideData, "links" | "nowNext">, channels: readonly { id: string }[], now: number): boolean {
  let asked = 0, alive = 0;
  for (const c of channels) {
    if (!data.links.has(c.id)) continue;
    const at = data.nowNext(c.id, now);
    if (at.now || at.next) alive++;
    if (++asked >= RAN_OUT_SAMPLE) break;
  }
  return asked > 0 && alive * 4 < asked;
}

/**
 * How far back the stored guide reaches: the deepest archive of the playlist's channels (at most a week), so its
 * programme shows the aired days the archive can play (2.6.3); 6 hours for a playlist without an archive.
 */
export function archiveDepthMs(channels: readonly { catchupDays?: number }[]): number {
  let days = 0;
  for (const c of channels) if ((c.catchupDays ?? 0) > days) days = c.catchupDays as number;
  return days > 0 ? Math.min(7, days) * 86_400_000 + 3_600_000 : STORED_PAST_MS;
}

/**
 * A TV of 2014-2016 has little memory (a webOS 2.2 set restarted itself after some minutes): its guide holds a day
 * ahead, a few hours back and short descriptions.
 */
const OLD_TV_DAYS = 1;

/**
 * Whose descriptions are stored: from the start of yesterday to the end of tomorrow, further when the guide is set to
 * renew more rarely than that would last ([everyHours], Settings › guide update).
 */
export function descSpan(now: number, everyHours: number): { from: number; until: number } {
  const today = new Date(now).setHours(0, 0, 0, 0);
  return { from: today - DAY_MS, until: Math.max(today + 2 * DAY_MS, everyHours > 0 ? now + everyHours * 3_600_000 + DAY_MS : 0) };
}

/** A short fingerprint of which channels a playlist has (their lasting ids), whatever their order. */
export function channelsPrint(channels: readonly { id: string }[]): string {
  const ids = channels.map((c) => c.id).sort();
  let h = 0x811c9dc5;
  for (const id of ids) for (let i = 0; i < id.length; i++) { h ^= id.charCodeAt(i); h = Math.imul(h, 0x01000193) >>> 0; }
  return `${ids.length}:${h.toString(36)}`;
}

/** A changed channel set links the guide again at most this often (it downloads every source). */
const RELINK_GAP = 3 * 3_600_000;

/** Whether the guide was downloaded since the app started (Settings › guide update › at start). */
let syncedThisRun = false;

/** See the restore: links by place in the list moved to the lasting ids of the same entries. */
export function relinkLegacy(m: GuideMeta, entries: () => ReadonlyArray<{ id: string }> | null): GuideMeta {
  if (!m.links.some(([id]) => /^\d+$/.test(id))) return m;
  const list = entries();
  if (!list) return m;
  return { ...m, links: m.links.map(([id, epg]): [string, string] => [/^\d+$/.test(id) ? list[Number(id)]?.id ?? id : id, epg]) };
}
