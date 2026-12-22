/**
 * How far a live HLS channel's picture is behind the clock, in ms. A player starts a live playlist about three of its
 * segments before the newest, so the picture on screen is that much in the past (30 s with 10 s segments). Rewinding
 * counts from the clock, and "1 min back" played only 30 s before what was on screen (Tizen 10, Margarita): the
 * rewind counts from the picture instead. hls.js has read the playlist's EXT-X-TARGETDURATION and says it
 * ([knowSegment]); beside the TV's own player the playlist is read here, once per address and only when the viewer
 * rewinds: asked for with every channel, it was a second connection beside the one that opened. Anything that goes
 * wrong (no CORS, not HLS) says 0, the old way.
 */
const known = new Map<string, number>();
const SEGMENTS_BEHIND = 3;

export function targetDuration(text: string): number | null {
  const m = /#EXT-X-TARGETDURATION:\s*(\d+(?:\.\d+)?)/.exec(text);
  return m ? Number(m[1]) : null;
}

/** The first variant of a master playlist, absolute. */
export function firstVariant(text: string, base: string): string | null {
  const lines = text.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    if (!/^#EXT-X-STREAM-INF/.test(lines[i] ?? "")) continue;
    const next = lines.slice(i + 1).find((l) => l.trim() && !l.startsWith("#"));
    if (!next) return null;
    try { return new URL(next.trim(), base).href; } catch { return null; }
  }
  return null;
}

async function text(url: string): Promise<string | null> {
  try { const r = await fetch(url, { cache: "no-store" }); return r.ok ? await r.text() : null; } catch { return null; }
}

export function liveLagKnown(url: string): number { return known.get(url) ?? 0; }

// More than a minute behind is a stuck stream, not a delay (as Android's LiveTimeshift).
function lagOf(segment: number | null): number {
  const ms = segment && segment > 0 ? Math.round(segment * SEGMENTS_BEHIND * 1000) : 0;
  return ms <= 60_000 ? ms : 0;
}

/** The player that plays [url] has read its playlist: segments of [segment] seconds. Nothing is asked for. */
export function knowSegment(url: string, segment: number): void { known.set(url, lagOf(segment)); }

export async function measureLiveLag(url: string): Promise<number> {
  if (known.has(url)) return known.get(url) as number;
  if (!/\.m3u8?(\?|$)/i.test(url)) { known.set(url, 0); return 0; }
  let body = await text(url);
  let td = body ? targetDuration(body) : null;
  if (body && td === null) { const v = firstVariant(body, url); body = v ? await text(v) : null; td = body ? targetDuration(body) : null; }
  const lag = lagOf(td);
  known.set(url, lag);
  return lag;
}
