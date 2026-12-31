import { looksEdem, looksFlussonic } from "../catchup";

/** Days of archive assumed when a playlist names the catchup type and not its depth (Android LiveEpgReader). */
export const DEFAULT_CATCHUP_DAYS = 7;

export interface Channel {
  /** Stable within one playlist: the position of the entry, so reloads keep favourites in place. */
  id: string;
  name: string;
  /** The playlist's own name while the viewer gave the channel another one: what is kept by name goes by this. */
  ownName?: string;
  url: string;
  group: string;
  logo?: string;
  /** [logo] is the one the viewer gave the channel, not the playlist's. */
  ownLogo?: boolean;
  /** The logo the viewer chose is not an address: "guide", or a kept picture "pic:<id>" (the app's state/logoPictures.ts). */
  logoPick?: string;
  tvgId?: string;
  tvgName?: string;
  /** Days of archive the provider keeps for this channel (`tvg-rec`, `catchup-days`); absent when none. */
  catchupDays?: number;
  /** `catchup` / `catchup-type`: append, shift, default, flussonic, xc… (legacy `timeshift="N"` is shift). */
  catchupType?: string;
  /** `catchup-source`: the archive URL template (see catchup.ts). */
  catchupSource?: string;
  /** `catchup-correction` in minutes: the entry's own, else the `#EXTM3U` line's. */
  catchupCorrectionMin?: number;
  /** `tvg-shift` in minutes, the entry's own, else the `#EXTM3U` line's: a "+2" copy shows its network's guide so much later. */
  guideShiftMin?: number;
  /** Lines like `#EXTVLCOPT:http-user-agent=…` that precede the URL. */
  headers?: Record<string, string>;
  /** A film or an episode of a series rather than a channel (see [mediaOf]); absent for live TV. */
  media?: "movie" | "series";
}

/** Containers of a film file. `.ts`, `.m3u8`, `.mpd`, `.flv` are never here: those are how live TV comes. */
const PROGRESSIVE = new Set(["mp4", "m4v", "mkv", "avi", "mov", "wmv", "webm", "mpg", "mpeg"]);

