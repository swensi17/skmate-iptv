import { fileInZip } from "@skmate/epg";
import { type Backup, buildBackup, parseBackup, restoreBackup } from "./backup";
import { androidFavorite } from "./favorites";
import { gcmOpen } from "./gcm";
import { filmMarkOf } from "./filmMarks";
import { forgetPlace } from "./place";
import { nameFromUrl, normalizeUrl, type PlaylistEntry, stalkerSource, xtreamUrl } from "./playlists";
import type { Profile, ProfileBook } from "./scope";
import { fromAndroidSettings } from "./androidSettings";

/*
 * The Android app's backup, owntv-backup.own (#6655): a ZIP with backup.json in it, or, saved with a password, the mark
 * OWNTV…, the length of a header, the header (how the key is made) and the ZIP sealed whole (BackupContainer.kt).
 *
 * What comes over: profiles, playlists by link and Xtream logins, guides, the favourite channels, an Xtream login's favourite films and shows, and the settings both
 * apps have. The rest is passed over. A copy without a password holds no passwords (the Android app leaves them out),
 * so an Xtream login in it cannot be used. Nothing here is taken away: what the copy holds is put to what is here.
 */

type Json = Record<string, unknown>;
const obj = (v: unknown): Json => (v && typeof v === "object" && !Array.isArray(v) ? v as Json : {});
const list = (v: unknown): Json[] => (Array.isArray(v) ? v.map(obj) : []);
const str = (v: unknown): string => (typeof v === "string" ? v : "");

/** What of a copy did not come. Playlists by name: Xtream logins whose password is not in it, and the rest; [pin]: the profiles (by id) left without their PIN. */
export interface Left { xtream: string[]; other: string[]; pin: string[] }
export const nothingLeft = (): Left => ({ xtream: [], other: [], pin: [] });
const any = (l: Left): boolean => l.xtream.length + l.other.length + l.pin.length > 0;

/** Kept through the restart a restore ends with, until the viewer has read it. */
const LEFT_KEY = "skmate.restoreLeft";
export function keepLeft(left: Left, store: Pick<Storage, "setItem" | "removeItem"> = localStorage): void {
  try { if (any(left)) store.setItem(LEFT_KEY, JSON.stringify(left)); else store.removeItem(LEFT_KEY); } catch { /* not said */ }
  if (any(left)) forgetPlace(); // the window waits for the settings to be closed: the restart must not open them again
}
export function keptLeft(store: Pick<Storage, "getItem"> = localStorage): Left | null {
  try {
    const o = obj(JSON.parse(store.getItem(LEFT_KEY) ?? "null")), names = (v: unknown) => (Array.isArray(v) ? v.filter((x): x is string => typeof x === "string") : []);
    const left = { xtream: names(o.xtream), other: names(o.other), pin: names(o.pin) };
    return any(left) ? left : null;
  } catch { return null; }
}

/** What [readCopy] says of a copy that opens with a password alone; "wrong": not with this one; "unable": this engine cannot open it with any. */
export type Locked = "password" | "wrong" | "unable";
const UNABLE = "unable";
const mayUnseal = (): boolean => typeof crypto !== "undefined" && !!crypto.subtle && typeof crypto.subtle.importKey === "function";
/** Why such a copy does not open: a page by http has no crypto.subtle; the rest is the engine itself. */
export const unableWhy = (at: { protocol: string } = location, secure: boolean | undefined = typeof window === "undefined" ? undefined : window.isSecureContext): "bkNeedHttps" | "bkNoSealed" => (at.protocol === "http:" && secure !== true ? "bkNeedHttps" : "bkNoSealed");

const DATA = /^data:[^,]*;base64,/;

function bytesOf(b64: string): Uint8Array {
  const s = atob(b64), out = new Uint8Array(s.length);
  for (let i = 0; i < s.length; i++) out[i] = s.charCodeAt(i);
  return out;
}

const ascii = (b: Uint8Array, from: number, to: number): string => { let s = ""; for (let i = from; i < to; i++) s += String.fromCharCode(b[i] as number); return s; };
/** By hand: the 2016 Samsung has no TextDecoder. */
function utf8(b: Uint8Array): string {
  if (typeof TextDecoder !== "undefined") return new TextDecoder().decode(b);
  let s = "";
  for (let i = 0; i < b.length; i += 8192) s += ascii(b, i, Math.min(b.length, i + 8192));
  return decodeURIComponent(escape(s));
}

/** The mark of a copy saved with a password. */
const MARK = "OWNTVBK1";

