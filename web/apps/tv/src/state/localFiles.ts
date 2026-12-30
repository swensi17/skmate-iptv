import { allKeys } from "./idbKeys";
import { parseM3U } from "@skmate/core";
import { packText, unpackText } from "@skmate/epg";
import { scoped } from "./scope";

// A playlist opened from a file has no address to fetch it from again: its text is the only copy, so it is kept in
// IndexedDB (no 5 MB limit as in localStorage), per profile, under its own `local:` address.

export const LOCAL_PREFIX = "local:";

export function isLocal(url: string): boolean {
  return url.startsWith(LOCAL_PREFIX);
}

/** A new address for a file's playlist. */
export function localUrl(now: number = Date.now(), random: number = Math.random()): string {
  return `${LOCAL_PREFIX}${now.toString(36)}${Math.floor(random * 1e6).toString(36)}`;
}

/** The playlist's name from the file's ("Мой ТВ.m3u8" → "Мой ТВ"). */
export const nameOfFile = (fileName: string): string => fileName.replace(/^.*[\\/]/, "").replace(/\.gz$/i, "").replace(/\.(m3u8?|txt)$/i, "").trim() || fileName;

/** Whether a text can hold a playlist at all, told without reading it through: a wrong file is refused before its name is asked. */
export const maybePlaylist = (text: string): boolean => text.indexOf("#EXTINF") >= 0 || text.indexOf("://") >= 0;

/** The playlist's name from the file's ("Мой ТВ.m3u8" → "Мой ТВ"), and whether the text holds any channel. */
export function readPlaylistFile(fileName: string, text: string): { name: string; ok: boolean } {
  return { name: nameOfFile(fileName), ok: parseM3U(text).length > 0 };
}

/** The guide's short copy of a playlist (useGuide.ts), by the playlist's id. */
export const SHORT_GUIDE = "guide:";

const DB = "skmate";
const STORE = "files";

function open(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === "undefined") { reject(new Error("no IndexedDB")); return; }
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => { if (!req.result.objectStoreNames.contains(STORE)) req.result.createObjectStore(STORE); };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

function run<T>(mode: IDBTransactionMode, work: (s: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  return open().then((db) => new Promise<T>((resolve, reject) => {
    const tx = db.transaction(STORE, mode);
    const req = work(tx.objectStore(STORE));
    // Only a finished transaction is on the disk: a full one still answers the request itself with success.
    tx.oncomplete = () => { resolve(req.result); db.close(); };
    tx.onabort = tx.onerror = () => { reject(tx.error ?? req.error); db.close(); };
  }));
}

function keptKeys(): Promise<string[]> {
  return open().then((db) => new Promise<string[]>((resolve, reject) => {
    const tx = db.transaction(STORE, "readonly");
    let keys: string[] = [];
    tx.oncomplete = () => { resolve(keys); db.close(); };
    tx.onabort = tx.onerror = () => { reject(tx.error); db.close(); };
    allKeys(tx.objectStore(STORE), (k) => { keys = k; });
  }));
}

const keyOf = (url: string) => scoped(`skmate.file.${url}`);

export function fileGet(url: string): Promise<string | null> {
  return fileRead(url).then((v) => (typeof v === "string" ? v : v instanceof Uint8Array ? unpackText(v) : null)).catch(() => null);
}

/**
 * Keeps a playlist's text. A TV with little room for the app takes the same list by its link (that copy is packed) and
 * refused it as a file: refused whole, it is kept packed, a fifth to a tenth of the size (#6293). As it is where it
 * fits: a version before 2.9.31, gone back to, reads only that.
 */
export async function fileKeep(url: string, text: string, put: (url: string, v: string | Uint8Array) => Promise<void> = filePut): Promise<void> {
  try { await put(url, text); } catch { await put(url, await packText(text)); }
}

/** What is kept under [url], as it was put. */
export function fileRead(url: string): Promise<unknown> { return run<unknown>("readonly", (s) => s.get(keyOf(url))); }

export function filePut(url: string, text: string | Uint8Array): Promise<void> {
  return run("readwrite", (s) => s.put(text, keyOf(url))).then(() => undefined);
}

/** Drops every kept text whose address begins with [prefix], in every profile; the viewer's own files stay. */
export function filesDrop(prefix: string): Promise<void> {
  return keptKeys()
    .then((all) => Promise.all(all.filter((k) => k.indexOf(`skmate.file.${prefix}`) === 0).map((k) => run("readwrite", (s) => s.delete(k)))))
    .then(() => undefined, () => undefined);
}

export function fileDrop(url: string): Promise<void> {
  return run("readwrite", (s) => s.delete(keyOf(url))).then(() => undefined, () => undefined);
}
