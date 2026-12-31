import { readEnv } from "@skmate/ui";
import { detectPlatform } from "./index";

/*
 * Files of this device, for the in-app explorer. A browser and the TVs without a file API use the system's own file
 * dialog (an <input type=file>); a Samsung (Tizen) has tizen.filesystem, so the app lists folders itself: Downloads,
 * Documents and every USB drive. webOS gives a web app no file API
 * and its browser opens no dialog either, so nothing to choose a file is offered there (#4328).
 */

export interface FsEntry {
  name: string;
  /** What `list` and `read` take back: a virtual path ("downloads/a.m3u") or a storage path ("removable_sda1/a.m3u"). */
  path: string;
  dir: boolean;
  /** Bytes; unknown for a folder. */
  size?: number;
  /** A root (Downloads, a USB drive) carries its kind so the explorer can name it. */
  root?: "downloads" | "documents" | "usb";
}

export interface FsProvider {
  roots(): Promise<FsEntry[]>;
  list(path: string): Promise<FsEntry[]>;
  read(path: string): Promise<string>;
  /** A picture as a data address. */
  picture(path: string): Promise<string>;
  /** Any other file that is not text, as a data address. */
  packed(path: string): Promise<string>;
}

/** A playlist or a backup is text; a file bigger than this is not one, and a TV would choke on reading it. */
export const MAX_FILE_BYTES = 40 * 1024 * 1024;

/** A logo: a photograph of a camera is more than an old TV can unpack. */
export const PICTURE_FILE_BYTES = 5 * 1024 * 1024;

export type FileKind = "playlist" | "backup" | "picture";

/** The largest file of a kind that is opened. */
export const maxBytes = (kind: FileKind): number => (kind === "picture" ? PICTURE_FILE_BYTES : MAX_FILE_BYTES);

/** What each kind of file may be called (lower case, with the dot). */
export const EXTENSIONS: Record<FileKind, readonly string[]> = {
  playlist: [".m3u", ".m3u8", ".txt"],
  backup: [".json", ".own"], // the Android app's copy is owntv-backup.own (#6655)
  picture: [".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg"],
};

/** The `accept` of the system's file dialog for a kind. */
export const ACCEPT: Record<FileKind, string> = {
  playlist: ".m3u,.m3u8,.txt,audio/x-mpegurl,application/vnd.apple.mpegurl",
  backup: "application/json,.json,.own",
  picture: "image/png,image/jpeg,image/webp,image/gif,image/svg+xml",
};

/** A file read as bytes, not text: a copy of the Android app. A phone's own file dialog may not know the ending. */
export const isPacked = (kind: FileKind, name: string): boolean => kind === "backup" && !/\.(json|txt)$/i.test(name);

export function wanted(name: string, exts: readonly string[]): boolean {
  const n = name.toLowerCase();
  return exts.some((e) => n.endsWith(e));
}

/** Folders first, then files, each by name as a person reads it (numbers in order); dot-files and unwanted files left out. */
export function arrange(entries: readonly FsEntry[], exts: readonly string[]): FsEntry[] {
  const by = (a: FsEntry, b: FsEntry) => a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: "base" });
  const visible = entries.filter((e) => !e.name.startsWith(".") && (e.dir || wanted(e.name, exts)));
  return [...visible.filter((e) => e.dir).sort(by), ...visible.filter((e) => !e.dir).sort(by)];
}

