/*
 * The page a phone opens on the TV itself, over the home Wi-Fi: no internet and no server of ours. Shared by the LG
 * service (main.js) and the Samsung trial package. Written for Node 0.10-20 (webOS 1-26), without dependencies.
 *
 * GET / the page, GET /ping, POST /send (X-Skmate-Key and a sealed box), POST /pin (six digits for a key, when the
 * address was typed by hand). It listens on the home address alone, answers only to that address as Host, takes one
 * playlist and closes. The box is not opened here: the key stays in the app and on the phone, this side knows only its mark.
 */
"use strict";
var http = require("http");
var os = require("os");

var PORTS = [8089, 8090, 8091, 8092, 0];
var LIFE_MS = 600000;
var MAX_BODY = 65536;
var PIN_TRIES = 5;
/** What was not asked for is still read up to this much, so that the phone hears "too big" and not a cut line. */
var MAX_DRAIN = 1048576;
var SOCKET_MS = 20000;
var MAX_SOCKETS = 32;
/** After the playlist came: long enough for the answer to leave. */
var LAST_WORD_MS = 400;

function privateV4(a) {
  var m = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(a || "");
  if (!m) return false;
  var x = +m[1], y = +m[2];
  if (x > 255 || y > 255 || +m[3] > 255 || +m[4] > 255) return false;
  return x === 10 || (x === 172 && y >= 16 && y <= 31) || (x === 192 && y === 168);
}

/** The TV's addresses in the home network, the likeliest first: a cable, then Wi-Fi; not Wi-Fi Direct, tunnels and bridges. */
function homeAddresses(ifaces) {
  var out = [], all = ifaces || os.networkInterfaces();
  Object.keys(all).forEach(function (name) {
    if (/^(lo|p2p|tun|tap|ppp|wg|docker|br-|veth|virbr|vEthernet)/i.test(name)) return;
    (all[name] || []).forEach(function (a) {
      if (a.internal || (a.family !== "IPv4" && a.family !== 4) || !privateV4(a.address)) return;
      out.push({ address: a.address, rank: /^(eth|en)/i.test(name) ? 0 : /^(wlan|wl|ath|ra)/i.test(name) ? 1 : 2 });
    });
  });
  out.sort(function (a, b) { return a.rank - b.rank; });
  return out.map(function (a) { return a.address; });
}

