/*
 * The home network's side of a playlist from the phone, as in zadanie "QR без сервера" and platform/lan/crypto.js: the
 * mark a key is known by (X-Skmate-Key) and the opening of a box. Plain JavaScript: a TV's page has no crypto.subtle on
 * every model, and what comes is a few hundred bytes. The examples both sides must agree on: platform/lan/examples.json.
 */
import { gcmOpen } from "./gcm";
import { fromB64u, toB64u } from "./pairCrypto";

const K: number[] = [], H0: number[] = [];
(() => {
  const frac = (x: number) => ((x - Math.floor(x)) * 4294967296) | 0;
  for (let n = 2; K.length < 64; n++) {
    let prime = true;
    for (let i = 2; i * i <= n; i++) if (n % i === 0) { prime = false; break; }
    if (!prime) continue;
    if (H0.length < 8) H0.push(frac(Math.pow(n, 1 / 2)));
    K.push(frac(Math.pow(n, 1 / 3)));
  }
})();

const latin = (s: string): Uint8Array => { const b = unescape(encodeURIComponent(s)), out = new Uint8Array(b.length); for (let i = 0; i < b.length; i++) out[i] = b.charCodeAt(i); return out; };
const text = (b: Uint8Array): string => { let s = ""; for (let i = 0; i < b.length; i++) s += String.fromCharCode(b[i] as number); return decodeURIComponent(escape(s)); };
const join = (a: Uint8Array, b: Uint8Array): Uint8Array => { const out = new Uint8Array(a.length + b.length); out.set(a); out.set(b, a.length); return out; };
const ror = (x: number, n: number): number => (x >>> n) | (x << (32 - n));

export function sha256(m: Uint8Array): Uint8Array {
  const h = H0.slice(), size = ((m.length + 9 + 63) >> 6) << 6, p = new Uint8Array(size), v = new DataView(p.buffer), w = new Int32Array(64);
  p.set(m);
  p[m.length] = 0x80;
  v.setUint32(size - 4, m.length * 8);
  for (let at = 0; at < size; at += 64) {
    for (let i = 0; i < 64; i++) {
      if (i < 16) { w[i] = v.getInt32(at + i * 4); continue; }
      const a = w[i - 15] as number, b = w[i - 2] as number;
      w[i] = (w[i - 16] as number) + (w[i - 7] as number) + (ror(a, 7) ^ ror(a, 18) ^ (a >>> 3)) + (ror(b, 17) ^ ror(b, 19) ^ (b >>> 10));
    }
    let [a, b, c, d, e, f, g, k] = h as [number, number, number, number, number, number, number, number];
    for (let i = 0; i < 64; i++) {
      const t1 = (k + (ror(e, 6) ^ ror(e, 11) ^ ror(e, 25)) + ((e & f) ^ (~e & g)) + (K[i] as number) + (w[i] as number)) | 0;
      const t2 = ((ror(a, 2) ^ ror(a, 13) ^ ror(a, 22)) + ((a & b) ^ (a & c) ^ (b & c))) | 0;
      k = g; g = f; f = e; e = (d + t1) | 0; d = c; c = b; b = a; a = (t1 + t2) | 0;
    }
    [a, b, c, d, e, f, g, k].forEach((x, i) => { h[i] = ((h[i] as number) + x) | 0; });
  }
  const out = new Uint8Array(32), o = new DataView(out.buffer);
  h.forEach((x, i) => o.setInt32(i * 4, x));
  return out;
}

function hmac(key: Uint8Array, m: Uint8Array): Uint8Array {
  const inner = new Uint8Array(64), outer = new Uint8Array(64);
  for (let i = 0; i < 64; i++) { const k = i < key.length ? (key[i] as number) : 0; inner[i] = k ^ 0x36; outer[i] = k ^ 0x5c; } // every key here is 32 bytes
  return sha256(join(outer, sha256(join(inner, m))));
}

/** The first 16 bytes of SHA-256 of [label] + [key], in base64url: what a key is known by without being told. */
export const markOf = (label: string, key: string): string => toB64u(sha256(latin(label + key)).subarray(0, 16));

/** X-Skmate-Key. */
export const lanMark = (key: string): string => markOf("skmate-lan-v1:", key);

/** The payload in a box from POST /send, or null when it was not sealed with [key]. */
export function lanOpen(key: string, iv: string, data: string): Record<string, string> | null {
  const raw = fromB64u(key), n = fromB64u(iv), box = fromB64u(data);
  if (!raw || raw.length !== 32 || !n || !box) return null;
  // HKDF-SHA-256 without a salt; 32 bytes are its first block.
  const k = hmac(hmac(new Uint8Array(32), raw), join(latin("skmate-lan-v1"), new Uint8Array([1])));
  const plain = gcmOpen(k, n, new Uint8Array(0), box);
  if (!plain) return null;
  try {
    const o = JSON.parse(text(plain)) as unknown;
    if (!o || typeof o !== "object") return null;
    const out: Record<string, string> = {};
    for (const name of Object.keys(o)) { const v = (o as Record<string, unknown>)[name]; if (typeof v === "string") out[name] = v; }
    return out;
  } catch { return null; }
}
