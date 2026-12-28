import { useEffect, useState } from "preact/hooks";
import type { Channel } from "@skmate/core";
import { likeness, normalizeForEpg } from "@skmate/epg";
import { detectPlatform } from "../platform";
import { PICTURE_FILE_BYTES } from "../platform/files";

/*
 * Logos given as pictures, not as addresses (4PDA 30 and 32): the ones the viewer chose for a channel, and the folder of
 * logos matched to the channels by the files' names. They are kept in a database of their own: the channel's edit holds
 * only a short "pic:<id>", so neither the settings nor their copies grow. On another device, where the picture is
 * missing, the channel has its usual logo. The folder is copied here smaller, so no access to it is needed later.
 */

/** The longest side of a kept picture. The largest place a logo has on the 1920 stage is smaller. */
export const PICTURE_SIDE = 256;
/** The longest a kept picture may be, characters of its data address (40 KB of the picture itself). */
export const PICTURE_CHARS = 56_000;
/** Pictures chosen by hand. A TV gives an app about 80 MB for the guide and the updates: these take 3.4 MB of them at most. */
export const picturesMax = (): number => (detectPlatform() === "browser" ? 500 : 60);
/** A folder (a computer only): so many files, and so much of them, characters. */
export const FOLDER_FILES = 6000;
export const FOLDER_CHARS = 100_000_000;
/** A file of the folder this small is kept as it is, without unpacking it. */
const AS_IS_BYTES = 24 * 1024;

export const PIC = "pic:";
/** The channel's logo is the one of its guide's channel, chosen by hand. */
export const GUIDE_LOGO = "guide";
/** Whether a kept edit's logo is one of ours: a guide's or a kept picture. Else it is an address. */
export const isLogoRef = (x: string): boolean => x === GUIDE_LOGO || /^pic:[a-z0-9]+$/.test(x);

const DB = "skmate-logos";
type Shelf = "mine" | "folder";
/** What is known of the folder without opening the database. Of this device only (backup.ts leaves it out). */
export const FOLDER_KEY = "skmate.logoFolder";
export interface FolderInfo { count: number; /** The files' keys begin with it: a new folder replaces the old one at once. */ gen: string }

function open(): Promise<IDBDatabase> {
  return new Promise((ok, no) => {
    if (typeof indexedDB === "undefined") { no(new Error("no IndexedDB")); return; }
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => { for (const s of ["mine", "folder"]) if (!req.result.objectStoreNames.contains(s)) req.result.createObjectStore(s); };
    req.onsuccess = () => ok(req.result);
    req.onerror = () => no(req.error ?? new Error("store"));
  });
}

/** One transaction, the connection closed after it: an open one keeps the engine from giving room back (room.ts). */
function tx<T>(shelf: Shelf, mode: IDBTransactionMode, work: (s: IDBObjectStore, give: (v: T) => void) => void): Promise<T | undefined> {
  return open().then((db) => new Promise<T | undefined>((ok, no) => {
    let out: T | undefined;
    const t = db.transaction(shelf, mode);
    t.oncomplete = () => { db.close(); ok(out); };
    t.onabort = t.onerror = () => { db.close(); no(t.error ?? new Error("store")); };
    work(t.objectStore(shelf), (v) => { out = v; });
  }));
}
const keysOf = (shelf: Shelf): Promise<string[]> => tx<string[]>(shelf, "readonly", (s, give) => { const r = s.getAllKeys(); r.onsuccess = () => give(r.result.map(String)); }).then((k) => k ?? []);
const dropKeys = (shelf: Shelf, keys: readonly string[]): Promise<unknown> => (keys.length ? tx(shelf, "readwrite", (s) => { keys.forEach((k) => { s.delete(k); }); }) : Promise.resolve());

// ----- What is read already: a row asks at once, the pictures come together a moment later -----

/** Read pictures kept at hand; the oldest go first. */
const AT_HAND = 800;
const known = new Map<string, string | null>();
const wanted = new Set<string>();
const listeners = new Set<() => void>();
const tellAll = (): void => { Array.from(listeners).forEach((f) => f()); };
let flush: ReturnType<typeof setTimeout> | null = null;