/** "812 B", "14 KB", "2.4 MB". */
export function sizeText(bytes: number | undefined): string {
  if (bytes === undefined || !isFinite(bytes) || bytes < 0) return "";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(bytes < 10 * 1024 * 1024 ? 1 : 0)} MB`;
}

// ----- Tizen (tizen.filesystem) -----

interface TFile {
  name: string; fullPath: string; isDirectory: boolean; fileSize?: number;
  listFiles(ok: (files: TFile[]) => void, fail: (e: unknown) => void): void;
  readAsText(ok: (text: string) => void, fail: (e: unknown) => void, encoding?: string): void;
  openStream?(mode: string, ok: (s: TStream) => void, fail: (e: unknown) => void, encoding?: string): void;
  close?(): void;
}
interface TStream { eof: boolean; read(chars: number): string; readBase64?(bytes: number): string; readBytes?(bytes: number): number[]; close(): void }
interface TStorage { label: string; type: string; state: string }
interface TFs {
  listStorages(ok: (s: TStorage[]) => void, fail: (e: unknown) => void): void;
  resolve(location: string, ok: (f: TFile) => void, fail: (e: unknown) => void, mode?: string): void;
}

function tizenFs(): TFs | null {
  const fs = (window as unknown as { tizen?: { filesystem?: TFs } }).tizen?.filesystem;
  return fs && typeof fs.resolve === "function" ? fs : null;
}

function open(fs: TFs, path: string): Promise<TFile> {
  return new Promise((ok, fail) => { try { fs.resolve(path, ok, fail, "r"); } catch (e) { fail(e); } });
}

const STREAM_CHARS = 1_000_000;

/** A file read through its stream, a million characters at a time. */
function readStream(file: TFile): Promise<string> {
  return new Promise<string>((done, fail) => {
    if (!file.openStream) { fail(new Error("no stream")); return; }
    file.openStream("r", (stream) => {
      try {
        const parts: string[] = [];
        while (!stream.eof) parts.push(stream.read(STREAM_CHARS));
        stream.close();
        done(parts.join(""));
      } catch (e) { try { stream.close(); } catch { /* already closed */ } fail(e); }
    }, fail, "UTF-8");
  });
}

const MIME: Record<string, string> = { png: "image/png", jpg: "image/jpeg", jpeg: "image/jpeg", webp: "image/webp", gif: "image/gif", svg: "image/svg+xml" };

/** A small file whole, as a data address (FileStream.readBase64; readBytes where a set has only that). */
export function readPicture(file: TFile): Promise<string> {
  const mime = MIME[(/\.([a-z0-9]+)$/i.exec(file.name)?.[1] ?? "").toLowerCase()], size = file.fileSize ?? 0;
  return new Promise<string>((done, fail) => {
    if (size > PICTURE_FILE_BYTES) { fail(new Error("big")); return; }
    if (!file.openStream || !mime || size <= 0) { fail(new Error("no stream")); return; }
    file.openStream("r", (stream) => {
      try {
        let body = "";
        if (stream.readBase64) body = stream.readBase64(size).replace(/\s+/g, "");
        else if (stream.readBytes) body = btoa(stream.readBytes(size).map((b) => String.fromCharCode(b & 255)).join(""));
        stream.close();
        if (body) done(`data:${mime};base64,${body}`); else fail(new Error("empty"));
      } catch (e) { try { stream.close(); } catch { /* already closed */ } fail(e); }
    }, fail);
  });
}

/** Bytes asked of a stream at once: a multiple of three, so the pieces of base64 join. */
const PACKED_BYTES = 300_000;

/** A file of any kind whole, as a data address, a piece at a time. */
export function readPacked(file: TFile): Promise<string> {
  const size = file.fileSize ?? 0;
  return new Promise<string>((done, fail) => {
    if (size > MAX_FILE_BYTES) { fail(new Error("big")); return; }
    if (!file.openStream || size <= 0) { fail(new Error("no stream")); return; }
    file.openStream("r", (stream) => {
      try {
        const out: string[] = [];
        for (let left = size; left > 0; left -= PACKED_BYTES) {
          const n = Math.min(left, PACKED_BYTES);
          if (stream.readBytes) {
            const b = stream.readBytes(n), text: string[] = [];
            for (let i = 0; i < b.length; i += 4096) text.push(String.fromCharCode.apply(null, b.slice(i, i + 4096).map((x) => x & 255)));
            out.push(btoa(text.join("")));
          } else if (stream.readBase64) out.push(stream.readBase64(n).replace(/\s+/g, ""));
        }
        stream.close();
        const body = out.join("");
        if (body) done(`data:application/octet-stream;base64,${body}`); else fail(new Error("empty"));
      } catch (e) { try { stream.close(); } catch { /* already closed */ } fail(e); }
    }, fail);
  });
}

function tizenProvider(fs: TFs): FsProvider {
  const entry = (f: TFile, dir: string): FsEntry => ({
    name: f.name, path: f.fullPath || `${dir}/${f.name}`, dir: f.isDirectory, size: f.isDirectory ? undefined : f.fileSize,
  });
  return {
    async roots() {
      const out: FsEntry[] = [];
      for (const [name, root] of [["downloads", "downloads"], ["documents", "documents"]] as const) {
        try { await open(fs, name); out.push({ name, path: name, dir: true, root }); } catch { /* this TV has no such folder */ }
      }
      const storages = await new Promise<TStorage[]>((ok) => { try { fs.listStorages(ok, () => ok([])); } catch { ok([]); } });
      for (const s of storages) {
        if (s.type !== "EXTERNAL" || (s.state && s.state !== "MOUNTED")) continue;
        out.push({ name: s.label, path: s.label, dir: true, root: "usb" });
      }
      return out;
    },
    async list(path) {
      const dir = await open(fs, path);
      const files = await new Promise<TFile[]>((ok, fail) => { try { dir.listFiles(ok, fail); } catch (e) { fail(e); } });
      return files.map((f) => entry(f, path));
    },
    async read(path) {
      const file = await open(fs, path);
      if ((file.fileSize ?? 0) > MAX_FILE_BYTES) throw new Error("big");
      const text = await new Promise<string>((ok, fail) => { try { file.readAsText(ok, fail, "UTF-8"); } catch (e) { fail(e); } }).catch(() => "");
      if (text.trim() !== "") return text;
      // readAsText gave nothing (a big file on some TVs): the same file read through a stream, a piece at a time.
      return readStream(file);
    },
    picture: (path) => open(fs, path).then(readPicture),
    packed: (path) => open(fs, path).then(readPacked),
  };
}

// ----- A made-up disk to try the explorer in a browser (dev builds, `?fsdemo`) -----

function demoProvider(): FsProvider {
  const m3u = "#EXTM3U\n#EXTINF:-1 group-title=\"Demo\",Demo One\nhttp://example.com/1.m3u8\n#EXTINF:-1 group-title=\"Demo\",Demo Two\nhttp://example.com/2.m3u8\n";
  const tree: Record<string, FsEntry[]> = {
    "": [
      { name: "downloads", path: "downloads", dir: true, root: "downloads" },
      { name: "documents", path: "documents", dir: true, root: "documents" },
      { name: "SANDISK", path: "usb1", dir: true, root: "usb" },
    ],
    downloads: [
      { name: "channels.m3u", path: "downloads/channels.m3u", dir: false, size: 1_450_000 },
      { name: "sport.m3u8", path: "downloads/sport.m3u8", dir: false, size: 38_000 },
      { name: "skmate-backup-2026-12-01.json", path: "downloads/b.json", dir: false, size: 9_200 },
      { name: "owntv-backup.own", path: "downloads/a.own", dir: false, size: 14_000 },
      { name: "photo.jpg", path: "downloads/photo.jpg", dir: false, size: 3_000_000 },
      { name: "Playlists", path: "downloads/Playlists", dir: true },
      { name: ".hidden.m3u", path: "downloads/.hidden.m3u", dir: false, size: 10 },
    ],
    "downloads/Playlists": [{ name: "kids.m3u", path: "downloads/Playlists/kids.m3u", dir: false, size: 12_300 }],
    documents: [],
    usb1: [{ name: "iptv.m3u", path: "usb1/iptv.m3u", dir: false, size: 640_000 }],
  };
  const wait = <T,>(v: T) => new Promise<T>((ok) => setTimeout(() => ok(v), 120));
  return {
    roots: () => wait(tree[""]!),
    list: (path) => (path in tree ? wait(tree[path]!) : Promise.reject(new Error("no folder"))),
    picture: () => wait("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='320' height='200'%3E%3Crect width='320' height='200' fill='%23c22'/%3E%3C/svg%3E"),
    packed: () => wait("data:application/octet-stream;base64,AAAA"),
    read: (path) => (path.endsWith(".json") ? wait('{"skmate":"demo"}') : path.endsWith("kids.m3u") ? wait("not a playlist") : wait(m3u)),
  };
}

/** The app's own explorer, where the device lets it list folders; null where only the system dialog can pick a file. */
export function fsProvider(): FsProvider | null {
  if (import.meta.env.DEV && /[?&]fsdemo\b/.test(location.search)) return demoProvider();
  if (detectPlatform() !== "tizen") return null;
  const fs = tizenFs();
  return fs ? tizenProvider(fs) : null;
}

/** Whether a "choose a file" row makes sense here: a browser or a Tizen with file access. On webOS the row did nothing. */
export function canPickFiles(ua: string = navigator.userAgent): boolean {
  const p = detectPlatform();
  // The browser of a TV of another make (Philips, Hisense, Vewd) opens no dialog for a file either: the phone sends it.
  if (p === "browser" && !/Android/i.test(ua) && /HbbTV|NETTV|Smart-?TV|Philips|VIDAA|\bOMI\/|\bOPR\/[^ ]+ .*\bTV\b/i.test(ua)) return false;
  return p !== "webos" && (p !== "tizen" || fsProvider() !== null);
}

/** Media Station X shows the site in a window of its own, where a television has no file dialog. */
const inMsx = (): boolean => { try { return !!readEnv().msx; } catch { return false; } };

/** Whether a picture can be chosen here: as any file, but not from Media Station X. */
export const canPickPicture = (): boolean => canPickFiles() && (fsProvider() !== null || !inMsx());

/** Whether a whole folder can be chosen: a computer's browser and the program for Windows and Linux, which is one. */
export function canPickFolder(ua: string = navigator.userAgent, field: object | null = typeof HTMLInputElement === "undefined" ? null : HTMLInputElement.prototype): boolean {
  if (detectPlatform(ua) !== "browser" || !field || !("webkitdirectory" in field)) return false;
  // Phones and Android boxes have the attribute as well, and it opens nothing there.
  return !/Android|iPhone|iPad|iPod|\bTV\b|SmartTV|CrKey/i.test(ua) && !inMsx();
}
