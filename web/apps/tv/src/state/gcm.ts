/*
 * AES-256-GCM opened without the engine's help. LG sets of 2016 (webOS 3, Chrome 38) have crypto.subtle but could not
 * open a playlist from the phone: it reached the TV, and the TV only asked for another code (#5300). A playlist is a few
 * hundred bytes, so plain JavaScript is quick enough even there.
 */

const SBOX = new Uint8Array(256);
(() => {
  let p = 1, q = 1;
  do {
    p = (p ^ (p << 1) ^ (p & 0x80 ? 0x11b : 0)) & 255;
    q ^= q << 1; q ^= q << 2; q ^= q << 4; q &= 255;
    if (q & 0x80) q ^= 0x09;
    SBOX[p] = (q ^ rot(q, 1) ^ rot(q, 2) ^ rot(q, 3) ^ rot(q, 4) ^ 0x63) & 255;
  } while (p !== 1);
  SBOX[0] = 0x63;
})();
function rot(x: number, n: number): number { return ((x << n) | (x >> (8 - n))) & 255; }
const at = (a: Uint8Array, i: number): number => a[i] as number;
const twice = (x: number): number => ((x << 1) ^ (x & 0x80 ? 0x1b : 0)) & 255;

/** The 15 round keys of a 32-byte key, one after another. */
function expand(key: Uint8Array): Uint8Array {
  const w = new Uint8Array(240);
  w.set(key);
  let rcon = 1;
  for (let i = 32; i < 240; i += 4) {
    let t = [at(w, i - 4), at(w, i - 3), at(w, i - 2), at(w, i - 1)] as [number, number, number, number];
    if (i % 32 === 0) { t = [at(SBOX, t[1]) ^ rcon, at(SBOX, t[2]), at(SBOX, t[3]), at(SBOX, t[0])]; rcon = twice(rcon); }
    else if (i % 32 === 16) t = [at(SBOX, t[0]), at(SBOX, t[1]), at(SBOX, t[2]), at(SBOX, t[3])];
    for (let k = 0; k < 4; k++) w[i + k] = at(w, i + k - 32) ^ (t[k] as number);
  }
  return w;
}

function block(w: Uint8Array, input: Uint8Array): Uint8Array {
  let s = new Uint8Array(16);
  for (let i = 0; i < 16; i++) s[i] = at(input, i) ^ at(w, i);
  for (let r = 1; r <= 14; r++) {
    const n = new Uint8Array(16);
    for (let i = 0; i < 16; i++) n[i] = at(SBOX, at(s, (i + 4 * (i % 4)) % 16));
    if (r < 14) {
      for (let c = 0; c < 16; c += 4) {
        const a = at(n, c), b = at(n, c + 1), d = at(n, c + 2), e = at(n, c + 3), all = a ^ b ^ d ^ e;
        n[c] = a ^ all ^ twice(a ^ b); n[c + 1] = b ^ all ^ twice(b ^ d); n[c + 2] = d ^ all ^ twice(d ^ e); n[c + 3] = e ^ all ^ twice(e ^ a);
      }
    }
    for (let i = 0; i < 16; i++) n[i] = at(n, i) ^ at(w, r * 16 + i);
    s = n;
  }
  return s;
}

/** x times h in the field GCM counts in. */
function times(x: Uint8Array, h: Uint8Array): Uint8Array {
  const z = new Uint8Array(16), v = new Uint8Array(h);
  for (let i = 0; i < 128; i++) {
    if (at(x, i >> 3) & (0x80 >> (i & 7))) for (let k = 0; k < 16; k++) z[k] = at(z, k) ^ at(v, k);
    const odd = at(v, 15) & 1;
    for (let k = 15; k > 0; k--) v[k] = (at(v, k) >> 1) | ((at(v, k - 1) & 1) << 7);
    v[0] = (at(v, 0) >> 1) ^ (odd ? 0xe1 : 0);
  }
  return z;
}

/** What [box] (the text and its 16-byte tag) holds, or null when it was not sealed with this key, nonce and [aad]. */
export function gcmOpen(key: Uint8Array, iv: Uint8Array, aad: Uint8Array, box: Uint8Array): Uint8Array | null {
  if (key.length !== 32 || iv.length !== 12 || box.length < 16) return null;
  const w = expand(key), h = block(w, new Uint8Array(16)), size = box.length - 16;
  let sum = new Uint8Array(16);
  const mix = (a: Uint8Array, len: number) => {
    for (let i = 0; i < len; i += 16) {
      for (let k = 0; k < 16 && i + k < len; k++) sum[k] = at(sum, k) ^ at(a, i + k);
      sum = times(sum, h) as typeof sum;
    }
  };
  mix(aad, aad.length);
  mix(box, size);
  const lens = new DataView(new ArrayBuffer(16));
  lens.setUint32(4, aad.length * 8);
  lens.setUint32(12, size * 8);
  mix(new Uint8Array(lens.buffer), 16);
  const ctr = new Uint8Array(16);
  ctr.set(iv);
  const n = new DataView(ctr.buffer);
  n.setUint32(12, 1);
  const first = block(w, ctr);
  let wrong = 0;
  for (let k = 0; k < 16; k++) wrong |= at(sum, k) ^ at(first, k) ^ at(box, size + k);
  if (wrong !== 0) return null;
  const out = new Uint8Array(size);
  for (let i = 0; i < size; i += 16) {
    n.setUint32(12, 2 + i / 16);
    const s = block(w, ctr);
    for (let k = 0; k < 16 && i + k < size; k++) out[i + k] = at(box, i + k) ^ at(s, k);
  }
  return out;
}
