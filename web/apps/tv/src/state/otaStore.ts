import { shellStateKey } from "./shellUpdates";

/*
 * The builds the TV package's shell keeps (platform/shell/shell.js: IndexedDB "skmate-ota", store "files", keys
 * "<build>/<file>"), about 5 MB each, in the same room the guide has.
 */
const DB = "skmate-ota";
const STORE = "files";
export interface BuildRef { build: number; version: string }
export interface OtaState { current: BuildRef | null; previous: BuildRef | null; candidate: BuildRef | null; tries: number; bad: number[]; [more: string]: unknown }

export const OLD_LINE = typeof __OLD_TV__ !== "undefined" && __OLD_TV__;

export function readOta(store: Pick<Storage, "getItem">, old = OLD_LINE): OtaState {
  try {
    const s = JSON.parse(store.getItem(shellStateKey(old)) ?? "null") as OtaState | null;
    if (s && typeof s === "object" && Array.isArray(s.bad)) return s;
  } catch { /* new */ }
  return { current: null, previous: null, candidate: null, tries: 0, bad: [] };
}

/** The store said nothing, neither done nor failed: a TV with a full disk does that, and an update waited for it for ever at 1 % (#6631). */
export class StoreSilent extends Error { constructor(what: string) { super(what); this.name = "StoreSilent"; } }
/** The longest file (2 MB) is on a slow TV's disk in seconds. */
const SILENT_MS = 60_000;

export function openOta(timeoutMs = 15_000): Promise<IDBDatabase> {
  return new Promise((ok, no) => {
    let late = false;
    const timer = setTimeout(() => { late = true; no(new StoreSilent("store did not answer")); }, timeoutMs);
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => { if (!req.result.objectStoreNames.contains(STORE)) req.result.createObjectStore(STORE); };
    req.onsuccess = () => { clearTimeout(timer); if (late) req.result.close(); else ok(req.result); };
    req.onerror = () => { clearTimeout(timer); no(req.error ?? new Error("store")); };
  });
}

/** One transaction; settled when it is on the disk (a full one answers its requests with success, then breaks off), or given up after [silentMs]. */
export function otaTx<T>(db: IDBDatabase, mode: IDBTransactionMode, work: (s: IDBObjectStore) => IDBRequest<T> | void, silentMs = SILENT_MS): Promise<T | undefined> {
  return new Promise((ok, no) => {
    const tx = db.transaction(STORE, mode);
    const req = work(tx.objectStore(STORE));
    const timer = setTimeout(() => { no(new StoreSilent("store silent")); try { tx.abort(); } catch { /* ended */ } }, silentMs);
    tx.oncomplete = () => { clearTimeout(timer); ok(req ? req.result : undefined); };
    tx.onabort = tx.onerror = () => { clearTimeout(timer); no(tx.error ?? new Error("store broke off")); };
  });
}

/**
 * A build just fetched, or picked to go back to, is not in the shell's record yet: whoever made room meanwhile (the guide,
 * a copy of the settings) took its files away, and the TV came up with the package's version instead.
 */
const held = new Set<number>();
export function holdBuild(build: number): void { held.add(build); }
export function freeBuild(build: number): void { held.delete(build); }

/** Whether [build] is here with its manifest, which is written last. */
export async function isKept(build: number): Promise<boolean> {
  const db = await openOta();
  try { return !!(await otaTx<unknown>(db, "readonly", (s) => s.get(`${build}/@manifest`))); } finally { db.close(); }
}

/** Removes the files of every build but [keep] and the held ones; how many went. */
export async function keepBuilds(db: IDBDatabase, keep: readonly number[]): Promise<number> {
  let n = 0;
  await otaTx(db, "readwrite", (s) => {
    const c = s.openCursor();
    c.onsuccess = () => {
      const cur = c.result;
      if (!cur) return;
      const build = Number(String(cur.key).split("/")[0]);
      if (keep.indexOf(build) < 0 && !held.has(build)) { cur.delete(); n++; }
      cur.continue();
    };
  });
  return n;
}

/** The version kept only to go back to leaves the record, wherever it stands (otaCare.ts), before its files go. */
export function forgetBefore(): void {
  const s = readOta(localStorage);
  const older = (b: BuildRef | null) => !!b && b.build !== __APP_BUILD__ && b.build < __APP_BUILD__;
  if (!older(s.previous) && !older(s.candidate)) return;
  if (older(s.previous)) s.previous = null;
  if (older(s.candidate)) { s.candidate = null; s.tries = 0; }
  localStorage.setItem(shellStateKey(OLD_LINE), JSON.stringify(s));
}

/** Lets go of the builds nobody will start; with [previousToo] also the one kept only to go back to (the package still holds its own). */
export async function dropOldBuilds(previousToo: boolean): Promise<number> {
  if (typeof window === "undefined" || typeof indexedDB === "undefined" || !(window as unknown as { __skmateShell?: unknown }).__skmateShell) return 0;
  if (previousToo) forgetBefore();
  const s = readOta(localStorage);
  const db = await openOta();
  try { return await keepBuilds(db, [s.current?.build, s.previous?.build, s.candidate?.build, __APP_BUILD__].filter((b): b is number => typeof b === "number")); } finally { db.close(); }
}
