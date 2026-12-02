import type { Source } from "./engine";

/** What a stream turned out to be from its first bytes: an HLS playlist, a raw MPEG-TS stream, or not known. */
export type StreamKind = "hls" | "ts" | null;

/** How long the look at a stream may hold the first engine back. */
export const PROBE_MS = 1500;
/** Bytes read: a playlist's first line, or two whole TS packets and a third sync byte. */
const PROBE_BYTES = 2048;

/**
 * An address whose type its name does not tell (`/play/123`, a Stalker link, `/live/user/pass/42`). Only these are
 * looked at: an `.m3u8` or `.ts` says it itself, and every look is one more connection to a provider that may allow few.
 */
export function needsProbe(url: string): boolean {
  let path: string;
  try { path = new URL(url).pathname; } catch { return false; }
  return !/\.(m3u8?|ts|mp4|mkv|mpd)$/i.test(path);
}

/** The kind from the response's type and first bytes. Pure, so it is tested. */
export function kindOf(contentType: string | null, bytes: Uint8Array): StreamKind {
  const ct = (contentType ?? "").toLowerCase();
  if (/mpegurl/.test(ct)) return "hls";
  if (/mp2t|mpeg-?ts/.test(ct)) return "ts";
  // A playlist starts with #EXTM3U, after a BOM or blank space at most.
  let i = 0;
  if (bytes[0] === 0xef && bytes[1] === 0xbb && bytes[2] === 0xbf) i = 3;
  while (i < bytes.length && (bytes[i] === 0x20 || bytes[i] === 0x0a || bytes[i] === 0x0d || bytes[i] === 0x09)) i++;
  const head = String.fromCharCode(...Array.from(bytes.subarray(i, i + 7)));
  if (head === "#EXTM3U") return "hls";
  // MPEG-TS: a sync byte 0x47 every 188 bytes (checked at two packets, so one stray 0x47 does not pass).
  if (bytes.length >= 189 && bytes[0] === 0x47 && bytes[188] === 0x47 && (bytes.length < 377 || bytes[376] === 0x47)) return "ts";
  return null;
}

const known = new Map<string, StreamKind>();

/**
 * Looks at the start of the stream (a ranged GET, read only as far as needed, then closed) to tell an HLS playlist from
 * raw MPEG-TS, so the engines that cannot play it are not tried for their whole open timeout each. Anything that goes
 * wrong (a provider without CORS, an old TV without streams in fetch, the time running out) says "not known", and the
 * engines are tried as before. The answer is kept for the address.
 */
export async function probeStream(source: Source, ms = PROBE_MS): Promise<StreamKind> {
  const url = source.url;
  if (known.has(url)) return known.get(url) ?? null;
  if (typeof fetch === "undefined" || typeof AbortController === "undefined") return null;
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), ms);
  try {
    const headers: Record<string, string> = { ...(source.headers ?? {}), Range: `bytes=0-${PROBE_BYTES - 1}` };
    const r = await fetch(url, { headers, signal: ctrl.signal, cache: "no-store" });
    if (!r.ok) return null;
    let bytes = new Uint8Array(0);
    const reader = r.body?.getReader?.();
    if (reader) {
      while (bytes.length < PROBE_BYTES) {
        const { done, value } = await reader.read();
        if (done || !value) break;
        const next = new Uint8Array(bytes.length + value.length);
        next.set(bytes); next.set(value, bytes.length);
        bytes = next;
      }
      void reader.cancel().catch(() => undefined);
    } else {
      bytes = new Uint8Array(await r.arrayBuffer()).subarray(0, PROBE_BYTES);
    }
    const kind = kindOf(r.headers.get("content-type"), bytes.subarray(0, PROBE_BYTES));
    if (kind) known.set(url, kind);
    return kind;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
    ctrl.abort(); // the connection goes at once: the engine opens its own
  }
}
