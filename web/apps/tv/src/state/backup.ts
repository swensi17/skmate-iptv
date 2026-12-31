import { LOOK_KEY } from "../platform/look";
import { ROUGH_KEY } from "../platform/smooth";

/**
 * A backup of everything the viewer set up: profiles, playlists, favourites, history, settings. The playlist and
 * guide caches are left out (they are downloaded again), so the file stays small enough to move around.
 */
export interface Backup { app: "skmate-web"; version: 1; at: number; items: Record<string, string> }

const PREFIX = "skmate.";
/** The film catalogue is a download as well: its 700 KB made the address MSX moves to http with too long, and the playlists stayed behind. */
const CACHES = ["skmate.cache.", "skmate.epg.", "skmate.kino.v1", "skmate.kinoSeen."];

/** Of this installation or this run (the update shell's builds, the journal, a pairing): never moved to another TV, never put back. */
const PASSING = ["skmate.ota.", "skmate.update.", "skmate.journal", "skmate.pair.", "skmate.shell.", "skmate.clearGuide", "skmate.boot", "skmate.diag", "skmate.weather", "skmate.hlsdebug", "skmate.restoreLeft"];
/** Set by how the app was opened here, the folder of logos, whose pictures stay on this device, and the look, which goes by the device. */
const HERE = ["skmate.msx", "skmate.startplay", "skmate.logoFolder", LOOK_KEY, ROUGH_KEY];

const wanted = (key: string) => key.startsWith(PREFIX) && !CACHES.some((c) => key.startsWith(c)) && !PASSING.some((p) => key.startsWith(p)) && HERE.indexOf(key) < 0;

export function buildBackup(store: Pick<Storage, "length" | "key" | "getItem">, at = Date.now()): Backup {
  const items: Record<string, string> = {};
  for (let i = 0; i < store.length; i++) {
    const k = store.key(i);
    if (!k || !wanted(k)) continue; // before the value is read: a playlist's copy is megabytes, and this runs every minute
    const v = store.getItem(k);
    if (v !== null) items[k] = v;
  }
  return { app: "skmate-web", version: 1, at, items };
}

/** The backup in a file's text, or null when the text is not one of ours. */
export function parseBackup(text: string): Backup | null {
  try {
    const o = JSON.parse(text) as Partial<Backup>;
    if (o.app !== "skmate-web" || o.version !== 1 || !o.items || typeof o.items !== "object") return null;
    const items: Record<string, string> = {};
    for (const [k, v] of Object.entries(o.items)) if (typeof v === "string" && wanted(k)) items[k] = v;
    return { app: "skmate-web", version: 1, at: typeof o.at === "number" ? o.at : 0, items };
  } catch {
    return null;
  }
}

/**
 * What [b] holds in place of what is here: the downloads go first (playlists are kept by a number, and this TV's "1" is
 * another list than the one that came), then the viewer's own keys. A store too full for it: all as it was, and 0.
 */
export function restoreBackup(b: Backup, store: Pick<Storage, "length" | "key" | "getItem" | "setItem" | "removeItem">): number {
  const keys = Object.keys(b.items);
  if (keys.length === 0) return 0;
  const before = buildBackup(store).items;
  clearDownloads(store);
  const put = (items: Record<string, string>, old: Record<string, string>) => {
    for (const k of Object.keys(old)) if (!(k in items)) store.removeItem(k);
    for (const k of Object.keys(items)) store.setItem(k, items[k] as string);
  };
  try { put(b.items, before); return keys.length; } catch {
    try { put(before, b.items); } catch { /* as much as fits */ }
    return 0;
  }
}

/** Removes the downloaded playlists and guides (the viewer's own choices stay). */
export function clearCaches(store: Pick<Storage, "length" | "key" | "removeItem">): number {
  const doomed: string[] = [];
  for (let i = 0; i < store.length; i++) {
    const k = store.key(i);
    if (k && CACHES.some((c) => k.startsWith(c))) doomed.push(k);
  }
  doomed.forEach((k) => store.removeItem(k));
  return doomed.length;
}

const CLEAR_GUIDE = "skmate.clearGuide";

/**
 * Settings › clear cache: the downloaded playlists go now, the guide database at the next start (here it is open and
 * cannot be deleted). The viewer's own choices, and playlists added from a file, stay. The caller reloads the app.
 */
export function clearDownloads(store: Pick<Storage, "length" | "key" | "removeItem" | "setItem"> = localStorage): void {
  clearCaches(store);
  try { store.setItem(CLEAR_GUIDE, "1"); } catch { /* storage full: the guide stays until it renews */ }
}

/** At start, before the app opens the guide database: deletes it when [clearDownloads] asked. Never waits over 3 s. */
export function finishClearing(): Promise<void> {
  try {
    if (localStorage.getItem(CLEAR_GUIDE) !== "1" || typeof indexedDB === "undefined") return Promise.resolve();
    localStorage.removeItem(CLEAR_GUIDE);
    return new Promise<void>((done) => {
      const timer = setTimeout(done, 3000);
      const end = () => { clearTimeout(timer); done(); };
      const req = indexedDB.deleteDatabase("skmate-guide");
      req.onsuccess = end; req.onerror = end; req.onblocked = end;
    });
  } catch { return Promise.resolve(); }
}
