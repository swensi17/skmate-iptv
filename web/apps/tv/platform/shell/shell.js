/*
 * SkMate IPTV for LG and Samsung: the shell installed on the TV (2.7.1). It changes only when this mechanism does.
 *
 * The app runs from the package's own address, where the viewer's data lives (playlists, favourites, the guide in
 * IndexedDB), so a new release is never opened from the web site: its files are fetched once, checked (size and
 * SHA-256 against update.json), kept in IndexedDB and run here, under the same address.
 *
 * - Start: the newest build kept here, else the one before it, else the build inside the package. No network is waited
 *   for. A store that reads slowly is waited for while it goes on, and takes nothing away when it does not: the next
 *   start tries the same build again. Files found missing or a build that does not start are fetched and checked anew.
 * - Later, quietly: update.json is read; a newer build this shell can run is fetched, checked and kept as the next
 *   start's candidate. Never in the middle of watching.
 * - At most two builds are kept (the one running and the one before it); "Updated to X.Y.Z" is told once, by the app.
 *
 * Written for the oldest TVs (webOS 4 = Chromium 53): no async functions, no crypto.subtle (not on file://).
 *
 * One package for every TV (2.7.5): it carries the light build too (old/, ES5, CSS without variables). An engine
 * without CSS variables (Samsung Tizen 2.4/3.0, LG webOS 1-3) starts that one and follows its own signed
 * update-old.json, with its own state; there fetch, Response and URL may be missing, so XMLHttpRequest, FileReader and
 * a link element stand in, and Promise comes with the light build's polyfills, loaded before anything else.
 */
