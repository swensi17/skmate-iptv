import { buildBackup } from "./backup";

/*
 * A second copy of what the viewer set up (profiles, playlists, favourites, settings), in IndexedDB. An LG lost all of
 * localStorage when the TV was switched off, twice (#4119): the engine writes that file late, and a power cut leaves
 * none. At a start with nothing in localStorage the copy is put back. A cleared app has neither, so it starts fresh.
 */
const DB = "skmate-keep";
const STORE = "keep";
const KEY = "own";
const EVERY_MS = 60_000;
const WAIT_MS = 2000;
/** Written at every start: with none of them, localStorage was emptied (or this is the first start). The last is put back last. */
const MARKS = ["skmate.profiles.v1", "skmate.playlists.v1", "skmate.settings.v1"];
const LAST = "skmate.settings.v1";
/** Of this installation or this run, never put back. */
const PASSING = ["skmate.ota.", "skmate.update.", "skmate.journal", "skmate.pair.", "skmate.shell.", "skmate.clearGuide", "skmate.boot", "skmate.diag", "skmate.weather"];

type Items = Record<string, string>;
type Store = Pick<Storage, "length" | "key" | "getItem" | "setItem">;

/** The viewer's own keys, or null while there is nothing worth keeping: no playlist yet, in any profile. */
export function ownItems(store: Pick<Storage, "length" | "key" | "getItem">): Items | null {
  const all = buildBackup(store, 0).items;
  if (!all[LAST] || !Object.keys(all).some((k) => /playlists\.v1/.test(k) && /"url"/.test(all[k] as string))) return null;
  const out: Items = {};
  for (const k of Object.keys(all).sort()) if (!PASSING.some((p) => k.indexOf(p) === 0)) out[k] = all[k] as string;
  return out;
}

/** Puts [items] back into an emptied [store]; false when there was no need or the store does not take them. */
export function putBack(items: Items | null | undefined, store: Store): boolean {
  if (!items || MARKS.some((k) => store.getItem(k) !== null)) return false;
  if (!items[LAST]) return false;
  try { for (const k of Object.keys(items)) if (k !== LAST) store.setItem(k, items[k] as string); store.setItem(LAST, items[LAST] as string); } catch { /* full */ }
  return store.getItem(LAST) === items[LAST];
}

function run<T>(mode: IDBTransactionMode, work: (s: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  return new Promise((ok, no) => {
    const open = indexedDB.open(DB, 1);
    open.onupgradeneeded = () => { open.result.createObjectStore(STORE); };
    open.onerror = () => no(open.error);
    open.onsuccess = () => {
      const db = open.result;
      const req = work(db.transaction(STORE, mode).objectStore(STORE));
      req.onsuccess = () => { ok(req.result); db.close(); };
      req.onerror = () => { no(req.error); db.close(); };
    };
  });
}

/** Before the first draw: puts the copy back when localStorage came up empty. True: the page must be loaded again. */
export function restoreKept(): Promise<boolean> {
  try {
    if (MARKS.some((k) => localStorage.getItem(k) !== null) || typeof indexedDB === "undefined") return Promise.resolve(false);
    return new Promise((done) => {
      const timer = setTimeout(() => done(false), WAIT_MS);
      const end = (v: boolean) => { clearTimeout(timer); done(v); };
      run<Items | undefined>("readonly", (s) => s.get(KEY) as IDBRequest<Items | undefined>).then((x) => end(putBack(x, localStorage)), () => end(false));
    });
  } catch { return Promise.resolve(false); }
}

/** Keeps the copy current: a minute after a change at the latest, and when the app is hidden or left. */
export function installKeep(): void {
  if (typeof indexedDB === "undefined") return;
  let last = "";
  const keep = () => {
    try {
      const items = ownItems(localStorage);
      if (!items) return;
      const text = JSON.stringify(items);
      if (text === last) return;
      run("readwrite", (s) => s.put(items, KEY)).then(() => { last = text; }, () => { /* no room: tried again */ });
    } catch { /* storage off */ }
  };
  setTimeout(keep, 15_000);
  setInterval(keep, EVERY_MS);
  document.addEventListener("visibilitychange", () => { if (document.visibilityState === "hidden") keep(); });
  window.addEventListener("pagehide", keep);
}