/** An http(s), file or bare-path address of a film file, by the extension of its last path segment (Android's ProgressiveVideoUrl). */
export function isProgressiveVideoUrl(url: string): boolean {
  const u = url.split("|")[0]?.trim() ?? ""; // `7.mp4|User-Agent=Foo`: the headers suffix is not the file
  const scheme = /^([a-z][a-z0-9+.-]*):/i.exec(u)?.[1]?.toLowerCase();
  if (scheme && scheme !== "http" && scheme !== "https" && scheme !== "file") return false;
  const path = u.replace(/[?#].*$/, "");
  const last = path.split("/").pop() ?? "";
  const dot = last.lastIndexOf(".");
  return dot > 0 && PROGRESSIVE.has(last.slice(dot + 1).toLowerCase());
}

/**
 * Film, series or live, as the Android app's M3uParser decides: only `type` / `tvg-type` count, and any of them wins
 * over the address (`tvg-type="live"` on an `.mp4` stays live); an entry with neither is a film when its address is
 * a film file. A name like "Show S01E05" alone does not make a series: that takes the tag.
 */
export function mediaOf(type: string | undefined, tvgType: string | undefined, url: string): "movie" | "series" | undefined {
  const t = type?.trim().toLowerCase() || undefined;
  const tt = tvgType?.trim().toLowerCase() || undefined;
  if (t === "series" || tt === "series") return "series";
  if (t === "vod" || t === "movie" || tt === "vod" || tt === "movie") return "movie";
  if (t === undefined && tt === undefined && isProgressiveVideoUrl(url)) return "movie";
  return undefined;
}

/**
 * One guide however it is written: http or https, packed (.gz) or not, a trailing slash or not (Android's GuideKey).
 * The first spelling is the one kept.
 */
export function guideKey(url: string): string {
  return url.trim().replace(/^[a-z][a-z0-9+.-]*:\/\//i, "").replace(/\/$/, "").toLowerCase().replace(/\.gz$/, "");
}

/** [items] without the repeats of one guide (see [guideKey]); the first spelling stays. */
export function distinctGuides<T>(items: readonly T[], urlOf: (item: T) => string): T[] {
  const seen = new Set<string>();
  return items.filter((i) => { const k = guideKey(urlOf(i)); if (seen.has(k)) return false; seen.add(k); return true; });
}

/**
 * A copy of [s] that stands on its own. A piece cut out of a string is, in the engines of TVs, a view into the whole
 * string it came from: one channel's name kept the whole text of the playlist in memory (epg/xmltv.ts does the same).
 */
const own = (s: string): string => (" " + s).slice(1);

const ATTR = /([\w-]+)="([^"]*)"/g;

function attrs(line: string): Record<string, string> {
  const out: Record<string, string> = {};
  let m: RegExpExecArray | null;
  ATTR.lastIndex = 0;
  while ((m = ATTR.exec(line)) !== null) out[(m[1] as string).toLowerCase()] = m[2] as string;
  return out;
}

/** The title after the first comma outside quotes (names may contain commas themselves). */
function titleOf(info: string): string {
  let inQuotes = false;
  let at = -1;
  for (let i = 0; i < info.length; i++) {
    const c = info[i];
    if (c === '"') inQuotes = !inQuotes;
    else if (c === "," && !inQuotes) { at = i; break; }
  }
  return at < 0 ? "" : info.slice(at + 1).trim();
}

const HEADER_OPTS: Record<string, string> = {
  "http-user-agent": "User-Agent",
  "http-referrer": "Referer",
  "http-referer": "Referer",
};

/** Where the `|Key=Value` part of an address begins, -1 without one (Android M3uParser.pipeSuffixAt). */
function pipeAt(line: string): number {
  const pipe = line.indexOf("|");
  if (pipe <= 0) return -1;
  const scheme = line.indexOf("://");
  return scheme >= 0 && scheme < pipe && line.indexOf("=", pipe) > pipe ? pipe : -1;
}

const PIPE_HEADERS: Record<string, string> = {
  "user-agent": "User-Agent", "http-user-agent": "User-Agent", referer: "Referer", referrer: "Referer", "http-referrer": "Referer", "http-referer": "Referer",
  origin: "Origin", cookie: "Cookie", authorization: "Authorization",
};

function pipeHeaders(text: string): Record<string, string> {
  const out: Record<string, string> = {};
  for (const pair of text.split("&")) {
    const eq = pair.indexOf("=");
    const key = eq > 0 ? PIPE_HEADERS[pair.slice(0, eq).trim().toLowerCase()] : undefined;
    if (!key) continue;
    let v = pair.slice(eq + 1);
    try { v = decodeURIComponent(v); } catch { /* as it is written */ }
    if (v.trim() !== "") out[key] = v.trim();
  }
  return out;
}

/** `catchup-correction` is in hours, maybe fractional or negative ("-1.5"); whole minutes, or undefined. */
function correctionMinutes(hours: string | undefined): number | undefined {
  if (hours === undefined || hours.trim() === "") return undefined;
  const h = Number(hours.trim());
  return Number.isFinite(h) ? Math.round(h * 60) : undefined;
}

/** `tvg-shift`, written as the correction is; more than a day either way is a mistake in the list. */
function shiftMinutes(hours: string | undefined): number | undefined {
  const m = correctionMinutes(hours);
  return m !== undefined && Math.abs(m) <= 24 * 60 ? m : undefined;
}

/** The parser's running state: lets one playlist be read in time slices (see parseM3UChunked) or in one go. */
export interface M3UState {
  text: string;
  /** Where the next line starts. */
  pos: number;
  channels: Channel[];
  info: string | null;
  group: string;
  /** `#EXTGRP:` written above its `#EXTINF`: for the entry that follows. */
  nextGroup: string;
  /** The attributes of [info], read once (each entry's line was read twice). */
  infoAttrs: Record<string, string>;
  headers: Record<string, string>;
  headerCorrection: number | undefined;
  headerShift: number | undefined;
  /**
   * The archive the `#EXTM3U` line gives every entry (`catchup`, `catchup-days`, `catchup-source`, `tvg-rec`,
   * `timeshift`): Televizo-style playlists say it once there, and the archive was then missing on every channel.
   */
  headerCatchup: Record<string, string>;
  /** The names of the groups met so far, each kept once and not with every channel. */
  groups: Map<string, string>;
  /** Ids handed out so far, for telling copies of the same channel apart (stableId). */
  seen: Map<string, number>;
}

/** The attributes that describe a channel's archive. */
const CATCHUP_KEYS = ["catchup", "catchup-type", "catchup-days", "catchup-source", "tvg-rec", "timeshift"] as const;

/**
 * What a file read as UTF-8 can still be: a playlist saved as "Unicode" by Windows Notepad is UTF-16 (every other byte a
 * NUL, a mark of two replacement characters in front), and one from an old Mac ends its lines with CR alone. Both read as
 * one unreadable line, so they are put right here.
 */
export function plainPlaylist(text: string): string {
  let t = text.charCodeAt(0) === 0xfeff ? text.slice(1) : text;
  if (t.charCodeAt(0) === 0xfffd && t.charCodeAt(1) === 0xfffd) t = t.slice(2);
  if (t.length > 2 && t.charCodeAt(1) === 0 && t.charCodeAt(0) !== 0) t = t.replace(/\u0000/g, "");
  else if (t.length > 2 && t.charCodeAt(0) === 0 && t.charCodeAt(1) !== 0) t = t.replace(/\u0000/g, "");
  if (t.indexOf("\r") >= 0) t = t.indexOf("\n") < 0 ? t.replace(/\r/g, "\n") : t.replace(/\r(?=#|https?:)/gi, "\n"); // glued of two files, only a part has them
  return t;
}

export function m3uStart(text: string): M3UState {
  const t = plainPlaylist(text);
  return { text: t, pos: 0, channels: [], info: null, group: "", nextGroup: "", infoAttrs: {}, headers: {}, headerCorrection: undefined, headerShift: undefined, headerCatchup: {}, groups: new Map(), seen: new Map() };
}

function m3uLine(st: M3UState, raw: string): void {
  let line = raw.trim();
  if (line === "") return;
  // Written by hand: "#extinf:", "#EXTINF :" (#6293).
  if (line.charCodeAt(0) === 35 && !line.startsWith("#EXTINF:")) line = line.replace(/^#ext(m3u|inf|grp|vlcopt)\b(?:\s*:)?/i, (_, w: string) => `#EXT${w.toUpperCase()}${/m3u/i.test(w) ? "" : ":"}`);
  if (line.startsWith("#EXTM3U")) {
    const h = attrs(line);
    st.headerCorrection = correctionMinutes(h["catchup-correction"]);
    st.headerShift = shiftMinutes(h["tvg-shift"]);
    st.headerCatchup = {};
    for (const k of CATCHUP_KEYS) if (h[k] !== undefined) st.headerCatchup[k] = own(h[k] as string);
  } else if (line.startsWith("#EXTINF:")) {
    // Option lines may stand above their #EXTINF: only those of an entry that never got an address are dropped.
    if (st.info !== null) st.headers = {};
    st.info = line.slice(8);
    st.infoAttrs = attrs(st.info);
    st.group = st.infoAttrs["group-title"] || st.nextGroup;
    st.nextGroup = "";
  } else if (line.startsWith("#EXTGRP:")) {
    const group = line.slice(8).trim();
    if (st.info === null) st.nextGroup = group; else if (st.group === "") st.group = group;
  } else if (line.startsWith("#EXTVLCOPT:")) {
    const eq = line.indexOf("=");
    const key = HEADER_OPTS[line.slice(11, eq).toLowerCase()];
    if (key && eq > 0) st.headers[key] = own(line.slice(eq + 1).trim());
  } else if (line.startsWith("#")) {
    return;
  } else if (st.info !== null) {
    // `http://…|User-Agent=…&Referer=…`: what follows the bar goes with the request, it is not the address.
    const pipe = pipeAt(line);
    if (pipe > 0) { const more = pipeHeaders(line.slice(pipe + 1)); for (const k in more) st.headers[k] = own(more[k] as string); line = line.slice(0, pipe).trim(); }
    // An entry's own archive attributes win; the ones it lacks come from the #EXTM3U line (all or nothing, so an
    // entry with its own type does not take the header's days of another type).
    const named = CATCHUP_KEYS.some((k) => st.infoAttrs[k] !== undefined);
    const a = named ? st.infoAttrs : { ...st.headerCatchup, ...st.infoAttrs };
    const name = own(titleOf(st.info) || a["tvg-name"] || line);
    let group = st.groups.get(st.group);
    if (group === undefined) { group = own(st.group); st.groups.set(group, group); }
    const channel: Channel = { id: stableId(a["tvg-id"] ?? "", name, st.seen), name, url: own(line), group };
    if (a["tvg-logo"]) channel.logo = own(a["tvg-logo"]);
    if (a["tvg-id"]) channel.tvgId = own(a["tvg-id"]);
    if (a["tvg-name"]) channel.tvgName = own(a["tvg-name"]);
    // The Android app's rules (M3uParser): the newer attributes win over the legacy SIPTV `timeshift="N"`.
    const type = a["catchup"] ?? a["catchup-type"];
    const shiftDays = type === undefined ? Number(a["timeshift"] ?? 0) : 0;
    const days = Number(a["catchup-days"] ?? (shiftDays > 0 ? shiftDays : a["tvg-rec"] ?? 0));
    if (Number.isFinite(days) && days > 0) channel.catchupDays = days;
    // A catchup type without its days is an archive of the usual week (Android DEFAULT_CATCHUP_DAYS): Flussonic and
    // shift panels often say only the type, and the archive was then thought missing (#1751).
    else if (type !== undefined && !/^(|0|none|false|no)$/i.test(type.trim())) channel.catchupDays = DEFAULT_CATCHUP_DAYS;
    // Only the days: an edem / ilook panel address takes ?utc=&lutc= (looksEdem), a Flussonic one is found by the address alone.
    const kind = type ?? (shiftDays > 0 ? "shift" : channel.catchupDays && looksEdem(line) ? "shift" : channel.catchupDays && looksFlussonic(line) ? "days" : undefined);
    if (kind) channel.catchupType = own(kind);
    if (a["catchup-source"]) channel.catchupSource = own(a["catchup-source"]);
    const correction = correctionMinutes(a["catchup-correction"]) ?? st.headerCorrection;
    if (correction) channel.catchupCorrectionMin = correction;
    const shift = shiftMinutes(a["tvg-shift"]) ?? st.headerShift;
    if (shift) channel.guideShiftMin = shift;
    if (Object.keys(st.headers).length > 0) channel.headers = st.headers;
    const media = mediaOf(a["type"], a["tvg-type"], line);
    if (media) channel.media = media;
    st.channels.push(channel);
    st.info = null;
    st.headers = {};
  }
}

/**
 * Reads lines until [stop] says enough (checked every few lines) or the text ends; true when it ended.
 * The text is walked by position, never split into an array of lines, so a big playlist costs no second copy in memory.
 */
export function m3uStep(st: M3UState, stop?: () => boolean): boolean {
  const text = st.text;
  const n = text.length;
  let sinceCheck = 0;
  while (st.pos < n) {
    let nl = text.indexOf("\n", st.pos);
    if (nl < 0) nl = n;
    m3uLine(st, text.slice(st.pos, nl));
    st.pos = nl + 1;
    if (stop && ++sinceCheck >= 64) {
      sinceCheck = 0;
      if (stop()) return st.pos >= n;
    }
  }
  return true;
}

/** Parses an M3U / M3U8 playlist; lines it does not understand are skipped, never fatal. */
export function parseM3U(text: string): Channel[] {
  const st = m3uStart(text);
  m3uStep(st);
  return st.channels;
}

type Groups = ReadonlyArray<{ readonly name: string; readonly channels: readonly Channel[] }>;
/** Lists laid out already. The player's panel, a channel opened and the search each went through every channel again. */
const laidOut = new WeakMap<readonly Channel[], { size: number; groups: Groups }>();

/** Channels grouped by `group-title`, groups in playlist order. The answer is shared: not to be changed. */
export function groupsOf(channels: readonly Channel[]): Groups {
  const had = laidOut.get(channels);
  if (had && had.size === channels.length) return had.groups;
  const map = new Map<string, Channel[]>();
  for (const c of channels) {
    const list = map.get(c.group) ?? [];
    list.push(c);
    map.set(c.group, list);
  }
  const groups = Array.from(map, ([name, list]) => ({ name, channels: list }));
  laidOut.set(channels, { size: channels.length, groups });
  return groups;
}

/** Guide addresses named in the playlist's first line: `#EXTM3U url-tvg="a,b" x-tvg-url="c"`. */
export function guidesInHeader(text: string): string[] {
  const first = plainPlaylist(text.slice(0, 4000)).split(/\r?\n/, 1)[0] ?? "";
  if (!first.startsWith("#EXTM3U")) return [];
  const a = attrs(first);
  return [a["url-tvg"], a["x-tvg-url"], a["tvg-url"]]
    .filter((v): v is string => !!v)
    .reduce<string[]>((all, v) => all.concat(v.split(",")), [])
    .map((u) => own(u.trim()))
    .filter((u) => /^https?:\/\//i.test(u))
    .filter((u, i, all) => all.findIndex((v) => guideKey(v) === guideKey(u)) === i);
}

/**
 * A channel's id that stays when the playlist is read again with channels added, removed or moved (2.6.9): its
 * tvg-id and name, not its place in the list, so what is kept by id (the guide's links, the last place) still
 * points at the same channel. Not the address: an Xtream address renews its token. Copies with the same tvg-id and
 * name are told apart by their order among themselves.
 */
function stableId(tvgId: string, name: string, seen: Map<string, number>): string {
  const key = `${tvgId}|${name}`;
  let h = 0x811c9dc5;
  for (let i = 0; i < key.length; i++) { h ^= key.charCodeAt(i); h = Math.imul(h, 0x01000193) >>> 0; }
  const base = `c${h.toString(36)}`;
  const n = seen.get(base) ?? 0;
  seen.set(base, n + 1);
  return n === 0 ? base : `${base}-${n}`;
}
