import type { HlsConfig, Loader, LoaderCallbacks, LoaderConfiguration, LoaderContext, LoaderStats } from "hls.js";

/*
 * The next channel made ready while this one plays: its playlist, the level it will open on and the first piece of its
 * picture are fetched ahead, so CH+ does not begin with three requests in a row. hls.js asks for them as ever and gets
 * them from here (warmLoader); what is not here, or has gone old, it loads itself. Nothing is decoded ahead: a TV has
 * one decoder. Whether a channel may be asked for at all beside the one that plays is the caller's to know.
 */

/** The master playlist: only names the levels, but may carry a token that does not live long. */
const MASTER_MS = 60_000;
/** A live playlist and its piece are good for about two target durations, within these. */
const LIVE_MIN_MS = 4_000;
const LIVE_MAX_MS = 15_000;
/** A piece larger than this is left to the player: it would hold too much of a TV's memory. */
export const MAX_PIECE_BYTES = 8_000_000;
const REQUEST_MS = 8_000;

export interface MasterLevel { url: string; bandwidth: number; height: number; codecs: string }

const attrOf = (line: string, name: string): string => {
  const m = new RegExp(`[:,]${name}=("[^"]*"|[^,]*)`).exec(line);
  return m ? (m[1] as string).replace(/^"|"$/g, "") : "";
};
const absolute = (url: string, base: string): string | null => { try { return new URL(url, base).href; } catch { return null; } };

/** The levels a master playlist names; none for a playlist of pieces. */
export function levelsOf(text: string, base: string): MasterLevel[] {
  const out: MasterLevel[] = [];
  let info: string | null = null;
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (line.startsWith("#EXT-X-STREAM-INF:")) { info = line; continue; }
    if (!info || line === "" || line.charAt(0) === "#") continue;
    const url = absolute(line, base);
    if (url) out.push({ url, bandwidth: Number(attrOf(info, "BANDWIDTH")) || 0, height: Number(attrOf(info, "RESOLUTION").split("x")[1]) || 0, codecs: attrOf(info, "CODECS") });
    info = null;
  }
  return out;
}

/** The level to open on: the best the line carries with room to spare and the screen shows, else the lightest. */
export function levelFor(levels: readonly MasterLevel[], bandwidth: number, maxHeight: number, plays: (codecs: string) => boolean = () => true): MasterLevel | null {
  const able = levels.filter((l) => plays(l.codecs)).sort((a, b) => a.bandwidth - b.bandwidth);
  const fit = able.filter((l) => l.bandwidth <= bandwidth * 0.7 && l.height <= maxHeight);
  return fit[fit.length - 1] ?? able[0] ?? null;
}

/**
 * The piece a live playlist is opened on (three target durations before its end, hls.js' own rule), and how long the
 * playlist is good for. Null where there is nothing to fetch ahead: a recording, pieces cut by byte range.
 */
