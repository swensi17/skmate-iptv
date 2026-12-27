/*
 * What the phone's page seals with, in plain JavaScript: a page opened over http has no crypto.subtle.
 * SHA-256 (FIPS 180-4), HMAC, HKDF (RFC 5869), AES-256 (FIPS 197), GCM (NIST SP 800-38D).
 * Checked by engine/tools/lan/check_seal.mjs against the published examples, the shared ones
 * (engine/core/src/test/resources/lan/test-vectors.json) and Node's own crypto. No ES6: old phones open this page too.
 */
var SkSeal = (function () {
  "use strict";

  function utf8(text) {
    var s = unescape(encodeURIComponent(text)), out = new Uint8Array(s.length);
    for (var i = 0; i < s.length; i++) out[i] = s.charCodeAt(i);
    return out;
  }

  function text(bytes) {
    var s = "";
    for (var i = 0; i < bytes.length; i += 8192) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
    return decodeURIComponent(escape(s));
  }

  function b64u(bytes) {
    var s = "";
    for (var i = 0; i < bytes.length; i += 8192) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
    return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  }

  function join() {
    var n = 0, i, at = 0;
    for (i = 0; i < arguments.length; i++) n += arguments[i].length;
    var out = new Uint8Array(n);
    for (i = 0; i < arguments.length; i++) { out.set(arguments[i], at); at += arguments[i].length; }
    return out;
  }

  // ---- SHA-256 ----

  var K = [], H0 = [];
  (function () {
    // The constants are the first 32 bits of the fractional parts of the roots of the first primes.
    function frac(x) { return ((x - Math.floor(x)) * 4294967296) | 0; }
    for (var n = 2, found = 0; found < 64; n++) {
      var prime = true;
      for (var d = 2; d * d <= n; d++) if (n % d === 0) { prime = false; break; }
      if (!prime) continue;
      if (found < 8) H0.push(frac(Math.sqrt(n)));
      K.push(frac(Math.pow(n, 1 / 3)));
      found++;
    }
  })();

  function sha256(data) {
    var len = data.length, size = ((len + 72) >> 6) << 6, m = new Uint8Array(size);
    m.set(data);
    m[len] = 128;
    var view = new DataView(m.buffer);
    view.setUint32(size - 8, Math.floor(len / 536870912));
    view.setUint32(size - 4, (len << 3) >>> 0);
    var h = H0.slice(), w = new Int32Array(64);
    for (var at = 0; at < size; at += 64) {
      var i, a = h[0], b = h[1], c = h[2], d = h[3], e = h[4], f = h[5], g = h[6], q = h[7];
      for (i = 0; i < 64; i++) {
        if (i < 16) w[i] = view.getInt32(at + i * 4);
        else {
          var x = w[i - 15], y = w[i - 2];
          w[i] = (w[i - 16] + w[i - 7] + ((x >>> 7 | x << 25) ^ (x >>> 18 | x << 14) ^ x >>> 3) +
            ((y >>> 17 | y << 15) ^ (y >>> 19 | y << 13) ^ y >>> 10)) | 0;
        }
        var t1 = (q + ((e >>> 6 | e << 26) ^ (e >>> 11 | e << 21) ^ (e >>> 25 | e << 7)) + ((e & f) ^ (~e & g)) + K[i] + w[i]) | 0;
        var t2 = (((a >>> 2 | a << 30) ^ (a >>> 13 | a << 19) ^ (a >>> 22 | a << 10)) + ((a & b) ^ (a & c) ^ (b & c))) | 0;
        q = g; g = f; f = e; e = (d + t1) | 0; d = c; c = b; b = a; a = (t1 + t2) | 0;
      }
      h[0] = (h[0] + a) | 0; h[1] = (h[1] + b) | 0; h[2] = (h[2] + c) | 0; h[3] = (h[3] + d) | 0;
      h[4] = (h[4] + e) | 0; h[5] = (h[5] + f) | 0; h[6] = (h[6] + g) | 0; h[7] = (h[7] + q) | 0;
    }
    var out = new Uint8Array(32), o = new DataView(out.buffer);
    for (var j = 0; j < 8; j++) o.setInt32(j * 4, h[j]);
    return out;
  }

  function hmac(key, data) {
    var k = new Uint8Array(64), i;
    k.set(key.length > 64 ? sha256(key) : key);
    for (i = 0; i < 64; i++) k[i] ^= 0x36;
    var inner = sha256(join(k, data));
    for (i = 0; i < 64; i++) k[i] ^= 0x36 ^ 0x5c;
    return sha256(join(k, inner));
  }

  /** HKDF-SHA-256 with no salt, one block: [size] up to 32 bytes. */
  function hkdf(secret, info, size) {
    var prk = hmac(new Uint8Array(32), secret);
    return hmac(prk, join(info, new Uint8Array([1]))).subarray(0, size);
  }

  // ---- AES-256 ----

  var SBOX = new Uint8Array(256), T0 = new Uint32Array(256), T1 = new Uint32Array(256), T2 = new Uint32Array(256), T3 = new Uint32Array(256);
  (function () {
    var p = 1, q = 1, i;
    do {
      p = (p ^ p << 1 ^ (p & 128 ? 0x11b : 0)) & 255;
      q ^= q << 1; q ^= q << 2; q ^= q << 4; q &= 255;
      if (q & 128) q ^= 9;
      SBOX[p] = (q ^ (q << 1 | q >>> 7) ^ (q << 2 | q >>> 6) ^ (q << 3 | q >>> 5) ^ (q << 4 | q >>> 4)) & 255 ^ 0x63;
    } while (p !== 1);
    SBOX[0] = 0x63;
    for (i = 0; i < 256; i++) {
      var s = SBOX[i], s2 = (s << 1 ^ (s & 128 ? 0x11b : 0)) & 255, t = (s2 << 24 | s << 16 | s << 8 | (s2 ^ s)) >>> 0;
      T0[i] = t; T1[i] = t >>> 8 | t << 24; T2[i] = t >>> 16 | t << 16; T3[i] = t >>> 24 | t << 8;
    }
  })();

  function sub(w) { return SBOX[w >>> 24] << 24 | SBOX[w >>> 16 & 255] << 16 | SBOX[w >>> 8 & 255] << 8 | SBOX[w & 255]; }

  /** The 60 round words of a 32-byte key. */
  function schedule(key) {
    var w = new Uint32Array(60), v = new DataView(key.buffer, key.byteOffset, 32), rcon = 1, i;
    for (i = 0; i < 8; i++) w[i] = v.getUint32(i * 4);
    for (; i < 60; i++) {
      var t = w[i - 1];
      if (i % 8 === 0) { t = sub(t << 8 | t >>> 24) ^ rcon << 24; rcon <<= 1; } else if (i % 8 === 4) t = sub(t);
      w[i] = w[i - 8] ^ t;
    }
    return w;
  }

  /** One block: [a] is four words in, [out] four words out. */
  function block(w, a0, a1, a2, a3, out) {
    var b0, b1, b2, i = 4;
    a0 ^= w[0]; a1 ^= w[1]; a2 ^= w[2]; a3 ^= w[3];
    for (; i < 56; i += 4) {
      b0 = T0[a0 >>> 24] ^ T1[a1 >>> 16 & 255] ^ T2[a2 >>> 8 & 255] ^ T3[a3 & 255] ^ w[i];
      b1 = T0[a1 >>> 24] ^ T1[a2 >>> 16 & 255] ^ T2[a3 >>> 8 & 255] ^ T3[a0 & 255] ^ w[i + 1];
      b2 = T0[a2 >>> 24] ^ T1[a3 >>> 16 & 255] ^ T2[a0 >>> 8 & 255] ^ T3[a1 & 255] ^ w[i + 2];
      a3 = T0[a3 >>> 24] ^ T1[a0 >>> 16 & 255] ^ T2[a1 >>> 8 & 255] ^ T3[a2 & 255] ^ w[i + 3];
      a0 = b0; a1 = b1; a2 = b2;
    }
    out[0] = (SBOX[a0 >>> 24] << 24 | SBOX[a1 >>> 16 & 255] << 16 | SBOX[a2 >>> 8 & 255] << 8 | SBOX[a3 & 255]) ^ w[56];
    out[1] = (SBOX[a1 >>> 24] << 24 | SBOX[a2 >>> 16 & 255] << 16 | SBOX[a3 >>> 8 & 255] << 8 | SBOX[a0 & 255]) ^ w[57];
    out[2] = (SBOX[a2 >>> 24] << 24 | SBOX[a3 >>> 16 & 255] << 16 | SBOX[a0 >>> 8 & 255] << 8 | SBOX[a1 & 255]) ^ w[58];
    out[3] = (SBOX[a3 >>> 24] << 24 | SBOX[a0 >>> 16 & 255] << 16 | SBOX[a1 >>> 8 & 255] << 8 | SBOX[a2 & 255]) ^ w[59];
  }

  // ---- GCM: a 12-byte nonce, no additional data, a 16-byte tag at the end ----

  function padded(data, at) {
    var v = 0;
    for (var i = 0; i < 4; i++) v = v << 8 | (at + i < data.length ? data[at + i] : 0);
    return v;
  }

  /** [data] through the counter mode, from counter 2. */
  function ctr(w, iv, data) {
    var n = new DataView(iv.buffer, iv.byteOffset, 12), n0 = n.getUint32(0), n1 = n.getUint32(4), n2 = n.getUint32(8);
    var out = new Uint8Array(data.length), pad = new Int32Array(4), count = 2;
    for (var at = 0; at < data.length; at += 16) {
      block(w, n0, n1, n2, count++, pad);
      for (var i = 0; i < 16 && at + i < data.length; i++) out[at + i] = data[at + i] ^ pad[i >> 2] >>> (24 - 8 * (i & 3));
    }
    return out;
  }

  /** The tag of the sealed bytes [box]. */
  function tag(w, iv, box) {
    var h = new Int32Array(4), i, j;
    block(w, 0, 0, 0, 0, h);
    // M[i] = i·H for a 4-bit i, the top bit first; R4 is what four shifts to the right bring back.
    var M = [], R4 = [];
    for (i = 0; i < 16; i++) M.push(new Int32Array(4));
    M[8].set(h);
    for (i = 4; i > 0; i >>= 1) {
      var p = M[i * 2], lost = p[3] & 1;
      M[i][3] = p[3] >>> 1 | p[2] << 31; M[i][2] = p[2] >>> 1 | p[1] << 31; M[i][1] = p[1] >>> 1 | p[0] << 31;
      M[i][0] = p[0] >>> 1 ^ (lost ? 0xe1000000 : 0);
    }
    for (i = 2; i < 16; i <<= 1) for (j = 1; j < i; j++) for (var k = 0; k < 4; k++) M[i + j][k] = M[i][k] ^ M[j][k];
    for (i = 0; i < 16; i++) {
      var r = i;
      for (j = 0; j < 4; j++) r = r & 1 ? r >>> 1 ^ 0xe1000000 : r >>> 1;
      R4.push(r);
    }
    var y0 = 0, y1 = 0, y2 = 0, y3 = 0;
    var mix = function (b0, b1, b2, b3) {
      var x = [y0 ^ b0, y1 ^ b1, y2 ^ b2, y3 ^ b3], z0 = 0, z1 = 0, z2 = 0, z3 = 0;
      for (var word = 3; word >= 0; word--) for (var s = 0; s < 32; s += 4) {
        var low = z3 & 15, m = M[x[word] >>> s & 15];
        z3 = (z3 >>> 4 | z2 << 28) ^ m[3]; z2 = (z2 >>> 4 | z1 << 28) ^ m[2]; z1 = (z1 >>> 4 | z0 << 28) ^ m[1];
        z0 = z0 >>> 4 ^ R4[low] ^ m[0];
      }
      y0 = z0; y1 = z1; y2 = z2; y3 = z3;
    };
    for (i = 0; i < box.length; i += 16) mix(padded(box, i), padded(box, i + 4), padded(box, i + 8), padded(box, i + 12));
    mix(0, 0, Math.floor(box.length / 536870912), box.length << 3);
    var n = new DataView(iv.buffer, iv.byteOffset, 12), e = new Int32Array(4), out = new Uint8Array(16), v = new DataView(out.buffer);
    block(w, n.getUint32(0), n.getUint32(4), n.getUint32(8), 1, e);
    v.setInt32(0, y0 ^ e[0]); v.setInt32(4, y1 ^ e[1]); v.setInt32(8, y2 ^ e[2]); v.setInt32(12, y3 ^ e[3]);
    return out;
  }

  function sealWith(raw, iv, plain) {
    var w = schedule(raw), box = ctr(w, iv, plain);
    return join(box, tag(w, iv, box));
  }

  function openWith(raw, iv, sealed) {
    if (sealed.length < 16) return null;
    var w = schedule(raw), box = sealed.subarray(0, sealed.length - 16), t = tag(w, iv, box), diff = 0;
    for (var i = 0; i < 16; i++) diff |= t[i] ^ sealed[box.length + i];
    return diff ? null : ctr(w, iv, box);
  }

  // ---- The protocol: zadanie "QR without a server", LanSeal.kt on the TV's side ----

  /** The AES key made from the key of the QR; [info] tells one use from another. */
  function cipherKey(key, info) { return hkdf(bytesOf(key), utf8(info), 32); }

  /** The bytes a base64url text stands for. */
  function bytesOf(text) {
    var out = [], held = 0, bits = 0;
    for (var i = 0; i < text.length; i++) {
      held = (held << 6 | "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".indexOf(text.charAt(i))) & 0xffff;
      bits += 6;
      if (bits >= 8) { bits -= 8; out.push(held >> bits & 255); }
    }
    return new Uint8Array(out);
  }

  return {
    utf8: utf8, text: text, b64u: b64u, join: join, sha256: sha256, hkdf: hkdf, sealWith: sealWith, openWith: openWith, cipherKey: cipherKey,
    /** What goes into X-Skmate-Key: it names the key and does not give it away. */
    id: function (key) { return b64u(sha256(utf8("skmate-lan-v1:" + key)).subarray(0, 16)); },
    iv: function () { var iv = new Uint8Array(12); crypto.getRandomValues(iv); return iv; }
  };
})();
