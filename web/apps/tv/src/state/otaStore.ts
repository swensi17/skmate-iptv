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

export function openOta(timeoutMs = 15_000): Promise<IDBDatabase> {
  return new Promise((ok, no) => {
    const timer = setTimeout(() => no(new Error("store did not answer")), timeoutMs);
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => { if (!req.result.objectStoreNames.contains(STORE)) req.result.createObjectStore(STORE); };
    req.onsuccess = () => { clearTimeout(timer); ok(req.result); };
    req.onerror = () => { clearTimeout(timer); no(req.error ?? new Error("store")); };
  });
}

/** One transaction; settled when it is on the disk (a full one answers its requests with success, then breaks off). */
export function otaTx<T>(db: IDBDatabase, mode: IDBTransactionMode, work: (s: IDBObjectStore) => IDBRequest<T> | void): Promise<T | undefined> {
  return new Promise((ok, no) => {
    const tx = db.transaction(STORE, mode);
    const req = work(tx.objectStore(STORE));
    tx.oncomplete = () => ok(req ? req.result : undefined);
    tx.onabort = tx.onerror = () => no(tx.error ?? new Error("store broke off"));
  });
}

/** Removes the files of every build but [keep]; how many went. */
export async function keepBuilds(db: IDBDatabase, keep: readonly number[]): Promise<number> {
  let n = 0;
  await otaTx(db, "readwrite", (s) => {
    const c = s.openCursor();
    c.onsuccess = () => {
      const cur = c.result;
      if (!cur) return;
      if (keep.indexOf(Number(String(cur.key).split("/")[0])) < 0) { cur.delete(); n++; }
      cur.continue();
    };
  });
  return n;
}

/** Lets go of the builds nobody will start; with [previousToo] also the one kept only to go back to (the package still holds its own). */
export async function dropOldBuilds(previousToo: boolean): Promise<number> {
  if (typeof window === "undefined" || typeof indexedDB === "undefined" || !(window as unknown as { __skmateShell?: unknown }).__skmateShell) return 0;
  const s = readOta(localStorage);
  if (previousToo && s.previous) { s.previous = null; localStorage.setItem(shellStateKey(OLD_LINE), JSON.stringify(s)); }
  const db = await openOta();
  try { return await keepBuilds(db, [s.current?.build, s.previous?.build, s.candidate?.build, __APP_BUILD__].filter((b): b is number => typeof b === "number")); } finally { db.close(); }
}

/** How long a new build must have run for a viewer's own closing to count as "it works". */
const STOOD_MS = 5000;

/** [s] once its candidate [build] has shown itself working (shell.js promote); the same state otherwise. */
export function stood(s: OtaState, build: number): OtaState {
  if (s.candidate?.build !== build) return s;
  return { current: s.candidate, previous: s.current ?? s.previous, candidate: null, tries: 0, bad: s.bad, told: false };
}

/**
 * The shell takes a new build for good only after 20 s, and gives it up when it was closed twice before that: a quick look
 * at one channel, twice, and the update was "not installed". A viewer who closes a drawn app is not a crash (which tells
 * the page nothing): the build is taken for good then too.
 */
export function installTrialEnd(): void {
  if (typeof window === "undefined" || !(window as unknown as { __skmateShell?: unknown }).__skmateShell) return;
  const since = Date.now();
  const end = () => {
    if (Date.now() - since < STOOD_MS || !document.getElementById("app")?.firstChild) return;
    try {
      const s = readOta(localStorage);
      const next = stood(s, __APP_BUILD__);
      if (next !== s) localStorage.setItem(shellStateKey(OLD_LINE), JSON.stringify(next));
    } catch { /* storage off */ }
  };
  document.addEventListener("visibilitychange", () => { if (document.hidden) end(); });
  window.addEventListener("pagehide", end);
}
