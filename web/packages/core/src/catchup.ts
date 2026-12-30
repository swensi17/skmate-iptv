// Catch-up (archive) addresses for a past programme: the same rules as the Android app's CatchupUrl
// (engine/core/.../epg/CatchupUrl.kt), so one playlist opens the same archive on every screen.
//
// Two provider conventions:
//  - M3U carries a `catchup-source` template with placeholders (`${start}`, `{utc}`, `{Y}-{m}-{d}`, …)
//    filled from the programme's start and end; `catchup="append"` joins it onto the live URL.
//  - An Xtream panel (also behind a plain M3U, `catchup="xc"`) has a timeshift endpoint rebuilt from
//    the credentials in the live URL.
// Pure string work: no I/O, easy to test.

/** Unix-second tokens (both `${name}` and `{name}`, case-insensitive). */
const START_TOKENS = new Set(["start", "utc", "start-timestamp", "utcstart"]);
const END_TOKENS = new Set(["end", "utcend", "end-timestamp", "stop"]);
/** "Now". Kodi documents `${timestamp}` as the same as `{lutc}`. */
const NOW_TOKENS = new Set(["lutc", "now", "timenow", "currenttime", "timestamp"]);

/** `{name}` / `${name}`, optionally with an argument after a colon: `{duration:60}`, `{utc:YmdHMS}`. */
const TOKEN = /\$?\{([A-Za-z_][A-Za-z0-9_-]*)(?::([^}]*))?\}/g;
/** Legacy archive tokens: `${(b)FMT}`, `${(e)FMT}`, optional `:utc`. Run before [TOKEN]. */
const LEGACY = /\$\{\((b|e)\)([^}]+?)(?::(utc))?\}/g;
/** A run of 2+ Java SimpleDateFormat letters (`yyyy`, `MM`, `HH`, …). Single Kodi letters do not match. */
const JAVA_PATTERN_RUN = /([yMLwdDFuHkKhmsS])\1+/;
const DATE_LETTERS = "YmdHMS";
/** The `shift` convention's fixed query. */
const SHIFT_TEMPLATE = "?utc={utc}&lutc={lutc}";

interface Fields { Y: number; m: number; d: number; H: number; M: number; S: number; ms: number }

/**
 * The time zone an archive address is written in (Android `resolveCatchupTimeZone`): an IANA name, "local" for the
 * TV's own zone, a fixed offset from UTC in minutes, or absent/"UTC" for UTC.
 */
export type ArchiveZone = string | number;

/** The zone used when a caller passes none: set from Settings › archive time zone (see [setArchiveZone]). */
let defaultZone: ArchiveZone | undefined;

/** Sets the zone every archive address is written in unless the caller names one; undefined goes back to UTC. */
export function setArchiveZone(zone: ArchiveZone | undefined): void { defaultZone = zone; }

/** Settings › archive time zone (Android `CatchupTimezone`): automatic, the device's, or a fixed UTC offset. */
export type ArchiveZoneMode = "auto" | "device" | "manual";

/**
 * The zone of a playlist's archive, as Android resolves it: the playlist's own choice when it has one ("device" or
 * an offset in minutes), else the global one. Automatic is the panel's reported zone when known, else the device's
 * (an M3U playlist reports none, so here it is the device's).
 */
export function resolveArchiveZone(mode: ArchiveZoneMode, offsetMin: number, own?: "device" | number, panelZone?: string): ArchiveZone {
  if (own === "device") return "local";
  if (typeof own === "number") return own;
  if (mode === "manual") return offsetMin;
  if (mode === "auto" && panelZone) return panelZone;
  return "local";
}

const two = (n: number): string => (n < 10 ? `0${n}` : String(n));

function localFields(date: Date): Fields {
  return {
    Y: date.getFullYear(), m: date.getMonth() + 1, d: date.getDate(),
    H: date.getHours(), M: date.getMinutes(), S: date.getSeconds(), ms: date.getMilliseconds(),
  };
}

