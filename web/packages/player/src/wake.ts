/*
 * Waking a channel before it is opened. Some providers start a channel's stream only when somebody asks for it: the
 * first request for its playlist waited 4 s on average and up to 9.6 s (1003 channels of one source, December 2026),
 * the next one 0.24 s. So the playlist of the channel the cursor rests on, or of the next one for CH+, is asked for
 * ahead: one small text, never a segment.
 *
 * Only a server seen to be slow is asked at all ([StreamWarmer.opened]): where channels open quickly there is nothing to
 * gain, and one that allows a single connection would cut the picture for it.
 *
 * A provider must not notice it: one request at a time, a pause between them, no channel twice in a row; an account with
 * a login in its address (Xtream, which counts connections) is never asked, nor a server that refused once, nor one
 * that answers at once anyway. A login may also hide in a token, and an account may allow one connection: where the picture
 * broke right after a neighbour was woken, that server is left alone for a day ([StreamWarmer.blame]).
 */

/** The cursor has to rest this long on a channel. */
export const WARM_REST_MS = 350;
/** The channel on screen plays this long before the next one is woken. */
export const WARM_NEXT_MS = 2_500;
/** Between the starts of two requests. */
export const WARM_GAP_MS = 1_000;
/** A channel woken this recently is still awake. */
export const WARM_FRESH_MS = 30_000;
/** An answer quicker than this needs no waking... */
export const WARM_FAST_MS = 600;
/** ...and so many in a row say it of the whole server, */
export const WARM_FAST_RUN = 5;
/** for this long. */
export const WARM_FAST_REST_MS = 10 * 60_000;
/** A server that refused is left alone this long. */
export const WARM_REFUSED_MS = 30 * 60_000;
/** A picture broken this soon after another channel was woken: the server took the one for the other. */
export const WARM_BLAME_MS = 8_000;
export const WARM_BLAMED_MS = 24 * 3_600_000;
/** A channel that took this long to open: its server starts streams on demand, */
export const WARM_SLOW_MS = 2_500;
/** and is taken for such this long. */
export const WARM_SLOW_FOR_MS = 7 * 24 * 3_600_000;
const SLOW_KEY = "skmate.warmSlow.v1";
const BLAMED_KEY = "skmate.warmBlamed.v1";
const WARM_TIMEOUT_MS = 12_000;
const REFUSED = [401, 403, 429, 458, 503];