(function (root) {
  "use strict";
  var SHELL = 1;
  var STATE = "skmate.ota.v1";
  var DB = "skmate-ota";
  var HOLD_MS = 20000;
  var CHECK_AFTER_MS = 8000;
  /** A store that says nothing for this long is given up for this start; while files keep coming it is waited for. */
  var SILENCE_MS = 30000;
  /** The same for the build before, when the first one's reading stopped. */
  var NEXT_SILENCE_MS = 10000;
  /** The longest wait in all. */
  var READ_MAX_MS = 120000;
  /** Starts of a new build cut off before it held (no word from the page: a crash, the power); then every second start is the build before it. */
  var TRIES = 4;
  /** Starts in a row that ended while the build was still being read; then one start goes without it. */
  var READS = 4;
  /** Failed starts after which the files are fetched and checked anew, and after which the build itself is to blame. */
  var STRIKES = 2, GIVE_UP = 4;
  /** An address that says nothing (a network that drops the request) gives way to the next one. */
  var MANIFEST_MS = 15000;
  var FILE_MS = 300000;
  /**
   * A file whose bytes stopped coming for this long: a connection that opens and goes silent held every file for the
   * whole FILE_MS, longer than the app is open, and no update ever came (webOS 26, #4636). While bytes come it is waited for.
   */
  var SILENT_MS = 30000;
  /** The files a start did without are taken in hand this long after it. */
  var LATER_MS = 4000;
  /** No answer (a TV just switched on has no network yet) or a broken fetch: looked again after these. */
  var AGAIN_MS = [60000, 300000, 900000];
  // Plain HTTP last: LG webOS 3-4 (2017-2018) knows none of Let's Encrypt's roots, and both sites are certified by it
  // (an LG 50UK6300, webOS 4.3). The manifest is signed and every file checked by its SHA-256 either way.
  var SOURCES = ["https://skmate.uz/update.json", "https://swensi17.github.io/skmate-tv/update.json", "http://skmate.uz/update.json"];
  /** An engine too old for the full build (no CSS variables), or forced so for a test. */
  function oldEngine(r) {
    try { if (r.localStorage && r.localStorage.getItem("skmate.shell.old") === "1") return true; } catch (e) { /* none */ }
    var css = r.CSS;
    return !(css && css.supports && css.supports("--a", "0"));
  }
  var OLD = !!(root.__SKMATE_EMBEDDED_OLD__ && root.document && oldEngine(root));
  if (OLD) {
    STATE = "skmate.ota.old.v1";
    // A 2016 TV knows none of Let's Encrypt's roots: HTTPS fails there. Plain HTTP first; the manifest is signed and
    // every file checked by its SHA-256, so the way it travels adds nothing to trust.
    SOURCES = ["http://skmate.uz/update-old.json", "https://skmate.uz/update-old.json", "https://swensi17.github.io/skmate-tv/update-old.json"];
  }
  /**
   * The author's Ed25519 key: update.json is { payload, sig } and only a payload signed by its private half (kept
   * offline by the author, never in git) is ever downloaded or run. A site or domain taken over cannot push code.
   */
  var PUBLIC_KEY = "wH/bZZAXVNmtBjdxZbse/jcicgr9Djc071sEZDLOCyY=";

  function b64(s) { var bin = atob(s); var out = new Uint8Array(bin.length); for (var i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i); return out; }
  function utf8(s) {
    if (typeof TextEncoder === "function") return new TextEncoder().encode(s);
    var bin = unescape(encodeURIComponent(s)); var out = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }
  /** [rel] against [base] as a whole address; a link element does it where URL cannot. */
  function absUrl(rel, base) {
    try { return new URL(rel, base).href; } catch (e) { var a = root.document.createElement("a"); a.href = rel; return a.href; }
  }
  /** Where the package keeps the file [n] of its build [e]: what both builds have lies once, beside the full one (2). */
  function placeOf(e, n) { return (e.files[n] === 2 ? e.assets : e.path) + n; }
  /** A kept file's text. */
  function blobText(b) {
    if (typeof Response === "function") return new Response(b).text();
    return new Promise(function (ok, no) {
      var r = new FileReader();
      r.onload = function () { ok(String(r.result)); };
      r.onerror = function () { no(r.error); };
      r.readAsText(b);
    });
  }
  /** Whether a kept file is still what the manifest says. */
  function whole(b, sum) {
    return new Promise(function (ok) {
      var r = new FileReader();
      r.onload = function () { ok(sha256(r.result) === sum); };
      r.onerror = function () { ok(false); };
      r.readAsArrayBuffer(b);
    });
  }
  /** GET [url] as "json" or "buffer": null for an answer that is not 200, a rejection for no answer in time. */
  function httpGet(url, kind) {
    if (kind === "json") return inTime(ask(url, kind), MANIFEST_MS, "no answer");
    return typeof root.XMLHttpRequest === "function" ? bytes(url, SILENT_MS) : inTime(ask(url, kind), FILE_MS, "no answer");
  }
  /** A file's bytes, given up after [silent] ms without a new one. */
  function bytes(url, silent) {
    return new Promise(function (ok, no) {
      var x = new root.XMLHttpRequest(), t = 0;
      function heard() { clearTimeout(t); t = setTimeout(function () { no(new Error("no answer")); try { x.abort(); } catch (e) { /* ended */ } }, silent); }
      x.open("GET", url, true);
      x.responseType = "arraybuffer";
      x.onprogress = heard;
      x.onload = function () { clearTimeout(t); ok(x.status === 200 ? x.response : null); };
      x.onerror = function () { clearTimeout(t); no(new Error("network")); };
      heard();
      x.send();
    });
  }
  function ask(url, kind) {
    if (typeof fetch === "function") {
      return fetch(url, { cache: "no-store" }).then(function (r) {
        if (!r.ok) return null;
        return kind === "json" ? r.json() : r.arrayBuffer();
      });
    }
    return new Promise(function (ok, no) {
      var x = new XMLHttpRequest();
      x.open("GET", url, true);
      x.responseType = kind === "json" ? "text" : "arraybuffer";
      x.onload = function () {
        if (x.status !== 200) { ok(null); return; }
        try { ok(kind === "json" ? JSON.parse(x.responseText) : x.response); } catch (e) { no(e); }
      };
      x.onerror = function () { no(new Error("network")); };
      x.send();
    });
  }
  /** The manifest inside a signed update.json, or null when it is not signed by the author's key. */
  function opened(signed, nacl, key) {
    try {
      if (!signed || typeof signed.payload !== "string" || typeof signed.sig !== "string") return null;
      if (!nacl.sign.detached.verify(utf8(signed.payload), b64(signed.sig), b64(key || PUBLIC_KEY))) return null;
      return JSON.parse(signed.payload);
    } catch (e) { return null; }
  }

  // ---------- state ----------
  function readState(store) {
    try { var s = JSON.parse(store.getItem(STATE) || "null"); if (s && typeof s === "object") return s; } catch (e) { /* new */ }
    return { current: null, previous: null, candidate: null, tries: 0, bad: [] };
  }
  /**
   * A storage filled by the kept copies of playlists refused this record without a word: the new build was fetched at
   * every start and never run. The copies are downloaded again; the viewer's own keys are not touched.
   */
  function writeState(store, s) {
    var text = JSON.stringify(s);
    try { store.setItem(STATE, text); return; } catch (e) { /* full */ }
    try {
      var doomed = [];
      for (var i = 0; i < store.length; i++) { var k = store.key(i); if (k && k.indexOf("skmate.cache.") === 0) doomed.push(k); }
      doomed.forEach(function (x) { store.removeItem(x); });
      store.setItem(STATE, text);
    } catch (e) { /* storage off */ }
  }

  function copy(s) { var o = {}; for (var k in s) o[k] = s[k]; return o; }
  function is(b, build) { return !!b && b.build === build; }
  /** The record of an older shell or app: what it held against its builds was mostly a slow store ([fresh]: seen for the first time). */
  function tidy(s, fresh) {
    var o = copy(s);
    if (!o.bad || !o.bad.slice || fresh) o.bad = [];
    if (typeof o.tries !== "number" || fresh) o.tries = 0;
    if (fresh) { delete o.missed; delete o.failed; }
    if (o.candidate && o.current && o.candidate.build <= o.current.build) {
      if (o.candidate.build < o.current.build && (!o.previous || o.previous.build === o.current.build)) o.previous = o.candidate;
      o.candidate = null; o.tries = 0;
    }
    return o;
  }
  /** The kept builds newer than the package's [own], in the order they are tried: the candidate, the one in use, the one before it. */
  function order(s, own) {
    var out = [];
    function add(b, trial) {
      if (!b || b.build <= own || s.bad.indexOf(b.build) >= 0 || is(s.broken, b.build)) return;
      if (!out.some(function (x) { return x.build.build === b.build; })) out.push({ build: b, trial: trial });
    }
    if (s.tries < TRIES) add(s.candidate, true);
    add(s.current, false);
    add(s.previous, false);
    return out;
  }
  /** The candidate held: it is the one in use, the one before it stays as the way back, the rest can go. */
  function promote(s) {
    if (!s.candidate) return s;
    var before = s.current && !is(s.broken, s.current.build) ? s.current : s.previous;
    return { current: s.candidate, previous: before, candidate: null, tries: 0, bad: s.bad, told: false };
  }
  /** The kept files of a build are not whole: it keeps its place, is not started, and is fetched anew. */
  function broke(s, build) { var o = copy(s); o.broken = { build: build }; return o; }
  /** A build's start failed: tried again, then its files are checked and fetched anew, and only then is it given up. */
  function strike(s, build) {
    var n = is(s.failed, build) ? s.failed.n + 1 : 1;
    if (n >= GIVE_UP) return fail(s, build);
    var o = n === STRIKES ? broke(s, build) : copy(s);
    o.failed = { build: build, n: n };
    return o;
  }
  /** A build is given up: never again; the next start takes the one before it. */
  function fail(s, build) {
    var bad = s.bad.slice(-9);
    if (bad.indexOf(build) < 0) bad.push(build);
    var n = { current: s.current, previous: s.previous, candidate: s.candidate, tries: 0, bad: bad };
    if (is(n.candidate, build)) n.candidate = null;
    if (is(n.current, build)) { n.current = n.previous; n.previous = null; }
    if (is(n.previous, build)) n.previous = null;
    return n;
  }
  /** The files of [m] are all here and checked: the next start's candidate, or the one in use whole again. */
  function fetched(s, m) {
    var o = copy(s);
    if (is(o.broken, m.build)) delete o.broken;
    if (is(o.current, m.build)) return o;
    o.candidate = { build: m.build, version: m.version };
    o.tries = 0;
    return o;
  }
  /** Whether [m] (an update.json) is newer than what runs and is meant for this shell. */
  function wanted(m, s, running) {
    if (!m || typeof m.build !== "number" || !m.files || !m.entry || !m.polyfills) return false;
    if ((m.minShell || 1) > SHELL) return false;
    if ((m.line === "old") !== OLD) return false; // a build of the other line (signed too) is never taken
    if (s.bad.indexOf(m.build) >= 0) return false;
    if (is(s.broken, m.build)) return m.build > (running || 0); // its files are to be fetched anew
    if (s.candidate && s.candidate.build >= m.build) return false;
    if (s.current && s.current.build >= m.build) return false;
    return m.build > (running || 0);
  }

  // ---------- SHA-256 (no crypto.subtle on file:// in old TVs) ----------
  var K = [0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2];
  function sha256(buf) {
    var bytes = new Uint8Array(buf);
    var len = bytes.length;
    var words = ((len + 9 + 63) >> 6) << 4;
    var w = new Uint32Array(words);
    for (var i = 0; i < len; i++) w[i >> 2] |= bytes[i] << (24 - (i % 4) * 8);
    w[len >> 2] |= 0x80 << (24 - (len % 4) * 8);
    w[words - 1] = len * 8;
    w[words - 2] = Math.floor(len / 0x20000000);
    var h = [0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19];
    var m = new Uint32Array(64);
    for (var off = 0; off < words; off += 16) {
      for (var t = 0; t < 16; t++) m[t] = w[off + t];
      for (t = 16; t < 64; t++) {
        var x = m[t - 15], y = m[t - 2];
        var s0 = ((x >>> 7) | (x << 25)) ^ ((x >>> 18) | (x << 14)) ^ (x >>> 3);
        var s1 = ((y >>> 17) | (y << 15)) ^ ((y >>> 19) | (y << 13)) ^ (y >>> 10);
        m[t] = (m[t - 16] + s0 + m[t - 7] + s1) | 0;
      }
      var a = h[0], b = h[1], c = h[2], d = h[3], e = h[4], f = h[5], g = h[6], k = h[7];
      for (t = 0; t < 64; t++) {
        var S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
        var ch = (e & f) ^ (~e & g);
        var t1 = (k + S1 + ch + K[t] + m[t]) | 0;
        var S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
        var maj = (a & b) ^ (a & c) ^ (b & c);
        var t2 = (S0 + maj) | 0;
        k = g; g = f; f = e; e = (d + t1) | 0; d = c; c = b; b = a; a = (t1 + t2) | 0;
      }
      h[0] = (h[0] + a) | 0; h[1] = (h[1] + b) | 0; h[2] = (h[2] + c) | 0; h[3] = (h[3] + d) | 0;
      h[4] = (h[4] + e) | 0; h[5] = (h[5] + f) | 0; h[6] = (h[6] + g) | 0; h[7] = (h[7] + k) | 0;
    }
    var out = "";
    for (i = 0; i < 8; i++) out += ("00000000" + (h[i] >>> 0).toString(16)).slice(-8);
    return out;
  }

  /**
   * The text of a stylesheet or script with every asset it names by file name pointed at [urls] (the kept copies):
   * "./assets/name", "assets/name" and a bare "name" inside url() or quotes.
   */
  function rewrite(text, urls) {
    return text.replace(/(["'(])((?:\.\/|\.\.\/)?(?:assets\/)?)([\w.-]+\.(?:woff2?|ttf|otf|png|jpe?g|svg|webp|gif|css|json))(?=["')?#])/g,
      function (all, open, prefix, name) { return urls[name] ? open + urls[name] : all; });
  }

  // ---------- IndexedDB ----------
  function db() {
    return new Promise(function (ok, no) {
      var r = root.indexedDB.open(DB, 1);
      r.onupgradeneeded = function () { r.result.createObjectStore("files"); };
      r.onsuccess = function () { ok(r.result); };
      r.onerror = function () { no(r.error); };
    });
  }
  function tx(d, mode, fn) {
    return new Promise(function (ok, no) {
      var t = d.transaction("files", mode);
      var out = fn(t.objectStore("files"));
      t.oncomplete = function () { ok(out ? out.result : undefined); }; // a file that is not there is undefined, never the request
      t.onerror = function () { no(t.error); };
      t.onabort = function () { no(t.error); };
    });
  }
  function getFile(d, key) { return tx(d, "readonly", function (s) { return s.get(key); }); }
  function putFiles(d, build, files) {
    return tx(d, "readwrite", function (s) { for (var n in files) s.put(files[n], build + "/" + n); });
  }
  /** Those of [files] not in the store yet: writing them all over again asked a small storage for the room of two builds. */
  function unkept(files, stored) {
    var o = {};
    for (var n in files) if (!stored[n]) o[n] = files[n];
    return o;
  }
  /** Removes every kept file but those of [keep] (builds). */
  function prune(d, keep) {
    return tx(d, "readwrite", function (s) {
      var c = s.openCursor();
      c.onsuccess = function () {
        var cur = c.result;
        if (!cur) return;
        if (keep.indexOf(Number(String(cur.key).split("/")[0])) < 0) cur.delete();
        cur.continue();
      };
    });
  }

  /**
   * [put] the new build's files; a TV whose storage is full refuses them, so then every kept build but the one running
   * is let go ([drop]) and they are put once more. Resolves true when room had to be made that way.
   */
  function withRoom(put, drop) {
    return put().then(function () { return false; }, function () { return drop().then(put).then(function () { return true; }); });
  }

  // ---------- starting a build ----------
  function addScript(src) {
    return new Promise(function (ok, no) {
      var s = document.createElement("script");
      s.src = src; s.onload = function () { ok(); }; s.onerror = function () { no(new Error("script " + src)); };
      document.body.appendChild(s);
    });
  }
  function addCss(href) {
    var l = document.createElement("link"); l.rel = "stylesheet"; l.href = href; document.head.appendChild(l);
  }
  /**
   * Starts a build from [m] (its manifest); [urlOf](name) gives each file's address. A script [urlOf] has none for yet is
   * asked of [late](name) when the app first wants it.
   */
  function start(m, urlOf, late) {
    (m.css || []).forEach(function (n) { addCss(urlOf(n)); });
    return addScript(urlOf(m.polyfills)).then(function () {
      var System = root.System;
      var proto = System.constructor.prototype;
      var resolve = proto.resolve;
      var context = proto.createContext;
      var instantiate = proto.instantiate;
      var nameOf = {}, lateOf = {};
      for (var n in m.files) {
        var u0 = urlOf(n);
        if (u0) nameOf[u0] = n; else if (late) lateOf[absUrl(m.path + n, root.location.href)] = n;
      }
      // A kept copy lives at a blob: address, which cannot be the base of new URL(...). Its import.meta.url is the
      // address the file would have in the package; what it names was written in as kept copies already.
      proto.createContext = function (url) {
        var c = context.call(this, url);
        if (nameOf[url] && (m.assets || /^blob:/.test(url))) c.url = absUrl((m.assets || m.path) + nameOf[url], root.location.href);
        return c;
      };
      if (late) proto.instantiate = function (url, parent, meta) {
        var loader = this;
        return lateOf[url] ? late(lateOf[url]).then(function (u) { return instantiate.call(loader, u, parent, meta); }) : instantiate.call(loader, url, parent, meta);
      };
      // Chunks ask for each other by "./assets/name": answered with the kept copy of that name.
      proto.resolve = function (id, parent) {
        var name = String(id).split("/").pop().split("?")[0];
        if (!m.files[name]) return resolve.call(this, id, parent);
        return urlOf(name) || (late ? absUrl(m.path + name, root.location.href) : resolve.call(this, id, parent));
      };
      return System.import(urlOf(m.entry));
    });
  }
  /** A script: the scripts the app asks for later are named .chunk (vite.config.ts lazyChunks). */
  var SCRIPT = /\.(js|chunk)$/;
  /** What a start does not need: the languages, the players, the settings. Read when the app asks for it. */
  function isLate(m, n) { return SCRIPT.test(n) && n !== m.entry && n !== m.polyfills; }
  /** How many files of [build] are kept: a missing one is found out without reading any. */
  function keptCount(d, build) {
    return tx(d, "readonly", function (s) { return s.count(root.IDBKeyRange.bound(build + "/", build + "0", false, true)); });
  }
  /**
   * The kept files of [build] as blob addresses, stylesheets and scripts pointed at their kept assets: { urls, late, hold }.
   * Every start read and rewrote all 39 files, 24 languages and three players among them, so a start after an update was
   * slower than the package's own (#5512).
   */
  function blobsOf(d, m, beat) {
    var names = Object.keys(m.files);
    var urls = {}, asked = {}, held = {};
    var plain = names.filter(function (n) { return !SCRIPT.test(n) && !/\.css$/.test(n); });
    var styles = names.filter(function (n) { return /\.css$/.test(n); });
    var scripts = names.filter(function (n) { return SCRIPT.test(n) && !isLate(m, n); });
    var later = names.filter(function (n) { return isLate(m, n); });
    function file(n) { return getFile(d, m.build + "/" + n).then(function (b) { if (!b) throw new Error("missing " + n); return b; }); }
    function asText(n, b) {
      return blobText(b).then(function (text) {
        return URL.createObjectURL(new Blob([rewrite(text, urls)], { type: /\.css$/.test(n) ? "text/css" : "text/javascript" }));
      });
    }
    function texts(list) {
      return Promise.all(list.map(function (n) { return file(n).then(function (b) { return asText(n, b); }).then(function (u) { beat(); urls[n] = u; }); }));
    }
    function late(n) {
      if (!asked[n]) asked[n] = (held[n] ? Promise.resolve(held[n]) : file(n)).then(function (b) { return asText(n, b); })
        .then(null, function (e) { delete asked[n]; throw e; });
      return asked[n];
    }
    /** The files read later, taken in hand (not read) one by one: they stay whatever is swept from the store meanwhile. */
    function hold(i) {
      var n = later[i || 0];
      if (n) file(n).then(function (b) { held[n] = b; }).then(null, function () { /* late() tells */ }).then(function () { setTimeout(function () { hold((i || 0) + 1); }, 60); });
    }
    // Pictures and fonts first, then the stylesheets that name them, then the scripts that name both. Scripts name
    // other scripts through System.resolve (see start), never written in.
    return keptCount(d, m.build).then(function (n) {
      beat();
      if (n < names.length + 1) throw new Error("missing files"); // and @manifest
      return Promise.all(plain.map(function (p) {
        return file(p).then(function (b) {
          beat();
          // Kept without a type: an svg from an untyped blob draws nothing (avatars), so name it.
          urls[p] = URL.createObjectURL(/\.svg$/.test(p) && b.type !== "image/svg+xml" ? new Blob([b], { type: "image/svg+xml" }) : b);
        });
      }));
    }).then(function () { return texts(styles); }).then(function () { return texts(scripts); }).then(function () { return { urls: urls, late: late, hold: hold }; });
  }

  // ---------- fetching an update ----------
  /** The first of [urls] that answers: { json, at } (its place), or null. */
  function getJson(urls, i) {
    i = i || 0;
    if (i >= urls.length) return Promise.resolve(null);
    return httpGet(urls[i] + "?t=" + Date.now(), "json")
      .catch(function () { return null; })
      .then(function (m) { return m ? { json: m, at: i } : getJson(urls, i + 1); });
  }
  /** [kept](name) gives a file already fetched by an earlier start, [keep](name, blob) stores one at once: a slow line cut off by closing the app goes on from where it was. */
  function download(m, base, kept, keep) {
    var files = {};
    var names = Object.keys(m.files);
    var at = 0;
    function next() {
      if (at >= names.length) return Promise.resolve(files);
      var n = names[at++];
      var want = m.files[n];
      return kept(n).catch(function () { return null; }).then(function (had) {
        if (had && had.size === want.size) { files[n] = had; return next(); }
        return httpGet(base + m.path + n, "buffer").then(function (buf) {
          if (!buf) throw new Error("http " + n);
          if (buf.byteLength !== want.size || sha256(buf) !== want.sha256) throw new Error("check " + n);
          files[n] = new Blob([buf]);
          return keep(n, files[n]).catch(function () { /* no room yet: all of it is put again at the end */ }).then(next);
        });
      });
    }
    return next();
  }

  // ---------- boot ----------
  /** [p], or a failure after [ms]. */
  function inTime(p, ms, what) {
    return new Promise(function (ok, no) {
      var t = setTimeout(function () { no(new Error(what || "no answer")); }, ms);
      p.then(function (v) { clearTimeout(t); ok(v); }, function (e) { clearTimeout(t); no(e); });
    });
  }
  /**
   * [job](beat), given up (e.slow) after [silence] ms without a beat or [max] in all. A store can say nothing at all, no
   * success and no error (a TV whose storage is full), and must not hold the start for ever; one that is only slow is
   * no reason to start an older version.
   */
  function patient(job, silence, max) {
    return new Promise(function (ok, no) {
      var t = 0;
      function late() { clearTimeout(t); clearTimeout(all); var e = new Error("store silent"); e.slow = true; no(e); }
      function beat() { clearTimeout(t); t = setTimeout(late, silence); }
      var all = setTimeout(late, max);
      beat();
      job(beat).then(function (v) { clearTimeout(t); clearTimeout(all); ok(v); }, function (e) { clearTimeout(t); clearTimeout(all); no(e); });
    });
  }
  /** A slow store: the name on the empty screen, so that the wait does not look like a hang. Returns what takes it away. */
  function waiting() {
    var box = null;
    var t = setTimeout(function () {
      box = root.document.createElement("div");
      box.setAttribute("style", "position:fixed;left:0;top:45%;width:100%;text-align:center;color:#9aa0a6;font:32px sans-serif");
      box.textContent = "SkMate IPTV\u2026";
      root.document.body.appendChild(box);
    }, 5000);
    return function () { clearTimeout(t); if (box) { root.document.body.removeChild(box); box = null; } };
  }
  /**
   * A build whose script runs but draws nothing ends its start like a good one: it was taken for good after HOLD_MS and
   * the screen stayed empty. [held] once something is drawn; [lost] once when nothing is for the third time.
   */
  function whenDrawn(drawn, held, lost, ms) {
    var n = 0;
    function look() {
      if (drawn()) { held(); return; }
      if (++n === 3) lost();
      setTimeout(look, ms);
    }
    setTimeout(look, ms);
  }
  function boot() {
    var store = root.localStorage;
    var embedded = OLD ? root.__SKMATE_EMBEDDED_OLD__ : root.__SKMATE_EMBEDDED__;
    var fresh = false;
    try { fresh = store.getItem(STATE + ".keeps") !== "1"; } catch (e) { /* storage off */ }
    var s = tidy(readState(store), fresh);
    var running = embedded.build;
    /** The build being fetched now: its files are not swept away as leftovers. */
    var fetching = 0;
    var dbp = root.indexedDB ? db() : Promise.reject(new Error("no indexedDB"));
    /** The store answered at all: when not, no other build can be read either. */
    var open = false;
    dbp.then(function () { open = true; }, function () { /* told where it is used */ });

    function wrote(e) {
      try { store.setItem("skmate.ota.error", ((e.slow ? "slow " : "start ") + ((e && e.message) || e)).slice(0, 120)); } catch (x) { /* full */ }
      try { console.warn("skmate shell: kept build", e); } catch (x) { /* no console */ }
    }
    function run(m, urlOf, late) {
      running = m.build;
      var app = root.document.getElementById("app");
      if (app && app.firstChild) app.innerHTML = ""; // left by a build that failed half way
      armBlank();
      return start(m, urlOf, late);
    }
    function fromPackage() {
      return run(embedded, function (n) { return embedded.files[n] ? absUrl(placeOf(embedded, n), root.location.href) : null; });
    }
    /** The kept files of [build], read back: { m, urls }. */
    function readBack(build, silence) {
      return patient(function (beat) {
        return dbp.then(null, function (e) { var x = new Error("store " + ((e && e.name) || e)); x.slow = true; throw x; }).then(function (d) {
          beat();
          return getFile(d, build + "/@manifest").then(function (mb) {
            if (!mb) throw new Error("no manifest");
            return blobText(mb);
          }).then(function (t) {
            beat();
            var m = opened(JSON.parse(t), root.nacl);
            if (!m || m.build !== build || (m.line === "old") !== OLD) throw new Error("kept manifest not signed");
            return blobsOf(d, m, beat).then(function (k) { k.m = m; return k; });
          });
        });
      }, silence, READ_MAX_MS);
    }
    /** Starts the first of [list] that can be read and starts, else the package's own. */
    function startFirst(list, silence) {
      if (!list.length) return fromPackage();
      var one = list[0], build = one.build.build;
      s.reading = { build: build, n: is(s.reading, build) ? s.reading.n + 1 : 1 };
      writeState(store, s);
      return readBack(build, silence).then(function (k) {
        delete s.reading;
        if (one.trial) {
          s.tries += 1;
          // Told once by the app on this start: "Updated to X.Y.Z".
          if (s.tries === 1) { try { store.setItem("skmate.ota.updated", one.build.version); } catch (e) { /* full */ } }
        }
        writeState(store, s);
        return run(k.m, function (n) { return k.urls[n] || null; }, function (n) {
          return k.late(n).then(null, function (e) { s = broke(readState(store), build); writeState(store, s); wrote(e); throw e; });
        }).then(function (app) { setTimeout(k.hold, LATER_MS); return app; }).catch(function (e) {
          s = strike(s, build);
          wrote(e);
          throw e;
        });
      }, function (e) {
        delete s.reading;
        // Slow or shut: nothing is held against the build. Files missing or unreadable: fetched anew.
        if (!e.slow) s = broke(s, build);
        else silence = NEXT_SILENCE_MS;
        wrote(e);
        throw e;
      }).catch(function () { writeState(store, s); return startFirst(open ? list.slice(1) : [], silence); });
    }

    var list = order(s, embedded.build);
    if (s.candidate && s.tries >= TRIES) s.tries = TRIES - 1; // this start goes without it, the next one tries it again
    if (list.length && is(s.reading, list[0].build.build) && s.reading.n >= READS) { list.shift(); delete s.reading; }
    try { if (fresh) store.setItem(STATE + ".keeps", "1"); } catch (e) { /* full */ }
    if (fresh) writeState(store, s);
    var shown = waiting();
    var armed = armBlank;
    armBlank = function () { shown(); armed(); };

    /** The build on screen works: held for HOLD_MS, or closed by the viewer once drawn (a crash tells the page nothing). */
    function holds() {
      var now = readState(store), was = JSON.stringify(now);
      if (is(now.candidate, running)) now = promote(now);
      if (is(now.failed, running)) delete now.failed;
      if (JSON.stringify(now) !== was) writeState(store, now);
      s = now;
    }
    var up = false;
    function drawn() { var app = root.document.getElementById("app"); return !!(app && app.firstChild); }
    function closing() { if (up && drawn()) holds(); }
    root.document.addEventListener("visibilitychange", function () { if (root.document.hidden) closing(); });
    root.addEventListener("pagehide", closing);

    startFirst(list, SILENCE_MS).then(function () {
      up = true;
      whenDrawn(drawn, function () {
        holds();
        dbp.then(function (d) {
          var keep = [s.current && s.current.build, s.previous && s.previous.build, s.candidate && s.candidate.build, fetching, running].filter(Boolean);
          return prune(d, keep);
        }).catch(function () { /* nothing kept */ });
      }, function () {
        if (running === embedded.build) return;
        s = strike(readState(store), running);
        writeState(store, s);
        wrote(new Error("nothing drawn"));
      }, HOLD_MS);
      setTimeout(function () { check(running, 0); }, Number(store.getItem("skmate.ota.checkAfter")) || CHECK_AFTER_MS);
    }).catch(function (e) { note("start failed: " + ((e && (e.message || e)) || "?")); try { console.error("skmate shell: start failed", e); } catch (x) { /* no console */ } });

    function check(run, turn) {
      if (store.getItem("skmate.ota.off") === "1") return;
      function again() { if (turn < AGAIN_MS.length) setTimeout(function () { check(run, turn + 1); }, AGAIN_MS[turn]); }
      // A test or a mirror may name another address (never needed by viewers).
      var own = store.getItem("skmate.ota.source");
      var sources = own ? [own] : SOURCES;
      getJson(sources).then(function (got) {
        if (!got) { again(); return null; }
        var signed = got.json;
        var m = opened(signed, root.nacl);
        var s2 = readState(store);
        if (!wanted(m, s2, run)) return null;
        var anew = is(s2.broken, m.build);
        fetching = m.build;
        var stored = {};
        var kept = function (n) { return dbp.then(function (d) { return getFile(d, m.build + "/" + n); }).then(function (b) {
          if (!b || b.size !== m.files[n].size) return null;
          return (anew ? whole(b, m.files[n].sha256) : Promise.resolve(true)).then(function (good) { if (good) stored[n] = 1; return good ? b : null; });
        }); };
        var keep = function (n, b) { var one = {}; one[n] = b; return dbp.then(function (d) { return putFiles(d, m.build, one); }).then(function () { stored[n] = 1; }); };
        // The files from each source in turn, first the one that answered: another may hang for minutes at every file.
        var bases = sources.slice(got.at).concat(sources.slice(0, got.at)).map(function (u) { return u.replace(/update(-old)?\.json(\?.*)?$/, ""); });
        var from = function (k) { return download(m, bases[k], kept, keep).catch(function (e) { if (k + 1 >= bases.length) throw e; return from(k + 1); }); };
        return from(0).then(function (files) {
          files["@manifest"] = new Blob([JSON.stringify(signed)]);
          return dbp.then(function (d) {
            // The build in use stays whatever the room: with it gone and the new one refused only the package's would be left.
            var stays = s2.current ? s2.current.build : run;
            return withRoom(function () { return putFiles(d, m.build, unkept(files, stored)); }, function () { return prune(d, [run, stays, m.build]); }).then(function (dropped) {
              var s3 = fetched(readState(store), m);
              if (dropped && s3.previous && s3.previous.build !== run && s3.previous.build !== stays) s3.previous = null;
              try { store.removeItem("skmate.ota.error"); } catch (e) { /* none */ }
              writeState(store, s3);
            });
          });
        });
      }).catch(function (e) {
        // Tried again, at the latest at the next start; what stood in the way goes into the viewer's report (#3347).
        try { store.setItem("skmate.ota.error", String((e && (e.name + " " + e.message)) || e).slice(0, 120)); } catch (x) { /* full */ }
        if (!/quota/i.test(String(e && (e.name + " " + e.message)))) again();
      });
    }
  }

  root.__skmateShell = { SHELL: SHELL, OLD: OLD, oldEngine: oldEngine, opened: opened, KEEPS: 1, readState: readState, tidy: tidy, order: order, promote: promote, broke: broke, fetched: fetched, fail: fail, strike: strike, whenDrawn: whenDrawn, patient: patient, unkept: unkept, writeState: writeState, download: download, bytes: bytes, wanted: wanted, inTime: inTime, withRoom: withRoom, sha256: sha256, rewrite: rewrite, placeOf: placeOf, isLate: isLate };
  // On the light line Promise may be missing until its polyfills (core-js) are in: they are loaded first.
  /**
   * A TV where nothing gets drawn tells nothing about why (LG webOS 2.2: "a dark screen and that is all"). After
   * BLANK_MS from a build's start with the app still empty the screen says what failed and on what engine: a photo of it is the report.
   */
  var BLANK_MS = 20000;
  var errors = [];
  function note(text) { if (errors.length < 8) errors.push(String(text).slice(0, 220)); }
  function watchBlank() {
    if (root.addEventListener) {
      root.addEventListener("error", function (e) {
        var t = e && e.target;
        if (t && t.src) note("load failed: " + String(t.src).split("/").pop());
        else note((e && e.message) + " (" + String(e && e.filename).split("/").pop() + ":" + (e && e.lineno) + ")");
      }, true);
    }
  }
  var blank = 0;
  function armBlank() {
    clearTimeout(blank);
    blank = setTimeout(function () {
      var doc = root.document;
      var app = doc.getElementById("app");
      if (!app || app.firstChild) return;
      var embedded = (OLD ? root.__SKMATE_EMBEDDED_OLD__ : root.__SKMATE_EMBEDDED__) || {};
      var box = doc.createElement("pre");
      box.setAttribute("style", "position:fixed;left:0;top:0;right:0;bottom:0;margin:0;padding:60px;overflow:hidden;white-space:pre-wrap;word-wrap:break-word;background:#111;color:#fff;font:28px/1.4 sans-serif;z-index:2147483647");
      box.textContent = "SkMate IPTV не запустился. Сфотографируйте этот экран и пришлите в @skmatetv\n" +
        "SkMate IPTV did not start. Send a photo of this screen to @skmatetv\n\n" +
        embedded.version + " (" + embedded.build + (OLD ? ", light" : "") + ")\n" + (root.navigator && root.navigator.userAgent) + "\n\n" +
        (errors.length ? errors.join("\n") : "no error reported") +
        "\n\nSystem " + typeof root.System + ", Promise " + typeof root.Promise + ", storage " + typeof root.indexedDB;
      doc.body.appendChild(box);
    }, BLANK_MS);
  }

  function go() {
    watchBlank();
    if (typeof Promise !== "undefined") { boot(); return; }
    var e = root.__SKMATE_EMBEDDED_OLD__, sc = root.document.createElement("script");
    sc.src = placeOf(e, e.polyfills);
    sc.onload = function () { boot(); };
    root.document.body.appendChild(sc);
  }
  if (!root.__SKMATE_TEST__ && root.document) go();
})(typeof window !== "undefined" ? window : globalThis);
