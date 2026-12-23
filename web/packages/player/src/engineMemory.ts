import type { PlayerEngine } from "./engine";

/*
 * Which player opened a stream last time. A channel the TV's own decoder refuses waited the whole open timeout on it
 * before hls.js or mpegts.js got their turn, at every zap; remembered, that player goes first and the channel opens at
 * once (other IPTV players keep the working engine per channel too). Kept by the stream's address without its query
 * (tokens change, the stream does not), for the newest few hundred streams.
 *
 * One bad open must not move a channel to another player for good (the provider still counts the connection just
 * closed, the TV has not let its decoder go yet: every player before the last one fails, once). So an entry is
 * `kept>last>day`: the player that goes first, the other one that opened the stream last time, the day that was. The
 * other takes the place only when it opens the stream twice in a row. Samsung's own player (LAST_RESORT) needs the two
 * even on a stream never opened before, and is asked again after RECHECK_DAYS. A plain `id` is an entry of before 2.9.18.
 */
const KEY = "skmate.engineFor.v1";
const MAX = 400;
/** Opens nearly everything, so on Auto it stands last: that it opened a stream says little of the players before it. */
const LAST_RESORT = "avplay";
const RECHECK_DAYS = 7;
const today = (): number => Math.floor(Date.now() / 86_400_000);

/** The player an entry puts first ("" = none yet), and the one waiting to take its place. */
function parse(entry: string | undefined): { kept: string; last: string } {
  const [id = "", last = "", day] = (entry ?? "").split(">");
  if (id !== LAST_RESORT) return { kept: id, last };
  return last === id && Math.abs(today() - Number(day)) < RECHECK_DAYS ? { kept: id, last: "" } : { kept: "", last: id };
}

interface StorageLike { getItem(k: string): string | null; setItem(k: string, v: string): void }

/** The stream's lasting part: scheme, host and path, no query or fragment. */
export function streamKey(url: string): string {
  const cut = url.search(/[?#]/);
  return (cut >= 0 ? url.slice(0, cut) : url).toLowerCase();
}

/** So many streams of one server in a row on the same player say how the next one opens. */
const SERVER_SAMPLE = 3;
/** Scheme, host and port, and whether the address is a playlist: a server may send both kinds, each its own way. */
function serverOf(url: string): string | null {
  const m = /^[a-z][a-z0-9+.-]*:\/\/[^/?#]+/i.exec(url);
  return m ? `${m[0].toLowerCase()} ${/\.m3u8$/i.test(streamKey(url)) ? "hls" : ""}` : null;
}

/** So soon after "playing" a decoder's error says it never played the stream. */
const FALSE_START_MS = 1_500;
/** The same for a recording: it is closed and starts at once, so one lost in its first seconds is not a line that broke. */
const FALSE_START_RECORDING_MS = 10_000;
/** How long "playing" has to hold before the TV's own decoder is remembered for a stream. */
export const heldFor = (recording = false): number => (recording ? FALSE_START_RECORDING_MS : FALSE_START_MS);
/**
 * The TV's own decoder said it plays and failed at once: a refusal of the stream (decode or format), not a break in the
 * middle of watching. Opened again on the same player it only does the same, for good.
 */
export const falseStart = (sinceOpenMs: number, errorCode: number, recording = false): boolean => sinceOpenMs < (recording ? FALSE_START_RECORDING_MS : FALSE_START_MS) && errorCode >= 3;

/** The players with [id] left for last. */
export const putLast = <T extends { id: string }>(engines: readonly T[], id: string): T[] =>
  [...engines.filter((e) => e.id !== id), ...engines.filter((e) => e.id === id)];

export class EngineMemory {
  constructor(private readonly storage: () => StorageLike | null) {}

  private read(): Record<string, string> {
    try { const v = JSON.parse(this.storage()?.getItem(KEY) ?? "null") as unknown; return v && typeof v === "object" ? (v as Record<string, string>) : {}; } catch { return {}; }
  }

  get(url: string): string | null { return parse(this.read()[streamKey(url)]).kept || null; }

  remember(url: string, engineId: string): void {
    const all = this.read();
    const k = streamKey(url);
    const { kept, last } = parse(all[k]);
    const sure = kept === engineId || last === engineId || ((!kept || kept === LAST_RESORT) && engineId !== LAST_RESORT);
    const entry = !sure ? `${kept}>${engineId}` : engineId === LAST_RESORT ? (kept === engineId ? all[k] as string : `${engineId}>${engineId}>${today()}`) : engineId;
    if (all[k] === entry) return;
    delete all[k];
    all[k] = entry; // newest last
    const keys = Object.keys(all);
    for (let i = 0; i < keys.length - MAX; i++) delete all[keys[i] as string];
    try { this.storage()?.setItem(KEY, JSON.stringify(all)); } catch { /* full: remembered for this run only */ }
  }

  /**
   * The player the last few streams of [url]'s server all opened on, or null when they differ or are too few. A provider
   * sends its channels one way: where the TV's decoder refused the last three, it would refuse this one too, and each
   * channel seen for the first time waited its whole open timeout to find that out.
   */
  ofServer(url: string): string | null {
    const server = serverOf(url);
    if (!server) return null;
    const all = this.read();
    const ids: string[] = [];
    const keys = Object.keys(all);
    for (let i = keys.length - 1; i >= 0 && ids.length < SERVER_SAMPLE; i--) if (serverOf(keys[i] as string) === server) ids.push(parse(all[keys[i] as string]).kept);
    return ids.length === SERVER_SAMPLE && ids.every((x) => x === ids[0]) ? ids[0] || null : null;
  }

  /**
   * [engines] with the one that opened [url] (else its server's last streams) first; the others keep their order.
   * A recording takes no hint from the server's channels: it is cut and packed its own way, and a player that opens
   * it may still lose its place, which no refusal tells.
   */
  order<T extends PlayerEngine>(engines: readonly T[], url: string, recording = false): T[] {
    const id = this.get(url) ?? (recording ? null : this.ofServer(url));
    const at = id ? engines.findIndex((e) => e.id === id) : -1;
    return at <= 0 ? [...engines] : [engines[at] as T, ...engines.filter((_, i) => i !== at)];
  }
}

export const engineMemory = new EngineMemory(() => (typeof localStorage !== "undefined" ? localStorage : null));