/** The date fields of [ms] in [tz] (see [ArchiveZone]; UTC when absent). */
function fieldsOf(ms: number, tz?: ArchiveZone): Fields {
  if (typeof tz === "number") return fieldsOf(ms + tz * 60_000, "UTC");
  const date = new Date(ms);
  if (tz === "local") return localFields(date);
  if (!tz || tz === "UTC") {
    return {
      Y: date.getUTCFullYear(), m: date.getUTCMonth() + 1, d: date.getUTCDate(),
      H: date.getUTCHours(), M: date.getUTCMinutes(), S: date.getUTCSeconds(), ms: date.getUTCMilliseconds(),
    };
  }
  // toLocaleString with a zone works on the old TV browsers too (formatToParts does not); one that does not know
  // the zone throws, and the TV's own time is the best guess then.
  let s: string;
  try {
    s = date.toLocaleString("en-US", {
      timeZone: tz, hour12: false, year: "numeric", month: "2-digit", day: "2-digit",
      hour: "2-digit", minute: "2-digit", second: "2-digit",
    });
  } catch {
    return localFields(date);
  }
  const n = s.match(/\d+/g)?.map(Number) ?? [];
  const [mo = 1, d = 1, Y = 1970, H = 0, M = 0, S = 0] = n;
  return { Y, m: mo, d, H: H % 24, M, S, ms: date.getUTCMilliseconds() };
}

/** [ms] in [tz], with each of Y m d H M S in [format] replaced by that field; other characters kept. */
function formatDateLetters(ms: number, format: string, tz?: ArchiveZone): string {
  const f = fieldsOf(ms, tz);
  let out = "";
  for (const c of format) {
    switch (c) {
      case "Y": out += String(f.Y); break;
      case "m": out += two(f.m); break;
      case "d": out += two(f.d); break;
      case "H": out += two(f.H); break;
      case "M": out += two(f.M); break;
      case "S": out += two(f.S); break;
      default: out += c;
    }
  }
  return out;
}

/** True when every letter is a Kodi date letter and at least one is present. */
function isKodiFormat(fmt: string): boolean {
  let any = false;
  for (const c of fmt) {
    if (!/[A-Za-z]/.test(c)) continue;
    if (!DATE_LETTERS.includes(c)) return false;
    any = true;
  }
  return any;
}

/** The subset of Java's SimpleDateFormat the archive templates use; null for a pattern it cannot do. */
function formatJava(ms: number, fmt: string, tz?: ArchiveZone): string | null {
  if (fmt.includes("'")) return null; // quoting: not used by any provider seen, and an unclosed quote is an error in Java
  const f = fieldsOf(ms, tz);
  let out = "";
  for (let i = 0; i < fmt.length;) {
    const c = fmt[i] as string;
    let n = 1;
    while (fmt[i + n] === c) n++;
    i += n;
    if (!/[A-Za-z]/.test(c)) { out += c.repeat(n); continue; }
    const pad = (v: number) => String(v).padStart(n, "0");
    switch (c) {
      case "y": out += n === 2 ? two(f.Y % 100) : pad(f.Y); break;
      case "M": out += pad(f.m); break;
      case "d": out += pad(f.d); break;
      case "H": out += pad(f.H); break;
      case "m": out += pad(f.M); break;
      case "s": out += pad(f.S); break;
      case "S": out += String(f.ms).padStart(Math.max(n, 3), "0"); break;
      default: return null;
    }
  }
  return out;
}

/** `${(b)FMT}` / `${(e)FMT}`; the original token when FMT is unknown or not a valid pattern. */
function legacyToken(whole: string, which: string, fmt: string, utc: string | undefined, startMs: number, endMs: number, tz?: ArchiveZone): string {
  const ms = which === "b" ? startMs : endMs;
  const zone = utc ? "UTC" : tz;
  if (fmt.toLowerCase() === "timestamp") return String(Math.floor(ms / 1000));
  if (fmt.includes("y") || JAVA_PATTERN_RUN.test(fmt)) return formatJava(ms, fmt, zone) ?? whole;
  if (isKodiFormat(fmt)) return formatDateLetters(ms, fmt, zone);
  return whole;
}