function remember(id: string, v: string | null): void {
  known.delete(id);
  known.set(id, v);
  if (known.size > AT_HAND) known.delete(known.keys().next().value as string);
}

function readWanted(): void {
  flush = null;
  const all = Array.from(wanted);
  const read = (shelf: Shelf): Promise<void> => {
    const keys = all.filter((k) => k.indexOf(`${shelf}/`) === 0).map((k) => k.slice(shelf.length + 1));
    if (!keys.length) return Promise.resolve();
    return tx(shelf, "readonly", (s) => { keys.forEach((k) => { const r = s.get(k); r.onsuccess = () => remember(`${shelf}/${k}`, typeof r.result === "string" ? r.result : null); }); })
      .then(() => undefined, () => { keys.forEach((k) => remember(`${shelf}/${k}`, null)); });
  };
  void Promise.all([read("mine"), read("folder")]).then(() => { all.forEach((k) => wanted.delete(k)); tellAll(); });
}

/** The picture; null when there is none, undefined while it is being read (the listeners are told then). */
function at(shelf: Shelf, key: string): string | null | undefined {
  const id = `${shelf}/${key}`, v = known.get(id);
  if (v !== undefined) return v;
  if (!wanted.has(id)) { wanted.add(id); if (flush === null) flush = setTimeout(readWanted, 0); }
  return undefined;
}

/** Goes up when pictures came or changed: whoever draws logos draws them again. */
export function usePictures(): number {
  const [n, setN] = useState(0);
  useEffect(() => { const f = () => setN((x) => x + 1); listeners.add(f); return () => { listeners.delete(f); }; }, []);
  return n;
}

// ----- Chosen by hand -----

const EDITS = "skmate.channelEdits.v1";
/** The pictures any profile's channels still have. */
export function usedPictures(store: Pick<Storage, "length" | "key" | "getItem">): Set<string> {
  const out = new Set<string>();
  for (let i = 0; i < store.length; i++) {
    const k = store.key(i);
    if (!k || k.indexOf(EDITS) !== 0) continue;
    (store.getItem(k) ?? "").replace(/"pic:([a-z0-9]+)"/g, (_, id: string) => { out.add(id); return ""; });
  }
  return out;
}

export type PictureTrouble = "bad" | "full";
export const troubleOf = (e: unknown): PictureTrouble => (e instanceof Error && e.message === "bad" ? "bad" : "full");

/**
 * Keeps [picture] (a data address) and gives the reference for the channel's edit. Those no channel has any more go
 * first. Fails with "bad" (not a picture) or "full".
 */
export async function keepPicture(picture: string): Promise<string> {
  const small = await shrink(picture);
  const used = usedPictures(localStorage);
  const keys = await keysOf("mine");
  await dropKeys("mine", keys.filter((k) => !used.has(k)));
  if (keys.filter((k) => used.has(k)).length >= picturesMax()) throw new Error("full");
  const id = `${Date.now().toString(36)}${Math.floor(Math.random() * 1e6).toString(36)}`;
  await tx("mine", "readwrite", (s) => { s.put(small, id); });
  remember(`mine/${id}`, small);
  tellAll();
  return PIC + id;
}

/** The sides tried one after another until the picture is short enough: 96 always is, even unpacked. */
export const SIDES = [PICTURE_SIDE, 192, 128, 96] as const;

function load(src: string): Promise<HTMLImageElement> {
  return new Promise((ok, no) => {
    const img = new Image();
    img.onload = () => (img.naturalWidth > 0 && img.naturalHeight > 0 ? ok(img) : no(new Error("bad")));
    img.onerror = () => no(new Error("bad"));
    img.src = src;
  });
}