/** Equal strings, in a time that does not tell where they differ. */
function same(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a === "" || a.length !== b.length) return false;
  var d = 0;
  for (var i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

/**
 * Opens the page. [o]: address, page (its HTML), token (the mark of the QR's key), pin + pinToken + pinKey (all or none),
 * onSeen(), onBox({iv, data}, "qr" | "pin"), onClose(why); lifeMs and ports for tests.
 * [done](error) or [done](null, {address, port, close(why), here()}).
 */
function open(o, done) {
  var sockets = [], closed = false, used = false, tries = 0, pinGiven = false, seen = false, port = 0;
  var life = null, ports = (o.ports || PORTS).slice();
  var server = http.createServer(handle);

  function close(why) {
    if (closed) return;
    closed = true;
    clearTimeout(life);
    try { server.close(); } catch (e) { /* was not listening */ }
    sockets.slice().forEach(function (s) { s.destroy(); });
    if (o.onClose) o.onClose(why || "closed");
  }

  function say(res, status, body, type) {
    var text = typeof body === "string" ? body : JSON.stringify(body);
    res.writeHead(status, {
      "Content-Type": (type || "application/json") + "; charset=utf-8",
      "Content-Length": Buffer.byteLength(text),
      "Cache-Control": "no-store",
      "Connection": "close",
      "X-Content-Type-Options": "nosniff",
      "X-Frame-Options": "DENY",
      "Referrer-Policy": "no-referrer",
      "Content-Security-Policy": "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
    });
    res.end(text);
  }
  function no(req, res, status, error) {
    var left = MAX_DRAIN;
    req.on("data", function (c) { left -= c.length; if (left < 0) req.socket.destroy(); });
    req.resume();
    say(res, status, { ok: false, error: error });
  }

  /** The JSON of a request, at most [max] bytes. */
  function body(req, res, max, then) {
    if (+req.headers["content-length"] > max) { no(req, res, 413, "big"); return; }
    var parts = [], size = 0, over = false;
    req.on("data", function (c) {
      size += c.length;
      if (over) { if (size > MAX_DRAIN) req.socket.destroy(); return; }
      if (size > max) { over = true; parts = []; say(res, 413, { ok: false, error: "big" }); return; }
      parts.push(c);
    });
    req.on("end", function () {
      if (over) return;
      var v = null;
      try { v = JSON.parse(Buffer.concat(parts).toString("utf8")); } catch (e) { /* not JSON */ }
      if (!v || typeof v !== "object") { say(res, 400, { ok: false, error: "bad" }); return; }
      then(v);
    });
  }

  function send(req, res) {
    var mark = req.headers["x-skmate-key"];
    var by = same(mark, o.token) ? "qr" : pinGiven && same(mark, o.pinToken) ? "pin" : "";
    if (!by) { no(req, res, 403, "key"); return; }
    if (used) { no(req, res, 410, "over"); return; }
    body(req, res, MAX_BODY, function (v) {
      if (v.v !== 1 || typeof v.iv !== "string" || typeof v.data !== "string" || !/^[A-Za-z0-9_-]{16}$/.test(v.iv) || !/^[A-Za-z0-9_-]{22,}$/.test(v.data)) { say(res, 400, { ok: false, error: "bad" }); return; }
      if (used || closed) { say(res, 410, { ok: false, error: "over" }); return; }
      used = true;
      say(res, 200, { ok: true });
      o.onBox({ iv: v.iv, data: v.data }, by);
      setTimeout(function () { close("used"); }, LAST_WORD_MS);
    });
  }

  function pin(req, res) {
    if (!o.pin) { no(req, res, 404, "none"); return; }
    if (used) { no(req, res, 410, "over"); return; }
    if (tries >= PIN_TRIES) { no(req, res, 429, "locked"); return; }
    body(req, res, 256, function (v) {
      if (tries >= PIN_TRIES) { say(res, 429, { ok: false, error: "locked" }); return; }
      if (!same(v.pin, o.pin)) { tries++; say(res, 403, { ok: false, error: "pin", left: PIN_TRIES - tries }); return; }
      pinGiven = true;
      say(res, 200, { ok: true, key: o.pinKey });
    });
  }

  function handle(req, res) {
    var own = o.address + ":" + port, h = req.headers, path = String(req.url).split("?")[0];
    if (closed) { no(req, res, 410, "over"); return; }
    // Another site in the phone's browser, or a name that leads here (DNS rebinding), gets nothing.
    var from = String(req.socket.remoteAddress).replace(/^::ffff:/i, "");
    if (h.host !== own || (h.origin !== undefined && h.origin !== "http://" + own) || (from !== o.address && !privateV4(from))) { no(req, res, 403, "host"); return; }
    if (req.method === "GET" && path === "/") {
      if (!seen) { seen = true; if (o.onSeen) o.onSeen(); }
      say(res, 200, o.page, "text/html");
    } else if (req.method === "GET" && path === "/ping") say(res, 200, { app: "skmate", v: 1 });
    else if (path === "/send" || path === "/pin") {
      if (req.method !== "POST" || h["sec-fetch-site"] === "cross-site") no(req, res, 405, "method");
      else if (path === "/send") send(req, res);
      else pin(req, res);
    } else no(req, res, 404, "none");
  }

  server.maxConnections = MAX_SOCKETS;
  server.setTimeout(SOCKET_MS, function (s) { s.destroy(); });
  server.on("connection", function (s) {
    if (closed) { s.destroy(); return; }
    sockets.push(s);
    s.on("close", function () { var i = sockets.indexOf(s); if (i >= 0) sockets.splice(i, 1); });
  });
  server.on("clientError", function (e, s) { if (s && s.destroy) s.destroy(); });

  function next() {
    if (closed) return;
    if (ports.length === 0) { closed = true; done(new Error("no_port")); return; }
    server.listen(ports.shift(), o.address);
  }
  server.on("error", function (e) {
    if (port) { close("error"); return; }
    if (e && e.code === "EADDRNOTAVAIL") { closed = true; done(new Error("no_address")); return; }
    next();
  });
  server.on("listening", function () {
    if (closed) { try { server.close(); } catch (e) { /* gone */ } return; }
    port = server.address().port;
    life = setTimeout(function () { close("time"); }, Math.min(o.lifeMs || LIFE_MS, LIFE_MS));
    done(null, {
      address: o.address, port: port, close: close,
      /** Whether the TV still has the address in the QR (another Wi-Fi, a new lease). */
      here: function () { return module.exports.homeAddresses().indexOf(o.address) >= 0; }
    });
  });
  next();
}

module.exports = { open: open, homeAddresses: homeAddresses, privateV4: privateV4, LIFE_MS: LIFE_MS, MAX_BODY: MAX_BODY, PIN_TRIES: PIN_TRIES };