/** [seconds] divided by the whole number [arg]; null when [arg] is not a positive number. */
function divided(seconds: number, arg: string): string | null {
  if (!/^\d+$/.test(arg)) return null;
  const by = Number(arg);
  return by > 0 ? String(Math.floor(seconds / by)) : null;
}

/**
 * Fill an M3U `catchup-source` [template] for the programme spanning [startMs]..[endMs]. Placeholders
 * as in Kodi IPTV Simple: unix start/end/now, duration/offset (optionally divided: `{duration:60}`),
 * formatted instants (`{utc:YmdHMS}`), the bare date parts of the start, and the legacy `${(b)FMT}` /
 * `${(e)FMT}` (these follow [tz]; a `:utc` suffix forces UTC). Unknown placeholders are left as they are.
 */
export function fromTemplate(template: string, startMs: number, endMs: number, nowMs: number = Date.now(), tz?: ArchiveZone): string {
  const filled = template.replace(LEGACY, (whole, which: string, fmt: string, utc?: string) =>
    legacyToken(whole, which, fmt, utc, startMs, endMs, tz));
  const durationS = Math.max(0, Math.floor((endMs - startMs) / 1000));
  const offsetS = Math.max(0, Math.floor((nowMs - startMs) / 1000));
  return filled.replace(TOKEN, (whole, raw: string, arg?: string) => {
    const name = raw.toLowerCase();
    const instant = START_TOKENS.has(name) ? startMs : END_TOKENS.has(name) ? endMs : NOW_TOKENS.has(name) ? nowMs : null;
    if (arg !== undefined) {
      if (instant !== null && arg !== "") return formatDateLetters(instant, arg);
      if (name === "duration") return divided(durationS, arg) ?? whole;
      if (name === "offset") return divided(offsetS, arg) ?? whole;
      return whole;
    }
    if (instant !== null) return String(Math.floor(instant / 1000));
    if (name === "duration") return String(durationS);
    if (name === "offset") return String(offsetS);
    // Date parts are single letters and case-sensitive (m = month, M = minute): mapped by the original token.
    if (raw.length === 1 && DATE_LETTERS.includes(raw)) return formatDateLetters(startMs, raw);
    return whole;
  });
}

/**
 * Join an appended query [fragment] onto [base]. Playlists write it as "?utc=…", "&utc=…" or a bare
 * "utc=…"; a base that already has a query (a CDN token) must not get a second "?".
 */
function joinQuery(base: string, fragment: string): string {
  if (fragment === "") return base;
  const body = fragment.replace(/^\?/, "").replace(/^&/, "");
  return base.includes("?") ? `${base}&${body}` : `${base}?${body}`;
}

/**
 * Flussonic: the archive is a sibling of the live playlist. `…/ch/index.m3u8` → `…/ch/timeshift_abs-<start>.m3u8`;
 * `…/ch/mpegts` or `…/ch/index.ts` → `…/ch/archive-<start>-<duration>.ts`. The query is kept.
 */
function flussonic(liveUrl: string, startMs: number, endMs: number): string | null {
  const q = liveUrl.indexOf("?");
  const query = q >= 0 ? liveUrl.slice(q) : "";
  const path = q >= 0 ? liveUrl.slice(0, q) : liveUrl;
  const slash = path.lastIndexOf("/");
  if (slash <= 0 || /^[a-z]+:\/\/[^/]*$/i.test(path)) return null;
  const last = path.slice(slash + 1).toLowerCase();
  const prefix = path.slice(0, slash + 1);
  const startS = Math.floor(startMs / 1000);
  const durationS = Math.max(1, Math.floor((endMs - startMs) / 1000));
  if (last.endsWith(".m3u8")) return `${prefix}timeshift_abs-${startS}.m3u8${query}`;
  if (last === "mpegts" || last.endsWith(".ts")) return `${prefix}archive-${startS}-${durationS}.ts${query}`;
  return null;
}