/** [picture] no larger than a logo needs; one that is small already stays as it is. */
export async function shrink(picture: string): Promise<string> {
  if (!/^data:image\//i.test(picture)) throw new Error("bad");
  const img = await load(picture);
  const w = img.naturalWidth, h = img.naturalHeight, most = Math.max(w, h);
  if (picture.length <= PICTURE_CHARS && most <= PICTURE_SIDE) return picture;
  const cv = document.createElement("canvas"), ctx = cv.getContext("2d");
  if (!ctx) throw new Error("bad");
  for (const side of SIDES) {
    const k = Math.min(1, side / most);
    cv.width = Math.max(1, Math.round(w * k)); cv.height = Math.max(1, Math.round(h * k)); // also wipes it
    ctx.imageSmoothingQuality = "high";
    ctx.drawImage(img, 0, 0, cv.width, cv.height);
    const out = cv.toDataURL("image/png");
    if (out.length <= PICTURE_CHARS) return out;
  }
  throw new Error("bad");
}

// ----- The folder -----

/** "Логотипы/Первый канал.png" → "Первый канал". */
export const stemOf = (path: string): string => path.replace(/^.*[\\/]/, "").replace(/\.[a-z0-9]+$/i, "");
export const isPicture = (name: string): boolean => /\.(png|jpe?g|webp|gif|svg)$/i.test(name) && !/(^|[\\/])\./.test(name);

/** What two spellings of a name have in common: "Матч! ТВ HD" and "матч-тв" are one. */
const bare = (name: string): string => normalizeForEpg(name).replace(/ /g, "");
/** "Первый канал (+2)" is the first channel too. */
const unshifted = (name: string): string => name.replace(/\s*\(?\+\s?\d{1,2}\)?(?=\s|$)/g, " ");

/**
 * The files of a folder by their names. Only the same name matches by itself: a wrong logo in place of the playlist's
 * good one is worse than none, and a similar one is chosen in the channel's menu.
 */
export class LogoNames {
  private readonly exact = new Map<string, string>();
  private readonly items: Array<{ key: string; name: string; norm: string }> = [];
  private readonly found = new Map<string, string | null>();

  constructor(keys: readonly string[]) {
    for (const key of keys) {
      const name = stemOf(key), b = bare(name);
      this.items.push({ key, name, norm: normalizeForEpg(name) });
      if (b !== "" && !this.exact.has(b)) this.exact.set(b, key);
    }
  }

  get size(): number { return this.items.length; }

  /** The channel's file: by the names it has, then by its tvg-id (a bare number in one list means nothing in another). */
  of(c: Pick<Channel, "name" | "ownName" | "tvgName" | "tvgId">): string | null {
    const id = c.tvgId && !/^\d+$/.test(c.tvgId) ? c.tvgId : "";
    const memo = `${c.name}|${c.ownName ?? ""}|${c.tvgName ?? ""}|${id}`;
    const had = this.found.get(memo);
    if (had !== undefined) return had;
    let hit: string | null = null;
    const names = [c.name, c.ownName, c.tvgName].filter((x): x is string => !!x);
    for (const n of names.concat(names.map(unshifted), id ? [id] : [])) {
      const b = bare(n);
      hit = (b !== "" && this.exact.get(b)) || null;
      if (hit) break;
    }
    this.found.set(memo, hit);
    return hit;
  }

  /** The files most like [name] first; with [query], only those that have its words or look like it. */
  like(name: string, query = "", limit = 40): Array<{ key: string; name: string }> {
    const words = query.toLowerCase().replace(/ё/g, "е").split(/\s+/).filter(Boolean);
    const q = normalizeForEpg(query), to = words.length ? q : normalizeForEpg(unshifted(name));
    const out: Array<{ key: string; name: string; s: number }> = [];
    for (const it of this.items) {
      const low = it.name.toLowerCase().replace(/ё/g, "е"), has = words.length > 0 && words.every((w) => low.indexOf(w) >= 0);
      const s = likeness(to, it.norm) + (has ? 1 : 0);
      if (words.length === 0 || has || s >= 0.85) out.push({ key: it.key, name: it.name, s });
    }
    return out.sort((a, b) => b.s - a.s || (a.name < b.name ? -1 : 1)).slice(0, limit);
  }
}

export function folderInfo(): FolderInfo | null {
  try {
    const v = JSON.parse(localStorage.getItem(FOLDER_KEY) ?? "null") as Partial<FolderInfo> | null;
    return v && typeof v.gen === "string" && v.gen && typeof v.count === "number" ? { count: v.count, gen: v.gen } : null;
  } catch { return null; }
}

/** undefined: not asked for yet; null: no folder. */
let info: FolderInfo | null | undefined;
let names: LogoNames | null = null;
let reading = false;

/** The folder's names; null without a folder, undefined while they are read. */
export function folderNames(): LogoNames | null | undefined {
  if (info === undefined) info = folderInfo();
  if (info === null) return null;
  if (names) return names;
  if (!reading) {
    reading = true;
    const gen = info.gen;
    void keysOf("folder").catch(() => [] as string[]).then((keys) => {
      reading = false;
      if (info && info.gen === gen) names = new LogoNames(keys.filter((k) => k.indexOf(`${gen}/`) === 0).sort());
      tellAll();
    });
  }
  return undefined;
}

export const folderPicture = (key: string): string | null | undefined => at("folder", key);

/** Copying a folder now: how many files of how many; null when nothing is copied. */
let copying: { done: number; of: number } | null = null;
export const folderCopying = (): { done: number; of: number } | null => copying;

const readFile = (f: File): Promise<string> => new Promise((ok, no) => {
  const r = new FileReader();
  r.onload = () => ok(String(r.result ?? ""));
  r.onerror = () => no(new Error("bad"));
  r.readAsDataURL(f);
});

/**
 * Takes the pictures of a chosen folder (its subfolders too) in place of the folder there was. The old one stays until
 * the new one is whole. Answers with what is wrong, or null.
 */
export async function takeFolder(files: readonly File[]): Promise<"empty" | "full" | null> {
  if (copying) return null;
  const pathOf = (f: File): string => (f as unknown as { webkitRelativePath?: string }).webkitRelativePath || f.name;
  const list = files.filter((f) => isPicture(pathOf(f)) && f.size > 0 && f.size <= PICTURE_FILE_BYTES)
    .sort((a, b) => (pathOf(a) < pathOf(b) ? -1 : 1)).slice(0, FOLDER_FILES);
  if (list.length === 0) return "empty";
  const gen = Date.now().toString(36);
  copying = { done: 0, of: list.length };
  tellAll();
  let count = 0, chars = 0, trouble: "empty" | "full" | null = null;
  try {
    for (let i = 0; i < list.length && chars < FOLDER_CHARS; i += 40) {
      const some: Array<[string, string]> = [];
      for (const f of list.slice(i, i + 40)) {
        try {
          const raw = await readFile(f);
          const p = f.size <= AS_IS_BYTES && /^data:image\//i.test(raw) ? raw : await shrink(raw);
          some.push([`${gen}/${pathOf(f)}`, p]);
          chars += p.length;
        } catch { /* a broken file: the rest go on */ }
      }
      await tx("folder", "readwrite", (s) => { some.forEach(([k, v]) => { s.put(v, k); }); });
      count += some.length;
      copying = { done: Math.min(list.length, i + 40), of: list.length };
      tellAll();
    }
    if (count === 0) trouble = "empty";
    else {
      const next: FolderInfo = { count, gen };
      localStorage.setItem(FOLDER_KEY, JSON.stringify(next));
      info = next; names = null; reading = false;
    }
  } catch { trouble = "full"; }
  // The old folder, or what was copied of the one that did not fit.
  const keep = info ? `${info.gen}/` : null;
  await keysOf("folder").then((keys) => dropKeys("folder", keys.filter((k) => keep === null || k.indexOf(keep) !== 0))).catch(() => undefined);
  copying = null;
  tellAll();
  return trouble;
}

export async function dropFolder(): Promise<void> {
  try { localStorage.removeItem(FOLDER_KEY); } catch { /* storage off */ }
  info = null; names = null;
  Array.from(known.keys()).forEach((k) => { if (k.indexOf("folder/") === 0) known.delete(k); });
  tellAll();
  await tx("folder", "readwrite", (s) => { s.clear(); }).catch(() => undefined);
}

// ----- What a row asks for (views/logoPick.ts) -----

export interface Pictures {
  /** The picture chosen by hand under [ref]. */
  mine(ref: string): string | null | undefined;
  /** The folder's picture for the channel. */
  folder(c: Channel): string | null | undefined;
}
export const pictures: Pictures = {
  mine: (ref) => at("mine", ref.slice(PIC.length)),
  folder(c) {
    const n = folderNames();
    if (!n) return n;
    const key = n.of(c);
    return key === null ? null : folderPicture(key);
  },
};