async function keyFrom(password: string, crypto_: Json): Promise<Uint8Array | null> {
  const rounds = Number(crypto_.iterations) || 210_000, salt = bytesOf(str(crypto_.salt));
  if (rounds > 2_000_000 || salt.length === 0) return null;
  try {
    const base = await crypto.subtle.importKey("raw", new TextEncoder().encode(password), "PBKDF2", false, ["deriveBits"]);
    return new Uint8Array(await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt, iterations: rounds }, base, 256));
  } catch { throw new Error(UNABLE); }
}

async function unseal(key: Uint8Array, iv: Uint8Array, box: Uint8Array): Promise<Uint8Array | null> {
  try {
    const k = await crypto.subtle.importKey("raw", key, "AES-GCM", false, ["decrypt"]);
    return new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv, tagLength: 128 }, k, box));
  } catch (e) {
    if (box.length < 200_000) return gcmOpen(key, iv, new Uint8Array(0), box);
    if ((e as Error | null)?.name === "OperationError") return null; // not this key
    throw new Error(UNABLE);
  }
}

/** The JSON inside the file [bytes] is. */
async function jsonOf(bytes: Uint8Array, password: string | undefined): Promise<Json | Locked | null> {
  let zip = bytes;
  if (ascii(bytes, 0, Math.min(MARK.length, bytes.length)) === MARK) {
    if (!mayUnseal()) return "unable"; // before the viewer types a password in vain
    if (!password) return "password";
    const at = MARK.length, size = new DataView(bytes.buffer, bytes.byteOffset).getUint32(at), end = at + 4 + size;
    if (size < 1 || size > 8192 || end + 12 > bytes.length) return null;
    const key = await keyFrom(password, obj(JSON.parse(utf8(bytes.subarray(at + 4, end)))));
    if (!key) return null;
    const open = await unseal(key, bytes.slice(end, end + 12), bytes.slice(end + 12));
    if (!open) return "wrong";
    zip = open;
  }
  const inside = zip[0] === 0x50 && zip[1] === 0x4b ? fileInZip(zip, "backup.json") : zip; // before 4.2 the JSON alone
  return inside ? obj(JSON.parse(utf8(inside).replace(/^\ufeff/, ""))) : null;
}

/** Whether [o] is what the Android app writes. */
const isAndroid = (o: Json): boolean => typeof o.version === "number" && o.app === undefined && (Array.isArray(o.profiles) || Array.isArray(o.sources) || typeof o.settings === "object");

/** Whether [text] looks like a copy of either app: a copy of the Android app is read whole later ([readCopy]). */
export function copyLike(text: string): boolean {
  if (parseBackup(text)) return true;
  if (DATA.test(text)) return true;
  try { return isAndroid(obj(JSON.parse(text))); } catch { return false; }
}

/**
 * The copy in [text]: this app's own JSON, the Android app's JSON, or its .own file as a data address. Null when it is
 * neither. [store] is what is here now: a copy of the Android app is put to it.
 */
export async function readCopy(text: string, store: Pick<Storage, "length" | "key" | "getItem">, password?: string): Promise<{ copy: Backup; android: boolean; left: Left } | Locked | null> {
  const own = parseBackup(text);
  if (own) return { copy: own, android: false, left: nothingLeft() };
  try {
    const o = DATA.test(text) ? await jsonOf(bytesOf(text.slice(text.indexOf(",") + 1)), password) : obj(JSON.parse(text));
    if (o === null || typeof o === "string") return o;
    const again = parseBackup(JSON.stringify(o)); // this app's own copy under the other name
    if (again) return { copy: again, android: false, left: nothingLeft() };
    if (!isAndroid(o)) return null;
    const secrets = password && o.crypto ? await keyFrom(password, obj(o.crypto)) : null;
    const open = async (v: unknown): Promise<string | null> => {
      if (typeof v === "string") return v || null; // the oldest copies kept them plain
      const s = obj(v);
      if (!secrets || typeof s.iv !== "string" || typeof s.ct !== "string") return null;
      const plain = await unseal(secrets, bytesOf(s.iv), bytesOf(s.ct));
      return plain ? utf8(plain) : null;
    };
    return { ...(await fromAndroid(o, buildBackup(store).items, open)), android: true };
  } catch (e) { return (e as Error | null)?.message === UNABLE ? "unable" : null; }
}

/** Reads the copy in [text] and puts it in place: how many keys it held; "broken": not a copy, or no room for it, and all is as it was. */
export async function restoreCopy(text: string, store: Storage, password?: string): Promise<number | Locked | "broken"> {
  const got = await readCopy(text, store, password);
  if (got === null) return "broken";
  if (typeof got === "string") return got;
  const n = restoreBackup(got.copy, store);
  if (n === 0) return "broken";
  keepLeft(got.left, store);
  return n;
}

const same = (a: string, b: string): boolean => a.trim().toLowerCase() === b.trim().toLowerCase();

