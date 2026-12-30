/*
 * Where the guide is kept between starts: IndexedDB on a TV (hundreds of megabytes are allowed there, against the
 * 5 MB of localStorage), and a plain Map where IndexedDB is missing or refuses (tests, a private window, an engine
 * that never answers). One small interface, so the guide code above it is the same either way.
 */

import { packRecord, unpackRecord } from "./pack";

/** Keys from [lo] (included) to [hi] (excluded). */
export type KeyRange = [string, string];

/** The keys that start with [prefix]. */
export const prefixRange = (prefix: string): KeyRange => [prefix, prefix + "\uffff"];

export interface GuideKv {
  /** True when what is written survives a restart (IndexedDB), false for the in-memory stand-in. */
  readonly persistent: boolean;
  get<T>(key: string): Promise<T | undefined>;
  /**
   * Hands [each] the values under [prefix] one at a time, in key order. With IndexedDB every value is its own task,
   * so reading a big part of the guide never holds the screen for long.
   */
  scan(prefix: string, each: (key: string, value: unknown) => void): Promise<void>;
  /** Removes every key in [drops], then writes [puts], in one transaction: a reader sees all of it or none. */
  write(puts: ReadonlyArray<[string, unknown]>, drops?: readonly KeyRange[]): Promise<void>;
  /** The TV gives the app little room (a Samsung of 2019: 13 MB): fewer days are kept, see [SMALL_QUOTA]. */
  readonly small?: boolean;
  /** The guide's rows are written packed (a fifth of the room), read either way: set for a TV with little room. */
  packed?: boolean;
  /** The whole database made anew when it has no room for a second copy of the guide. Resolves true when it was. */
  makeRoom?(): Promise<boolean>;
  /** The whole database made anew. */
  reset?(): Promise<void>;
  /** What the app has taken of its room; null when the engine does not tell. */
  roomTaken?(): Promise<{ usage: number; quota: number } | null>;
}

/** Less room than this does not hold a week of a big playlist's guide, let alone the old one beside the new. */
export const SMALL_QUOTA = 60 * 1024 * 1024;

interface Room { usage: number; quota: number }
async function room(): Promise<Room | null> {
  try {
    const e = await navigator.storage?.estimate?.();
    return e && e.quota ? { usage: e.usage ?? 0, quota: e.quota } : null;
  } catch { return null; }
}

/** Whether a new guide beside what is stored would not fit: more than 45 % of the room is taken. Pure, so it is tested. */
export const noRoom = (r: Room | null): boolean => !!r && r.usage > r.quota * 0.45;

/** The stand-in: a Map, values kept as they are given (the writer never changes a value it has handed over). */
export class MemoryKv implements GuideKv {
  readonly persistent = false;
  private readonly map = new Map<string, unknown>();

  get<T>(key: string): Promise<T | undefined> { return Promise.resolve(this.map.get(key) as T | undefined); }

  async scan(prefix: string, each: (key: string, value: unknown) => void): Promise<void> {
    const [lo, hi] = prefixRange(prefix);
    const keys: string[] = [];
    this.map.forEach((_, k) => { if (k >= lo && k < hi) keys.push(k); });
    keys.sort();
    for (const k of keys) each(k, this.map.get(k));
  }

  write(puts: ReadonlyArray<[string, unknown]>, drops: readonly KeyRange[] = []): Promise<void> {
    if (drops.length > 0) {
      const gone: string[] = [];
      this.map.forEach((_, k) => { if (drops.some(([lo, hi]) => k >= lo && k < hi)) gone.push(k); });
      for (const k of gone) this.map.delete(k);
    }
    for (const [k, v] of puts) this.map.set(k, v);
    return Promise.resolve();
  }

  /** How many keys are kept (tests). */
  get size(): number { return this.map.size; }
  keys(): string[] { return Array.from(this.map.keys()).sort(); }
}

const STORE = "kv";
/** The engine lets go of a store nobody has open two seconds after the last one closed it. */
const ROOM_BACK_MS = 3_000;

const opened = (v: unknown): unknown => (v instanceof Uint8Array ? unpackRecord(v) : v);

class IdbKv implements GuideKv {
  readonly persistent = true;
  packed = false;
  constructor(private db: IDBDatabase, private readonly name: string, readonly small: boolean) {}

  roomTaken(): Promise<Room | null> { return room(); }

  /**
   * Rows deleted one by one leave their space taken: Chromium's store frees it only when it tidies itself, and at a full
   * quota it never gets to. A Samsung with 13 MB stood at "13.7 MB used" with not one row in it, so no guide was ever
   * kept and the whole download ran again, beside the remote, at every start. Deleting the database does free it, once
   * nothing of the app holds any database open: see [reset].
   */
  async makeRoom(): Promise<boolean> {
    if (!noRoom(await room())) return false;
    await this.reset();
    return true;
  }