export function openingPiece(text: string, base: string): { url: string; ms: number } | null {
  if (/#EXT-X-(ENDLIST|BYTERANGE|PLAYLIST-TYPE)/.test(text)) return null;
  const target = Number(/#EXT-X-TARGETDURATION:(\d+)/.exec(text)?.[1]) || 0;
  const pieces: Array<{ url: string; length: number }> = [];
  let length = 0;
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (line.startsWith("#EXTINF:")) length = parseFloat(line.slice(8)) || target;
    else if (line !== "" && line.charAt(0) !== "#") { pieces.push({ url: line, length }); length = 0; }
  }
  if (pieces.length === 0 || !(target > 0)) return null;
  let at = pieces.length - 1;
  for (let left = 3 * target - (pieces[at]?.length ?? 0); left > 0.01 && at > 0; at--) left -= pieces[at - 1]?.length ?? 0;
  const url = absolute((pieces[at] as { url: string }).url, base);
  return url ? { url, ms: Math.min(LIVE_MAX_MS, Math.max(LIVE_MIN_MS, 2000 * target)) } : null;
}

/** The line carries another stream beside the one on screen ([rate] bits a second, 0: not told) with room to spare. */
export function lineFor(bandwidth: number, rate: number): boolean { return bandwidth >= 3 * (rate > 0 ? rate : 2_500_000); }

/** One answer kept: the body, the address it came from in the end, and when. */
interface Kept { url: string; data: string | ArrayBuffer; at: number; took: number; first: number; ms: number }

export interface WarmOptions {
  headers?: Record<string, string> | undefined;
  /** What the line was last measured to carry, bits a second; 0: not known, the level is then left to the player. */
  bandwidth: number;
  maxHeight: number;
  plays?: (codecs: string) => boolean;
}

export class Warmer {
  private url: string | null = null;
  private stop: AbortController | null = null;
  private readonly kept = new Map<string, Promise<Kept | null>>();
  private level: string | null = null;
  /** The piece still on its way. */
  private half: { url: string; stop: AbortController } | null = null;
  /** The channel has been opened: the player asks for the rest itself. */
  private opened = false;

  constructor(private readonly get: typeof fetch = (...a) => fetch(...a), private readonly now: () => number = Date.now) {}

  /** The channel at [url] made ready, in the place of the one before it. */
  start(url: string, o: WarmOptions): Promise<void> {
    if (typeof AbortController === "undefined") return Promise.resolve();
    this.clear();
    this.url = url;
    const ctrl = this.stop = new AbortController();
    return this.run(url, o, ctrl).catch(() => undefined); // not to be had: the player opens the channel as ever
  }

  private async run(url: string, o: WarmOptions, ctrl: AbortController): Promise<void> {
    const text = async (u: string) => {
      const k = await this.fetch(u, o, ctrl, false);
      return k && !ctrl.signal.aborted && /^\uFEFF?\s*#EXTM3U/.test(k.data as string) ? k : null;
    };
    let list = await text(url);
    if (!list) { this.kept.delete(url); return; }
    const levels = levelsOf(list.data as string, list.url);
    if (levels.length > 0) {
      list.ms = MASTER_MS;
      const pick = levels.length === 1 ? levels[0] as MasterLevel : o.bandwidth > 0 ? levelFor(levels, o.bandwidth, o.maxHeight, o.plays) : null;
      if (!pick) return;
      if (this.opened || ctrl.signal.aborted) return;
      list = await text(pick.url);
      if (!list) { this.kept.delete(pick.url); return; }
      this.level = pick.url;
    }
    const piece = openingPiece(list.data as string, list.url);
    if (!piece) return; // the list itself stays for its shortest time
    list.ms = piece.ms;
    if (this.opened || ctrl.signal.aborted) return;
    const half = this.half = { url: piece.url, stop: new AbortController() };
    const got = await this.fetch(piece.url, o, half.stop, true);
    if (this.half === half) this.half = null;
    if (got) got.ms = piece.ms;
  }

  private fetch(url: string, o: WarmOptions, ctrl: AbortController, piece: boolean): Promise<Kept | null> {
    const asked = this.now();
    const late = setTimeout(() => ctrl.abort(), REQUEST_MS);
    const work = this.get(url, { ...(piece ? { cache: "no-store" as const } : {}), ...(o.headers ? { headers: o.headers } : {}), signal: ctrl.signal }).then(async (r): Promise<Kept | null> => {
      if (!r.ok || (piece && Number(r.headers.get("content-length") ?? 0) > MAX_PIECE_BYTES)) { ctrl.abort(); return null; }
      const first = this.now() - asked;
      const data = piece ? await r.arrayBuffer() : await r.text();
      if (piece && ((data as ArrayBuffer).byteLength === 0 || (data as ArrayBuffer).byteLength > MAX_PIECE_BYTES)) return null;
      return { url: r.url || url, data, at: this.now(), took: this.now() - asked, first, ms: LIVE_MIN_MS };
    }).catch(() => null).then((k) => { clearTimeout(late); return k; });
    this.kept.set(url, work);
    return work;
  }

  /** What is kept (or on its way) for [url], once: a live playlist asked for again is a newer one. */
  take(url: string): Promise<Kept | null> | null {
    const work = this.kept.get(url);
    if (!work) return null;
    this.kept.delete(url);
    return work.then((k) => (k && this.now() - k.at <= k.ms ? k : null));
  }

  /** The level fetched ahead, for the player to open on. */
  get openOn(): string | null { return this.level; }

  /**
   * [url] opens (null: none): what is ready for it stays, anything else is let go and no longer loads. A piece half
   * way is left to the player: it shows the picture from the first part of it, and here it would wait for the whole.
   */
  only(url: string | null): void {
    if (this.url !== url) { this.clear(); return; }
    this.opened = true;
    if (this.half) { this.kept.delete(this.half.url); this.half.stop.abort(); this.half = null; }
  }

  clear(): void {
    this.stop?.abort();
    this.half?.stop.abort();
    this.half = null;
    this.opened = false;
    this.stop = null;
    this.url = null;
    this.level = null;
    this.kept.clear();
  }
}

export const warmer = new Warmer();

type LoaderClass = new (config: HlsConfig) => Loader<LoaderContext>;

/** hls.js' own loader ([config].loader), which first looks at what [from] has ready. */
export function warmLoader(from: Warmer = warmer): LoaderClass {
  return class WarmLoader implements Loader<LoaderContext> {
    private readonly inner: Loader<LoaderContext>;
    private own: LoaderContext | null = null;
    private age: number | null = null;
    private gone = false;
    /** Tells hls.js of a load called off while its answer is still awaited here. */
    private called: (() => void) | null = null;
    constructor(config: HlsConfig) { this.inner = new (config.loader as unknown as LoaderClass)(config); }
    get stats(): LoaderStats { return this.inner.stats; }
    get context(): LoaderContext | null { return this.own ?? this.inner.context; }
    load(context: LoaderContext, config: LoaderConfiguration, callbacks: LoaderCallbacks<LoaderContext>): void {
      const ready = context.rangeEnd ? null : from.take(context.url);
      if (!ready) { this.inner.load(context, config, callbacks); return; }
      this.own = context;
      this.called = () => callbacks.onAbort?.(this.inner.stats, context, null);
      void ready.then((k) => {
        if (this.gone) return;
        this.called = null;
        if (!k) { this.own = null; this.inner.load(context, config, callbacks); return; }
        const s = this.inner.stats;
        const size = typeof k.data === "string" ? k.data.length : k.data.byteLength;
        // The times it really took, up to now: the line's speed is measured by them.
        const end = performance.now();
        s.loading.start = Math.max(0.1, end - k.took);
        s.loading.first = s.loading.start + k.first;
        s.loading.end = end;
        s.loaded = s.total = size;
        // Where it really came from: a provider's "deny" clip is known by that address.
        const came = { responseURL: k.url } as unknown as XMLHttpRequest;
        this.age = Math.max(0, (Date.now() - k.at) / 1000);
        if (callbacks.onProgress && typeof k.data !== "string") {
          callbacks.onProgress(s, context, k.data, came);
          callbacks.onSuccess({ url: k.url, data: new ArrayBuffer(0), code: 200 }, s, context, came);
        } else callbacks.onSuccess({ url: k.url, data: k.data, code: 200 }, s, context, came);
      });
    }
    abort(): void { const tell = this.called; this.called = null; this.gone = true; this.inner.abort(); tell?.(); }
    destroy(): void { this.gone = true; this.own = null; this.called = null; this.inner.destroy(); }
    getCacheAge(): number | null { return this.age ?? this.inner.getCacheAge?.() ?? null; }
    getResponseHeader(name: string): string | null { return this.age !== null ? null : this.inner.getResponseHeader?.(name) ?? null; }
  };
}