function read<T>(items: Record<string, string>, key: string, none: T): T {
  try { return (JSON.parse(items[key] ?? "null") as T | null) ?? none; } catch { return none; }
}

/** The server and login of an Xtream guide (xmltv.php) or playlist (get.php), to tell whose guide it is; null for any other address. */
function loginAt(url: string, page: RegExp): string | null {
  try { const u = new URL(url.trim()), user = u.searchParams.get("username"); return page.test(u.pathname) && user ? `${u.host.toLowerCase()} ${user.trim()}` : null; } catch { return null; }
}

/** [o] put to [now], what this app keeps; [left]: the playlists that cannot be used here. */
async function fromAndroid(o: Json, now: Record<string, string>, open: (v: unknown) => Promise<string | null>): Promise<{ copy: Backup; left: Left }> {
  const items = { ...now };

  // Profiles: the one of the same name here, the only one of each app is the same person, else a new one.
  const people = list(o.profiles).filter((p) => typeof p.id === "number" && str(p.name).trim() !== "");
  if (people.length === 0) people.push({ id: Number(obj(list(o.links)[0]).profileId ?? 1), name: "" });
  const had = read<Partial<ProfileBook>>(items, "skmate.profiles.v1", {});
  const book: Profile[] = Array.isArray(had.profiles) ? had.profiles.filter((p) => !!p && typeof p.id === "string" && typeof p.name === "string") : [];
  if (book.length === 0) book.push({ id: "main", name: str((people[0] as Json).name) || "SkMate", ...((people[0] as Json).isKids === true ? { kids: true } : {}) });
  const left = nothingLeft(), taken: string[] = [], who: Record<string, string> = {};
  for (const p of people) {
    const name = str(p.name).trim();
    let to = book.filter((x) => taken.indexOf(x.id) < 0 && same(x.name, name))[0];
    if (!to && people.length === 1 && book.length === 1) to = book[0];
    if (!to) {
      let n = book.length;
      while (book.some((x) => x.id === `p${n}`)) n++;
      to = { id: `p${n}`, name };
      book.push(to);
      if (p.isKids === true) to.kids = true;
    }
    // Locked there: locked here too. A copy without a password only says that there was a PIN.
    if (!to.pinHash) {
      const pin = await open(p.pinHash);
      if (pin && /^[^:]+:[0-9a-f]{64}$/i.test(pin)) { to.pinHash = pin; delete to.pinLost; }
      else if (p.pinLocked === true || pin || (p.pinHash !== null && p.pinHash !== undefined && p.pinHash !== "")) { to.pinLost = true; left.pin.push(to.id); }
    }
    taken.push(to.id);
    who[String(p.id)] = to.id;
  }
  const activeWas = who[String(o.activeProfileId)] ?? (typeof had.activeId === "string" ? had.activeId : taken[0]) as string;
  items["skmate.profiles.v1"] = JSON.stringify({ profiles: book, activeId: activeWas });
  const of = (base: string, id: string) => (id === "main" ? base : `${base}@${id}`);

  // Playlists: those of each profile. The same address is the same playlist.
  const urls: Record<string, { name: string; url: string }> = {}, sources = list(o.sources);
  const linked = Array.isArray(o.links) ? list(o.links).map((l) => String(l.sourceId)) : null;
  const owned: string[] = [];
  for (const p of book) for (const x of read<{ list?: PlaylistEntry[] }>(items, of("skmate.playlists.v1", p.id), {}).list ?? []) if (x && typeof x.url === "string") owned.push(x.url);
  for (const s of sources) {
    const url = str(s.url), user = str(s.username);
    let to: string | null = null;
    if (s.type === "M3U") to = /^https?:/i.test(url.trim()) ? normalizeUrl(url) : null;
    else if (s.type === "XTREAM") {
      const password = (await open(s.password)) ?? "";
      // No password in the copy: the same login added here already has it.
      const mine = password ? null : xtreamUrl(url, user, "-")?.split("&password=")[0];
      to = mine ? owned.filter((x) => x.indexOf(`${mine}&password=`) === 0)[0] ?? null : xtreamUrl(url, user, password);
      if (!to && mine) { if (!linked || linked.indexOf(String(s.id)) >= 0) left.xtream.push(str(s.name).trim() || nameFromUrl(url)); continue; }
    }
    else if (s.type === "STALKER") to = stalkerSource(url, (await open(s.mac)) ?? "");
    if (to) urls[String(s.id)] = { name: str(s.name).trim() || nameFromUrl(to), url: to };
    else if (!linked || linked.indexOf(String(s.id)) >= 0) left.other.push(str(s.name).trim() || "?");
  }
  const links = Array.isArray(o.links) ? list(o.links) : sources.map((s) => ({ profileId: (people[0] as Json).id, sourceId: s.id }));
  /** The playlist here, by profile and number there. */
  const here: Record<string, string> = {};
  for (const pid of Object.keys(who)) {
    const id = who[pid] as string, key = of("skmate.playlists.v1", id), store = read<{ list?: PlaylistEntry[]; activeId?: string | null }>(items, key, {});
    const have = Array.isArray(store.list) ? store.list.slice() : [];
    let last = Math.max(Number(items[of("skmate.playlistSeq.v1", id)]) || 0, ...have.map((p) => Number(p.id) || 0)), first: string | null = null, added = false;
    for (const l of links) {
      const src = String(l.sourceId), from = urls[src];
      if (String(l.profileId) !== pid || !from) continue;
      let entry = have.filter((p) => p.url === from.url)[0];
      if (!entry) { entry = { id: String(++last), name: from.name, url: from.url }; have.push(entry); added = true; }
      here[`${pid}|${src}`] = entry.id;
      if (first === null || src === String(o.defaultSourceId)) first = entry.id;
    }
    if (added) items[key] = JSON.stringify({ list: have, activeId: store.activeId ?? first });
  }

  // Favourite channels: by the channel's name in that playlist, set to the channel once the playlist is in (migrateFavorites).
  const favs = list(o.userData).filter((e) => e.kind === "fav" && e.t === "LIVE" && str(e.name) !== "").sort((a, b) => (Number(a.at) || 0) - (Number(b.at) || 0));
  const more: Record<string, string[]> = {};
  for (const e of favs) {
    const playlist = here[`${String(e.p)}|${String(e.src)}`];
    if (playlist) (more[String(e.p)] ??= []).push(androidFavorite(playlist, str(e.rid), str(e.name)));
  }
  for (const pid of Object.keys(more)) {
    const key = of("skmate.favorites.v1", who[pid] as string), old = read<string[]>(items, key, []), next = Array.isArray(old) ? old.slice() : [];
    for (const k of more[pid] as string[]) if (next.indexOf(k) < 0) next.push(k);
    items[key] = JSON.stringify(next);
  }

  // Favourite films and shows of an Xtream login: the provider's own numbers, the same in both apps (parseXtreamMovies).
  // Those of a playlist by link go by a number made here from the whole list, which is not read yet: passed over.
  const xtream = sources.filter((s) => s.type === "XTREAM").map((s) => String(s.id)), films: Record<string, string[]> = {};
  for (const e of list(o.userData).filter((x) => x.kind === "fav" && (x.t === "MOVIE" || x.t === "SERIES")).sort((a, b) => (Number(b.at) || 0) - (Number(a.at) || 0))) {
    const playlist = here[`${String(e.p)}|${String(e.src)}`], rid = str(e.rid);
    if (playlist && xtream.indexOf(String(e.src)) >= 0 && /^\d+$/.test(rid)) (films[String(e.p)] ??= []).push(filmMarkOf(playlist, e.t === "MOVIE" ? "movie" : "series", rid));
  }
  for (const pid of Object.keys(films)) {
    const key = of("skmate.vodFavorites.v1", who[pid] as string), old = read<string[]>(items, key, []), next = Array.isArray(old) ? old.slice() : [];
    for (const k of films[pid] as string[]) if (next.indexOf(k) < 0) next.push(k);
    items[key] = JSON.stringify(next);
  }

  // Guides: the viewer's own and those set to a playlist.
  let guides: Json[] = [];
  try { guides = list(JSON.parse(str(o.epgSources) || "[]")); } catch { /* none */ }
  for (const s of sources) if (urls[String(s.id)] && str(s.epgUrl)) guides.push({ url: s.epgUrl, name: "" });
  // The guide of an Xtream login is made from the login itself (xtreamGuide). Up to 2.9.33 the Android app put it here with
  // the password in it, also in a copy that says it holds none: it is not kept a second time.
  const logins = sources.map((s) => loginAt((s.type === "XTREAM" ? xtreamUrl(str(s.url), str(s.username), "-") : str(s.url)) ?? "", /\/get\.php$/i));
  guides = guides.filter((g) => { const of = loginAt(str(g.url), /\/xmltv\.php$/i); return of === null || logins.indexOf(of) < 0; });
  const feeds = guides.map((g) => ({ url: /^https?:/i.test(str(g.url).trim()) ? normalizeUrl(str(g.url)) : null, name: str(g.name).trim() }))
    .filter((g): g is { url: string; name: string } => g.url !== null);
  fromAndroidSettings(items, obj(o.settings), feeds.map((g) => ({ id: `own:${g.url}`, name: g.name || nameFromUrl(g.url), url: g.url })));
  return { copy: { app: "skmate-web", version: 1, at: Date.now(), items }, left };
}
