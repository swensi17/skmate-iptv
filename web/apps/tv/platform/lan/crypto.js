/*
 * What the phone's page needs to seal a playlist where the browser gives no crypto.subtle (a page over plain http):
 * SHA-256, HKDF-SHA-256 and AES-256-GCM, plain ES5. Checked on the published examples (FIPS 180, RFC 5869, the GCM
 * specification) and against Node's own crypto in lan.test.mjs. Put into the page by page.mjs.
 */
var LanCrypto = (function () {
  "use strict";
  var K = [], H0 = [];
  (function () {
    function frac(x) { return ((x - Math.floor(x)) * 4294967296) | 0; }
    for (var n = 2; K.length < 64; n++) {
      var prime = true;
      for (var i = 2; i * i <= n; i++) if (n % i === 0) { prime = false; break; }
      if (!prime) continue;
      if (H0.length < 8) H0.push(frac(Math.pow(n, 1 / 2)));
      K.push(frac(Math.pow(n, 1 / 3)));
    }
  })();
  function utf8(s) {
    var b = unescape(encodeURIComponent(s)), out = new Uint8Array(b.length);
    for (var i = 0; i < b.length; i++) out[i] = b.charCodeAt(i);
    return out;
  }
  function join(a, b) { var out = new Uint8Array(a.length + b.length); out.set(a); out.set(b, a.length); return out; }
  function b64u(bytes) { var s = ""; for (var i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]); return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, ""); }
  function unb64u(t) { var b = atob(t.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((t.length + 3) % 4)), o = new Uint8Array(b.length); for (var i = 0; i < b.length; i++) o[i] = b.charCodeAt(i); return o; }

  function sha256(m) {
    var h = H0.slice(), size = ((m.length + 9 + 63) >> 6) << 6, p = new Uint8Array(size), v = new DataView(p.buffer), w = new Int32Array(64);
    p.set(m); p[m.length] = 0x80;
    v.setUint32(size - 8, Math.floor(m.length / 536870912)); v.setUint32(size - 4, (m.length << 3) >>> 0);
    for (var at = 0; at < size; at += 64) {
      var i, x = h.slice();
      for (i = 0; i < 16; i++) w[i] = v.getInt32(at + i * 4);
      for (; i < 64; i++) {
        var a = w[i - 15], b = w[i - 2];
        w[i] = w[i - 16] + w[i - 7] + (((a >>> 7) | (a << 25)) ^ ((a >>> 18) | (a << 14)) ^ (a >>> 3)) + (((b >>> 17) | (b << 15)) ^ ((b >>> 19) | (b << 13)) ^ (b >>> 10));
      }
      for (i = 0; i < 64; i++) {
        var e = x[4], c = x[0];
        var t1 = (x[7] + (((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7))) + ((e & x[5]) ^ (~e & x[6])) + K[i] + w[i]) | 0;
        var t2 = ((((c >>> 2) | (c << 30)) ^ ((c >>> 13) | (c << 19)) ^ ((c >>> 22) | (c << 10))) + ((c & x[1]) ^ (c & x[2]) ^ (x[1] & x[2]))) | 0;
        x = [(t1 + t2) | 0, c, x[1], x[2], (x[3] + t1) | 0, e, x[5], x[6]];
      }
      for (i = 0; i < 8; i++) h[i] = (h[i] + x[i]) | 0;
    }
    var out = new Uint8Array(32), o = new DataView(out.buffer);
    for (var k = 0; k < 8; k++) o.setInt32(k * 4, h[k]);
    return out;
  }
  function hmac(key, m) {
    var k = new Uint8Array(64), inner = new Uint8Array(64), outer = new Uint8Array(64);
    k.set(key.length > 64 ? sha256(key) : key);
    for (var i = 0; i < 64; i++) { inner[i] = k[i] ^ 0x36; outer[i] = k[i] ^ 0x5c; }
    return sha256(join(outer, sha256(join(inner, m))));
  }
  function hkdf(ikm, salt, info, size) {
    var prk = hmac(salt.length ? salt : new Uint8Array(32), ikm), t = new Uint8Array(0), out = new Uint8Array(0);
    for (var n = 1; out.length < size; n++) { t = hmac(prk, join(join(t, info), new Uint8Array([n]))); out = join(out, t); }
    return out.subarray(0, size);
  }

  var S = new Uint8Array(256);
  (function () {
    function rot(x, n) { return ((x << n) | (x >> (8 - n))) & 255; }
    var p = 1, q = 1;
    do {
      p = (p ^ (p << 1) ^ (p & 0x80 ? 0x11b : 0)) & 255;
      q ^= q << 1; q ^= q << 2; q ^= q << 4; q &= 255; if (q & 0x80) q ^= 9;
      S[p] = (q ^ rot(q, 1) ^ rot(q, 2) ^ rot(q, 3) ^ rot(q, 4) ^ 0x63) & 255;
    } while (p !== 1);
    S[0] = 0x63;
  })();
  function twice(x) { return ((x << 1) ^ (x & 0x80 ? 0x1b : 0)) & 255; }
  function expand(key) {
    var w = new Uint8Array(240), rcon = 1;
    w.set(key);
    for (var i = 32; i < 240; i += 4) {
      var t = [w[i - 4], w[i - 3], w[i - 2], w[i - 1]];
      if (i % 32 === 0) { t = [S[t[1]] ^ rcon, S[t[2]], S[t[3]], S[t[0]]]; rcon = twice(rcon); }
      else if (i % 32 === 16) t = [S[t[0]], S[t[1]], S[t[2]], S[t[3]]];
      for (var k = 0; k < 4; k++) w[i + k] = w[i + k - 32] ^ t[k];
    }
    return w;
  }
  function block(w, input) {
    var s = new Uint8Array(16), i, r, c;
    for (i = 0; i < 16; i++) s[i] = input[i] ^ w[i];
    for (r = 1; r <= 14; r++) {
      var n = new Uint8Array(16);
      for (i = 0; i < 16; i++) n[i] = S[s[(i + 4 * (i % 4)) % 16]];
      if (r < 14) for (c = 0; c < 16; c += 4) {
        var a = n[c], b = n[c + 1], d = n[c + 2], e = n[c + 3], all = a ^ b ^ d ^ e;
        n[c] = a ^ all ^ twice(a ^ b); n[c + 1] = b ^ all ^ twice(b ^ d); n[c + 2] = d ^ all ^ twice(d ^ e); n[c + 3] = e ^ all ^ twice(e ^ a);
      }
      for (i = 0; i < 16; i++) s[i] = n[i] ^ w[r * 16 + i];
    }
    return s;
  }
  function times(x, h) {
    var z = new Uint8Array(16), v = new Uint8Array(h), k;
    for (var i = 0; i < 128; i++) {
      if (x[i >> 3] & (0x80 >> (i & 7))) for (k = 0; k < 16; k++) z[k] ^= v[k];
      var odd = v[15] & 1;
      for (k = 15; k > 0; k--) v[k] = (v[k] >> 1) | ((v[k - 1] & 1) << 7);
      v[0] = (v[0] >> 1) ^ (odd ? 0xe1 : 0);
    }
    return z;
  }
  /** The text sealed, its 16-byte tag at the end. */
  function gcmSeal(key, iv, aad, text) {
    var w = expand(key), h = block(w, new Uint8Array(16)), ctr = new Uint8Array(16), n = new DataView(ctr.buffer), out = new Uint8Array(text.length + 16), i, k, s;
    ctr.set(iv);
    for (i = 0; i < text.length; i += 16) {
      n.setUint32(12, 2 + i / 16);
      s = block(w, ctr);
      for (k = 0; k < 16 && i + k < text.length; k++) out[i + k] = text[i + k] ^ s[k];
    }
    var sum = new Uint8Array(16);
    function mix(a, size) { for (var j = 0; j < size; j += 16) { for (var q = 0; q < 16 && j + q < size; q++) sum[q] ^= a[j + q]; sum = times(sum, h); } }
    mix(aad, aad.length); mix(out, text.length);
    var lens = new DataView(new ArrayBuffer(16));
    lens.setUint32(4, aad.length * 8); lens.setUint32(12, text.length * 8);
    mix(new Uint8Array(lens.buffer), 16);
    n.setUint32(12, 1);
    s = block(w, ctr);
    for (k = 0; k < 16; k++) out[text.length + k] = sum[k] ^ s[k];
    return out;
  }

  /** The mark of a key for the X-Skmate-Key header, and a payload sealed with it for POST /send. */
  function mark(key) { return b64u(sha256(utf8("skmate-lan-v1:" + key)).subarray(0, 16)); }
  function seal(key, iv, json) {
    var k = hkdf(unb64u(key), new Uint8Array(0), utf8("skmate-lan-v1"), 32);
    return { v: 1, iv: b64u(iv), data: b64u(gcmSeal(k, iv, new Uint8Array(0), utf8(json))) };
  }
  return { sha256: sha256, hkdf: hkdf, gcmSeal: gcmSeal, mark: mark, seal: seal, utf8: utf8 };
})();
