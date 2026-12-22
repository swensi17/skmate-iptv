import { prefixRange, type GuideKv } from "@skmate/epg";

/*
 * «Память приложения» (Android AppStorage): how much the app keeps on the device, split the way the viewer thinks of it:
 * the guide database (IndexedDB), the downloaded playlists (localStorage) and the small rest (settings, favourites).
 * Pictures and logos live in the engine's own HTTP cache, which a page can neither measure nor empty: the engine trims it.
 */
export interface MemoryUse {
  /** The guide database. */
  guide: number;
  /** Downloaded playlists and kept guide copies in localStorage. */
  playlists: number;
  /** Settings, favourites, history: stays when the cache is cleared. */
  settings: number;
  /** Free space the engine reports (quota minus usage), null when it reports none. */
  free: number | null;
}

const CACHES = ["skmate.cache.", "skmate.epg."];

interface Estimate { usage?: number; quota?: number; usageDetails?: { indexedDB?: number } }

async function estimate(): Promise<Estimate | null> {
  try {
    const s = (navigator as unknown as { storage?: { estimate?: () => Promise<Estimate> } }).storage;
    return s?.estimate ? await s.estimate() : null;
  } catch { return null; }
}

/** Bytes localStorage holds, split into the downloadable caches and the viewer's own data (two bytes a character). */
export function localBytes(store: Pick<Storage, "length" | "key" | "getItem"> = localStorage): { caches: number; own: number } {
  let caches = 0;
  let own = 0;
  try {
    for (let i = 0; i < store.length; i++) {
      const k = store.key(i);
      if (!k) continue;
      const n = (k.length + (store.getItem(k)?.length ?? 0)) * 2;
      if (CACHES.some((c) => k.includes(c))) caches += n; else own += n;
    }
  } catch { /* storage blocked */ }
  return { caches, own };
}

/** A stored record's size, close enough for a figure on a screen: strings count their length, numbers five bytes. */
function sizeOf(v: unknown): number {
  if (typeof v === "string") return v.length;
  if (typeof v === "number") return 5;
  if (Array.isArray(v)) { let n = 0; for (const x of v) n += sizeOf(x); return n; }
  if (v && typeof v === "object") { let n = 0; for (const x of Object.values(v as Record<string, unknown>)) n += sizeOf(x); return n; }
  return 1;
}

/** What the guide database holds: the engine's own figure where it gives one, else the records are walked (a few seconds on a big guide). */
export async function guideBytes(kv: GuideKv, est: Estimate | null): Promise<number> {
  const direct = est?.usageDetails?.indexedDB;
  if (typeof direct === "number" && direct >= 0) return direct;
  if (!kv.persistent) return 0;
  let n = 0;
  await kv.scan("", (k, v) => { n += k.length + sizeOf(v); }).catch(() => undefined);
  return n;
}

export async function measureMemory(kv: GuideKv): Promise<MemoryUse> {
  const est = await estimate();
  const local = localBytes();
  const guide = await guideBytes(kv, est);
  const free = est && typeof est.quota === "number" && typeof est.usage === "number" ? Math.max(0, est.quota - est.usage) : null;
  return { guide, playlists: local.caches, settings: local.own, free };
}

/** «84 МБ», «320 КБ»: the unit is chosen by size, one decimal under ten. */
export function sizeLabel(bytes: number, units: readonly [string, string, string] = ["B", "KB", "MB"]): string {
  if (bytes < 1024) return `${Math.round(bytes)} ${units[0]}`;
  if (bytes < 1048576) return `${Math.round(bytes / 1024)} ${units[1]}`;
  const mb = bytes / 1048576;
  return `${mb < 10 ? mb.toFixed(1) : Math.round(mb)} ${units[2]}`;
}

/** The longest a guide of a playlist nobody opened is kept: three weeks, then it is downloaded again if the playlist comes back. */
export const STALE_MS = 21 * 86_400_000;

/**
 * Drops the stored guides that were not renewed for [STALE_MS], except [keepPid]'s: a playlist that was removed, or
 * a profile nobody uses any more, would otherwise keep its guide on the disk for good. Returns how many went.
 */
export async function pruneStaleGuides(kv: GuideKv, keepPid: string, now = Date.now()): Promise<number> {
  if (!kv.persistent) return 0;
  const doomed: string[] = [];
  await kv.scan("m|", (key, value) => {
    const at = (value as { at?: number } | null)?.at;
    if (typeof at === "number" && now - at > STALE_MS && key !== `m|${keepPid.replace(/\|/g, "_")}`) doomed.push(key.slice(2));
  }).catch(() => undefined);
  for (const pid of doomed) {
    await kv.write([], [[`m|${pid}`, `m|${pid}\u0000`], prefixRange(`b|${pid}|`), prefixRange(`x|${pid}|`)]).catch(() => undefined);
  }
  return doomed.length;
}