/**
 * A finished programme's Flussonic recording as a closed playlist, `…/ch/index-<start>-<duration>.m3u8`, made from its
 * `timeshift_abs-<start>.m3u8` address. `timeshift_abs` grows like a live stream, and Samsung's player opens such a
 * playlist at its end: the archive "plays live" (#3062). Null while the programme is still on, and for any other address.
 */
export function flussonicRecordingUrl(archive: string, liveUrl: string, endMs: number, nowMs: number = Date.now()): string | null {
  const g = /^(.*\/)timeshift_abs-(\d+)\.m3u8(\?.*)?$/.exec(archive);
  if (!g || endMs > nowMs - 60_000) return null;
  const start = Number(g[2]);
  const duration = Math.floor(endMs / 1000) - start;
  if (duration <= 0) return null;
  const file = (liveUrl.split("?")[0] as string).split("/").pop() ?? "";
  const stem = /^(index|video|mono)\.m3u8$/i.exec(file)?.[1] ?? "index";
  return `${g[1]}${stem}-${start}-${duration}.m3u8${g[3] ?? ""}`;
}

/**
 * The other addresses of the same Flussonic recording, for when [archive] does not open. Servers differ in which they
 * answer: a raw stream's `archive-<start>-<length>.ts` had no other to try, while Kodi and OTT-play ask such a server for
 * `timeshift_abs`; and one whose live file is `video.m3u8` may know its archive by that name alone (#6434). [closed]: the
 * closed recording is among them (a TV; elsewhere the usual address plays as well).
 */
export function flussonicCopies(archive: string, liveUrl: string, endMs: number, closed: boolean, nowMs: number = Date.now()): string[] {
  const g = /^(.*\/)(?:timeshift_abs-(\d+)\.m3u8|archive-(\d+)-\d+\.ts)(\?.*)?$/.exec(archive);
  if (!g) return [];
  const [, folder, , raw, query = ""] = g;
  const start = Number(g[2] ?? raw);
  const length = Math.floor(endMs / 1000) - start;
  const over = length > 0 && endMs <= nowMs - 60_000;
  const file = (liveUrl.split("?")[0] as string).split("/").pop() ?? "";
  const out: string[] = [];
  if (raw !== undefined) {
    if (over) out.push(`index-${start}-${length}.m3u8`);
    out.push(`timeshift_abs-${start}.ts`, `timeshift_abs/${start}`);
  } else if (/^video\.m3u8$/i.test(file)) {
    if (over && closed) out.push(`index-${start}-${length}.m3u8`);
    out.push(`video-timeshift_abs-${start}.m3u8`, `timeshift_abs_video-${start}.m3u8`);
  }
  return out.map((x) => `${folder}${x}${query}`);
}

const XC_LIVE_URL = /^(https?:\/\/[^/]+)\/(?:live\/)?([^/]+)\/([^/]+)\/(\d+)(?:\.[A-Za-z0-9]+)?$/i;

/** Xtream's start stamp: `2021-01-01:00-00` in the panel's zone. */
function xtreamStart(ms: number, tz?: ArchiveZone): string {
  const f = fieldsOf(ms, tz);
  return `${f.Y}-${two(f.m)}-${two(f.d)}:${two(f.H)}-${two(f.M)}`;
}

/** `catchup="xc"`: an Xtream panel behind a plain M3U; its timeshift endpoint rebuilt from the live URL. */
function xtreamStyle(liveUrl: string, startMs: number, endMs: number, tz?: ArchiveZone): string | null {
  const g = XC_LIVE_URL.exec(liveUrl.split("?")[0] as string);
  if (!g) return null;
  // The start is written to the minute, so the length is counted from that minute and up: a guide with seconds in it
  // (20:00:45 to 20:30:30) got a recording that ended a minute and a half before the programme did (#5718).
  const durationMin = Math.max(1, Math.ceil((endMs - Math.floor(startMs / 60_000) * 60_000) / 60_000));
  return `${g[1]}/streaming/timeshift.php?username=${g[2]}&password=${g[3]}&stream=${g[4]}&start=${xtreamStart(startMs, tz)}&duration=${durationMin}`;
}

