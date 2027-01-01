import type { Backup } from "./backup";
import { isFull, withRoom } from "./room";

/*
 * Backups kept on this device. A TV has no folder a web page could save a file to: the "download" said "Saved" and left
 * nothing to restore from (#4468). So each copy is kept here, in a database of its own (clearing the cache leaves it),
 * the newest five; a browser gets the file as well.
 */
const DB = "skmate-copies";
const STORE = "copies";
export const KEEP_COPIES = 5;

export interface SavedCopy { at: number; text: string }
/** Where the copies lie: the database, or a stand-in for the tests. */
export interface CopyStore { all(): Promise<SavedCopy[]>; put(c: SavedCopy): Promise<void>; drop(at: number): Promise<void> }

/** A store that is full or broken may say nothing at all, neither success nor error: "Working" stood there for good. */
export const SILENT_MS = 20_000;

function run<T>(mode: IDBTransactionMode, work: (s: IDBObjectStore) => { readonly result: T }): Promise<T> {
  return new Promise((yes, fail) => {
    if (typeof indexedDB === "undefined") { fail(new Error("no IndexedDB")); return; }
    const timer = setTimeout(() => fail(new Error("the store did not answer")), SILENT_MS);
    const ok = (v: T) => { clearTimeout(timer); yes(v); };
    const no = (e: unknown) => { clearTimeout(timer); fail(e); };
    const open = indexedDB.open(DB, 1);
    open.onupgradeneeded = () => { open.result.createObjectStore(STORE); };
    open.onerror = () => no(open.error);
    open.onsuccess = () => {
      const db = open.result;
      const tx = db.transaction(STORE, mode);
      const req = work(tx.objectStore(STORE));
      // Only a finished transaction is on the disk: a full one still answers the request itself with success.
      tx.oncomplete = () => { ok(req.result); db.close(); };
      tx.onabort = tx.onerror = () => { no(tx.error); db.close(); };
    };
  });
}

/** All there is, one by one: Chrome before 48 (Tizen 2.4-3.0, webOS 1-3) has no getAll, and no copy was ever kept there. */
export function everyCopy(s: Pick<IDBObjectStore, "openCursor">): { readonly result: SavedCopy[] } {
  const result: SavedCopy[] = [];
  const c = s.openCursor();
  c.onsuccess = () => { const at = c.result; if (at) { result.push(at.value as SavedCopy); at.continue(); } };
  return { result };
}

const device: CopyStore = {
  all: () => run("readonly", everyCopy),
  put: (c) => run("readwrite", (s) => s.put(c, c.at)).then(() => undefined),
  drop: (at) => run("readwrite", (s) => s.delete(at)).then(() => undefined),
};

/** The copies kept here, the newest first; none where the storage cannot be read. */
export function savedCopies(store: CopyStore = device): Promise<SavedCopy[]> {
  return store.all().then((list) => list.filter((c) => c && typeof c.at === "number" && typeof c.text === "string").sort((a, b) => b.at - a.at), () => []);
}

/** Keeps [b] and lets the ones beyond the newest five go; with no room, what is downloaded again goes first ([free], room.ts), then the oldest copies, one by one. Rejects when it still does not fit. */
export async function saveCopy(b: Backup, store: CopyStore = device, free?: (step: number) => Promise<void>): Promise<void> {
  const copy: SavedCopy = { at: b.at, text: JSON.stringify(b) };
  const old = await savedCopies(store);
  const room = { steps: 0 };
  for (;;) {
    try { await withRoom(() => store.put(copy), free, room); break; } catch (e) {
      // The last good copy is never given up for one that may not fit either.
      if (old.length <= 1 || !isFull(e)) throw e;
      await store.drop((old.pop() as SavedCopy).at);
    }
  }
  for (const c of old.slice(KEEP_COPIES - 1)) await store.drop(c.at).catch(() => undefined);
}

/** What to say of a copy that was not kept: only a full store is short of room, one that does not answer said so too (#5560). */
export const copyFault = (e: unknown): "bkNoRoom" | "sa_settings_backup_export_error" => (isFull(e) ? "bkNoRoom" : "sa_settings_backup_export_error");

/** "22.12.2026, 21:19", in the viewer's own time zone. */
export function copyTime(at: number): string {
  const d = new Date(at);
  const two = (n: number) => (n < 10 ? `0${n}` : String(n));
  return `${two(d.getDate())}.${two(d.getMonth() + 1)}.${d.getFullYear()}, ${two(d.getHours())}:${two(d.getMinutes())}`;
}