  /**
   * All databases of an app lie in one store, which gives the room of a deleted one back only after its last connection
   * has been closed for a moment. Opened again at once, the store stayed as full as before (1 of 45 MB could be written),
   * and the guide was given up for a week (webOS 7 after an update, #4851).
   */
  async reset(): Promise<void> {
    this.db.close();
    await new Promise<void>((resolve) => {
      const timer = setTimeout(resolve, 10_000);
      const done = () => { clearTimeout(timer); resolve(); };
      try {
        const req = indexedDB.deleteDatabase(this.name);
        req.onsuccess = done;
        req.onerror = done;
      } catch { done(); }
    });
    await new Promise<void>((resolve) => { setTimeout(resolve, ROOM_BACK_MS); });
    const next = await openDb(this.name, 20_000);
    if (!next) throw new Error("guide store did not open again");
    this.db = next;
  }

  get<T>(key: string): Promise<T | undefined> {
    return new Promise((resolve, reject) => {
      try {
        const req = this.db.transaction(STORE, "readonly").objectStore(STORE).get(key);
        req.onsuccess = () => resolve(opened(req.result) as T | undefined);
        req.onerror = () => reject(req.error);
      } catch (e) { reject(e); }
    });
  }

  scan(prefix: string, each: (key: string, value: unknown) => void): Promise<void> {
    return new Promise((resolve, reject) => {
      try {
        const [lo, hi] = prefixRange(prefix);
        const req = this.db.transaction(STORE, "readonly").objectStore(STORE).openCursor(IDBKeyRange.bound(lo, hi, false, true));
        req.onsuccess = () => {
          const cursor = req.result;
          if (!cursor) { resolve(); return; }
          try { each(String(cursor.key), opened(cursor.value)); } catch (e) { reject(e); return; }
          cursor.continue();
        };
        req.onerror = () => reject(req.error);
      } catch (e) { reject(e); }
    });
  }

  write(puts: ReadonlyArray<[string, unknown]>, drops: readonly KeyRange[] = []): Promise<void> {
    return new Promise((resolve, reject) => {
      try {
        const tx = this.db.transaction(STORE, "readwrite");
        const store = tx.objectStore(STORE);
        for (const [lo, hi] of drops) if (lo < hi) store.delete(IDBKeyRange.bound(lo, hi, false, true));
        for (const [k, v] of puts) store.put(this.packed && /^[bx]\|/.test(k) ? packRecord(v) : v, k);
        tx.oncomplete = () => resolve();
        tx.onabort = () => reject(tx.error ?? new Error("aborted"));
        tx.onerror = (e) => { e.preventDefault(); }; // the abort that follows reports it
      } catch (e) { reject(e); }
    });
  }
}

/** True for the error a full disk (or the browser's share of it) gives. */
export function isQuotaError(e: unknown): boolean {
  const { name = "", message = "" } = (e as { name?: string; message?: string } | null) ?? {};
  return name === "QuotaExceededError" || name === "NS_ERROR_DOM_QUOTA_REACHED" || /exceeded the quota|QuotaExceeded/i.test(message);
}

/**
 * Opens the guide's IndexedDB, or null when there is none or it does not answer within [timeoutMs] (some engines
 * never fire an event when storage is blocked): the caller then keeps the guide in memory for the session.
 * The wait is long on purpose: a slow TV reading a big playlist at the start took more than 4 s to answer, and the
 * guide, kept in memory only, was downloaded again at every start (Tizen 4, #3596).
 */
export async function openGuideKv(name = "skmate-guide", timeoutMs = 20_000): Promise<GuideKv | null> {
  const db = await openDb(name, timeoutMs);
  if (!db) return null;
  const r = await Promise.race([room(), new Promise<null>((ok) => { setTimeout(() => ok(null), 2_000); })]);
  return new IdbKv(db, name, !!r && r.quota < SMALL_QUOTA);
}

function openDb(name: string, timeoutMs: number): Promise<IDBDatabase | null> {
  return new Promise((resolve) => {
    let factory: IDBFactory | undefined;
    try { factory = typeof indexedDB === "undefined" ? undefined : indexedDB; } catch { factory = undefined; }
    if (!factory) { resolve(null); return; }
    let settled = false;
    const finish = (db: IDBDatabase | null) => { if (!settled) { settled = true; clearTimeout(timer); resolve(db); } };
    const timer = setTimeout(() => finish(null), timeoutMs);
    let req: IDBOpenDBRequest;
    try { req = factory.open(name, 1); } catch { finish(null); return; }
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE)) db.createObjectStore(STORE);
    };
    req.onsuccess = () => {
      const db = req.result;
      if (settled) { db.close(); return; }
      // Another tab upgrading the database: this one steps aside rather than block it.
      db.onversionchange = () => db.close();
      finish(db);
    };
    req.onerror = () => finish(null);
  });
}