const hostOf = (url: string): string => (/^https?:\/\/([^/?#]+)/i.exec(url)?.[1] ?? "").toLowerCase();

/**
 * A part of an address that is the viewer's own key: long with digits in it, or in capitals. A provider counts what is
 * opened with one key: a channel only woken was one more viewing to it, and it stopped the picture (#5451).
 */
const keyLike = (part: string): boolean => /^(?=.*\d)[\w-]{8,}$/.test(part) || /^[A-Z][A-Z0-9]{5,}$/.test(part) || part.length >= 24;

/** A playlist (`.m3u8`) with no login or key in its address and no headers of its own (a page cannot send them all). */
export function canWarm(url: string, headers?: Record<string, string>): boolean {
  if (headers && Object.keys(headers).length > 0) return false;
  const m = /^https?:\/\/([^/?#]+)(\/[^?#]*)(\?[^#]*)?/i.exec(url);
  if (!m) return false;
  const [, host = "", path = "", query = ""] = m;
  if (host.indexOf("@") >= 0 || !/\.m3u8$/i.test(path)) return false;
  // Xtream: /live/user/pass/1.m3u8 or /user/pass/1.m3u8.
  if (/^\/(live|movie|series|timeshift)\//i.test(path) || /^\/[^/]+\/[^/]+\/\d+\.m3u8$/i.test(path)) return false;
  if (path.split("/").slice(0, -1).some(keyLike)) return false;
  return !/[?&](username|password|mac|token|key|auth|hash|sid|uid|user|u|t)=/i.test(query) && !query.slice(1).split("&").some((q) => keyLike(q.slice(q.indexOf("=") + 1)));
}

/** Asks for [url] and gives the status, 0 where the page may not know it. */
export type WarmAsk = (url: string, signal: AbortSignal) => Promise<number>;

/** Servers that send no CORS headers: asked blind from the start (such an answer is enough to wake a channel). */
const blind = new Set<string>();
export const askPlaylist: WarmAsk = async (url, signal) => {
  const host = hostOf(url);
  if (!blind.has(host)) {
    try {
      const r = await fetch(url, { signal, cache: "no-store", credentials: "omit" });
      await r.text();
      return r.status;
    } catch (e) {
      if (signal.aborted) throw e;
      blind.add(host);
    }
  }
  await fetch(url, { signal, cache: "no-store", credentials: "omit", mode: "no-cors" });
  return 0;
};

/** Servers, each with the time its mark is good until: the ones a picture broke on, the ones slow to start a channel. */
function marks(key: string): Record<string, number> {
  try { const v = JSON.parse(localStorage.getItem(key) ?? "null") as unknown; return v && typeof v === "object" ? (v as Record<string, number>) : {}; } catch { return {}; }
}

/** Marks [host] until [until] and drops the marks that are over by [now]. */
function mark(key: string, host: string, until: number, now: number): void {
  const all = marks(key);
  all[host] = until;
  for (const h in all) if ((all[h] as number) <= now) delete all[h];
  try { localStorage.setItem(key, JSON.stringify(all)); } catch { /* this run only */ }
}

interface Server { fast: number; quietUntil: number }

export class StreamWarmer {
  private timer: ReturnType<typeof setTimeout> | undefined;
  private running: { url: string; ctrl: AbortController } | null = null;
  private lastAt = -Infinity;
  private lastUrl = "";
  private readonly warmed = new Map<string, number>();
  private readonly servers = new Map<string, Server>();
  private readonly slow = new Map<string, number>();

  constructor(private readonly ask: WarmAsk = askPlaylist, private readonly now: () => number = Date.now) {}

  /** Wakes [url] in [after] ms, unless another channel is named or [cancel] is called first. */
  soon(url: string, headers: Record<string, string> | undefined, after: number): void {
    clearTimeout(this.timer);
    if (typeof window !== "undefined" && "skmateMpv" in window) return; // the Windows and Linux app: one connection to a provider, always
    if (typeof AbortController === "undefined" || !canWarm(url, headers) || !this.wants(url)) return;
    this.timer = setTimeout(() => this.go(url), Math.max(after, this.lastAt + WARM_GAP_MS - this.now()));
  }

  /** The wait is over with nothing asked; [keep]: the channel being opened, whose request may go on. */
  cancel(keep?: string): void {
    clearTimeout(this.timer);
    if (this.running && this.running.url !== keep) { this.running.ctrl.abort(); this.running = null; }
  }

  /** The screen that asked is left: nothing more is woken, a request already out ends by itself. */
  forget(): void { clearTimeout(this.timer); }

  /** A channel showed its picture [took] ms after it was asked for. */
  opened(url: string, took: number): void {
    const host = hostOf(url), now = this.now();
    // Written once a day at most: a mark still fresh says the same.
    if (host === "" || took < WARM_SLOW_MS || !canWarm(url) || this.slowUntil(host) > now + WARM_SLOW_FOR_MS - 24 * 3_600_000) return;
    this.slow.set(host, now + WARM_SLOW_FOR_MS);
    mark(SLOW_KEY, host, now + WARM_SLOW_FOR_MS, now);
  }

  private slowUntil(host: string): number { return Math.max(this.slow.get(host) ?? 0, marks(SLOW_KEY)[host] ?? 0); }

  /** The picture of [playing] froze or broke: was it the channel woken a moment before? */
  blame(playing: string): void {
    const host = hostOf(playing);
    if (this.lastUrl === "" || this.lastUrl === playing || hostOf(this.lastUrl) !== host || this.now() - this.lastAt > WARM_BLAME_MS) return;
    this.forget();
    const until = this.now() + WARM_BLAMED_MS;
    mark(BLAMED_KEY, host, until, this.now());
    this.servers.set(host, { fast: 0, quietUntil: until });
  }

  private wants(url: string): boolean {
    if (this.running?.url === url) return false;
    const at = this.warmed.get(url);
    if (at !== undefined && this.now() - at < WARM_FRESH_MS) return false;
    const host = hostOf(url);
    if (this.slowUntil(host) <= this.now()) return false;
    return Math.max(this.servers.get(host)?.quietUntil ?? 0, marks(BLAMED_KEY)[host] ?? 0) <= this.now();
  }

  private go(url: string): void {
    if (!this.wants(url)) return;
    this.running?.ctrl.abort();
    const ctrl = new AbortController();
    const mine = { url, ctrl };
    this.running = mine;
    const from = this.lastAt = this.now();
    this.lastUrl = url;
    const limit = setTimeout(() => ctrl.abort(), WARM_TIMEOUT_MS);
    this.ask(url, ctrl.signal).then(
      (status) => { if (!ctrl.signal.aborted) this.learn(url, status, this.now() - from); },
      () => undefined, // a dead address: the player will say why
    ).then(() => { clearTimeout(limit); if (this.running === mine) this.running = null; });
  }

  private learn(url: string, status: number, took: number): void {
    const now = this.now();
    this.warmed.set(url, now);
    if (this.warmed.size > 60) this.warmed.delete(this.warmed.keys().next().value as string);
    const host = hostOf(url);
    const s = this.servers.get(host) ?? { fast: 0, quietUntil: 0 };
    this.servers.set(host, s);
    if (REFUSED.indexOf(status) >= 0) { s.quietUntil = now + WARM_REFUSED_MS; return; }
    s.fast = took < WARM_FAST_MS ? s.fast + 1 : 0;
    if (s.fast >= WARM_FAST_RUN) { s.fast = 0; s.quietUntil = now + WARM_FAST_REST_MS; }
  }
}

export const streamWarmer = new StreamWarmer();