/**
 * The archive URL of an M3U channel from its `catchup` [type] and `catchup-source` [source] template:
 * append, a plain template, shift/timeshift/default, flussonic, xc. Null when nothing usable can be built.
 * [correctionMin] is the playlist's `catchup-correction`: the provider's archive clock that far off the guide's.
 * [zone] is the zone dates are written in; absent, the one set from Settings ([setArchiveZone]), else UTC.
 */
export function forM3u(
  liveUrl: string, type: string | undefined, source: string | undefined,
  startMs: number, endMs: number, zone?: ArchiveZone, correctionMin = 0, nowMs: number = Date.now(),
): string | null {
  const tz = zone ?? defaultZone;
  const template = source && source.trim() !== "" ? source : undefined;
  const kind = type?.trim().toLowerCase() || undefined;
  const shift = correctionMin * 60_000;
  const start = startMs + shift;
  const end = endMs + shift;
  if (template !== undefined && kind === "append") return joinQuery(liveUrl, fromTemplate(template, start, end, nowMs, tz));
  // Only the query ("?utc=${start}") under shift, default or no type: it belongs on the live address, alone it is no address.
  if (template !== undefined) return /^\s*[?&]/.test(template) ? joinQuery(liveUrl, fromTemplate(template.trim(), start, end, nowMs, tz)) : fromTemplate(template, start, end, nowMs, tz);
  // "append" with no template: the common ?utc=&lutc= query, as "shift" (Kodi's convention).
  if (kind === "shift" || kind === "timeshift" || kind === "default" || kind === "append") return joinQuery(liveUrl, fromTemplate(SHIFT_TEMPLATE, start, end, nowMs));
  if (kind !== undefined && (kind.startsWith("flussonic") || kind === "fs")) return flussonic(liveUrl, start, end);
  // Only the days, on a Flussonic address (the parser names it "days"): its own archive address is the one it answers.
  if (kind === "days" && looksFlussonic(liveUrl)) return flussonic(liveUrl, start, end);
  if (kind === "xc" || kind === "xtream") return xtreamStyle(liveUrl, start, end, tz);
  return null;
}

/**
 * The edem / ilook / megogo panel shape, `…/iptv/<TOKEN>/<id>/index.m3u8`: it looks like Flussonic but is not one — a
 * `timeshift_abs-…` path there quietly plays the live stream; its archive is the live address with `?utc=&lutc=`
 * (checked 2026-11-30 on ilook.epg.one and the author's playlist: `/arch/` segments come back).
 */
export function looksEdem(url: string): boolean {
  return /\/iptv\/[A-Za-z0-9]{6,}\/\d+\/(index|video|mono)\.m3u8(\?|$)/i.test(url);
}

/** A Flussonic stream address (`…/index.m3u8`, `…/video.m3u8`, `…/mpegts`, `…/mono.m3u8`): its archive is in the path. */
export function looksFlussonic(url: string): boolean {
  return /\/(index|video|mono|tracks-[^/]*)(-[^/]*)?\.(m3u8|ts)(\?|$)|\/mpegts(\?|$)/i.test(url);
}

const TIMESHIFT_PATH = /^(.+?)\/timeshift\/([^/]+)\/([^/]+)\/([^/]+)\/([^/]+)\/([^/.]+)\.(?:ts|m3u8)$/i;

/** A path segment re-encoded as a query value (`+` stays a plus, as a path means it). */
function queryValue(segment: string): string {
  let decoded = segment;
  try { decoded = decodeURIComponent(segment); } catch { /* keep it as it is */ }
  return encodeURIComponent(decoded).replace(/%20/g, "+");
}

/**
 * The path form of an Xtream archive URL (`…/timeshift/user/pass/duration/start/id.ts`) in the PHP
 * query form some panels need instead. Null for anything else.
 */
export function timeshiftPhpAlternate(url: string | null | undefined): string | null {
  const g = url ? TIMESHIFT_PATH.exec(url) : null;
  if (!g) return null;
  return `${g[1]}/streaming/timeshift.php?username=${queryValue(g[2] as string)}&password=${queryValue(g[3] as string)}&stream=${g[6]}&start=${g[5]}&duration=${g[4]}`;
}

/**
 * Archive addresses that start a little earlier, tried when [url] fails: a provider such as edem / ilook answers 404 when
 * the archive is asked to start after its own clock's now, which happens near the live edge (Rewind a few seconds) on a
 * TV whose clock runs ahead. Only an address with `utc=` within half an hour of [nowMs]; 2 then 10 minutes earlier.
 */
export function earlierArchiveUrls(url: string | null | undefined, nowMs: number = Date.now()): string[] {
  const m = url ? /([?&]utc=)(\d{9,11})(?=&|$)/.exec(url) : null;
  if (!url || !m) return [];
  const utc = Number(m[2]);
  if (nowMs / 1000 - utc > 1800) return [];
  return [120, 600].map((back) => url.slice(0, m.index) + m[1] + String(utc - back) + url.slice(m.index + m[0].length));
}

/** What [archiveUrl] needs from a channel (a parsed M3U entry). */
export interface ArchiveChannel {
  url: string;
  catchupDays?: number;
  catchupType?: string;
  catchupSource?: string;
  catchupCorrectionMin?: number;
}

/** Whether [channel] keeps the programme [startMs]..[stopMs]: already over, and within its archive days. */
export function hasArchive(channel: ArchiveChannel, startMs: number, stopMs: number, nowMs: number = Date.now()): boolean {
  const days = channel.catchupDays ?? 0;
  if (days <= 0 || stopMs > nowMs) return false;
  return startMs >= nowMs - days * 86_400_000;
}

/**
 * The archive address of the programme [startMs]..[stopMs] on [channel], or null when the channel keeps
 * none for it. A channel that only says how many days it keeps (an Xtream panel's own M3U usually gives
 * nothing more) is asked through the panel's timeshift endpoint when its URL has the Xtream shape.
 */
export function archiveUrl(channel: ArchiveChannel, startMs: number, stopMs: number, nowMs: number = Date.now(), zone?: ArchiveZone): string | null {
  if (!hasArchive(channel, startMs, stopMs, nowMs)) return null;
  const tz = zone ?? defaultZone;
  const correction = channel.catchupCorrectionMin ?? 0;
  const built = forM3u(channel.url, channel.catchupType, channel.catchupSource, startMs, stopMs, tz, correction, nowMs);
  if (built !== null) return built;
  if (channel.catchupType === undefined && channel.catchupSource === undefined) return guessedArchive(channel.url, startMs, stopMs, tz, correction, nowMs);
  return null;
}

/**
 * The archive address of a channel that gives only its days (tvg-rec, catchup-days, no type nor source): an Xtream
 * panel's address, an Edem one, a Flussonic one (its archive is in the path), else ?utc=&lutc= on the live address, as
 * Android's M3uParser reads it. Shared by a past programme and the one on air (rewinding it).
 */
export function guessedArchive(url: string, startMs: number, stopMs: number, tz: ArchiveZone | undefined, correctionMin: number, nowMs: number): string | null {
  const from = startMs + correctionMin * 60_000;
  const to = stopMs + correctionMin * 60_000;
  const x = xtreamStyle(url, from, to, tz ?? defaultZone);
  if (x !== null) return x;
  if (looksFlussonic(url) && !looksEdem(url)) return flussonic(url, from, to);
  return joinQuery(url, fromTemplate(SHIFT_TEMPLATE, from, to, nowMs));
}
