/*
 * The Samsung service (SkMateIPTV.Service, only in the -wifi package): opens the page for a phone while the app shows its
 * QR. The page and its rules are the LG ones (webos/service/server.js); here is only the way the app speaks to it.
 * Samsung has no bus like LG's Luna, so it is a port on 127.0.0.1, which every page and app of the TV can reach.
 *
 * - The app picks the port and two random marks anew for every QR and hands them over in the launch request itself
 *   (tizen.application.launchAppControl), which goes through the system and is not heard by others. There is no port
 *   before such a request, and none after the window closes.
 * - Each question carries the app's mark in its body; without it the answer is a bare 403, with no CORS header.
 * - Each answer carries the service's mark: whatever else sits on that port cannot pass for the service.
 * - A web page (an http or https Origin) and any Host but 127.0.0.1:port are refused even with the mark.
 *
 * Written for the Node of Tizen 3 (4.4) and later, without dependencies; packed as one file (../qr.mjs).
 */
"use strict";
var http = require("http");
var lan = require("../../webos/service/server.js");
var html = require("./page.html");

/** The app asks every second; a closed, frozen or suspended one does not. */
var LEASE_MS = 15000;
/** Nothing to do for this long: the service ends itself. */
var IDLE_MS = 60000;
var MAX_ASK = 1024;
var SOCKET_MS = 5000;

var now = null; // the control port of the QR on the screen: { port, app, service, server, sockets, page, token, state, lease }
var idle = null;
var MARK = /^[A-Za-z0-9_-]{43}$/;

function text(v, size) { return typeof v === "string" && v.length === size && /^[A-Za-z0-9_-]+$/.test(v); }
/** Equal strings, in a time that does not tell where they differ. */
function same(a, b) {
  if (typeof a !== "string" || a.length !== b.length) return false;
  var d = 0;
  for (var i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}
function rest() {
  clearTimeout(idle);
  idle = setTimeout(function () { try { tizen.application.getCurrentApplication().exit(); } catch (e) { /* the system ends it */ } }, IDLE_MS); // eslint-disable-line no-undef
}

/** Whether the page's address is still the TV's; a set that does not say keeps the page. */
function here(page) { try { return page.here(); } catch (e) { return true; } }

/** Closes the control port and the phone's page. A page that has just taken a playlist closes by itself, its answer said. */
function drop(s) {
  clearTimeout(s.lease);
  if (now === s) { now = null; rest(); }
  try { s.server.close(); } catch (e) { /* was not listening */ }
  if (s.page && !s.state.box) s.page.close("left");
  s.sockets.slice().forEach(function (x) { x.destroy(); });
}
function renew(s) { clearTimeout(s.lease); s.lease = setTimeout(function () { drop(s); }, LEASE_MS); }

/** The first question with a new token opens the page; the same one asked again only hears how it goes. */
function open(s, o) {
  if (s.token === o.token) return;
  var token = s.token = o.token, state = s.state = { state: "wait" }, address = "";
  if (s.page) { s.page.close("replaced"); s.page = null; }
  try { address = lan.homeAddresses()[0] || ""; } catch (e) { /* the system does not say */ }
  if (!address) { state.state = "error"; state.why = "no_address"; return; }
  lan.open({
    address: address, page: html, token: o.token, pin: o.pin, pinToken: o.pinToken, pinKey: o.pinKey,
    onSeen: function () { state.seen = true; },
    onBox: function (box, by) { state.box = { by: by, iv: box.iv, data: box.data }; },
    onClose: function (why) { state.state = "closed"; state.why = why; }
  }, function (e, page) {
    if (e) { state.state = "error"; state.why = e.message; return; }
    if (now !== s || s.token !== token) { page.close("left"); return; }
    s.page = page;
    state.state = "open"; state.address = page.address; state.port = page.port;
  });
}

function control(s) {
  return function (req, res) {
    var h = req.headers, origin = h.origin, parts = [], size = 0;
    function no() {
      res.writeHead(403, { "Content-Length": 0, "Connection": "close" });
      res.end();
    }
    req.on("error", function () { /* cut */ });
    if (now !== s || req.method !== "POST" || req.url !== "/qr" || h.host !== "127.0.0.1:" + s.port || /^https?:/i.test(origin || "") || +h["content-length"] > MAX_ASK) { req.resume(); no(); return; }
    req.on("data", function (c) { size += c.length; if (size > MAX_ASK) req.socket.destroy(); else parts.push(c); });
    req.on("end", function () {
      var v = null;
      try { v = JSON.parse(Buffer.concat(parts).toString("utf8")); } catch (e) { /* not JSON */ }
      if (now !== s || !v || !same(v.mark, s.app)) { no(); return; }
      renew(s);
      var bye = v.ask === "close";
      if (v.ask === "open" && text(v.token, 22) && /^\d{6}$/.test(v.pin) && text(v.pinToken, 22) && text(v.pinKey, 43)) open(s, v);
      else if (!bye) { no(); return; }
      if (s.page && !bye && s.state.state === "open" && !here(s.page)) s.page.close("address");
      var out = JSON.stringify({ v: 1, mark: s.service, state: s.state });
      // The app's own page has no address of the web: its Origin is "null" or "file://".
      res.writeHead(200, { "Content-Type": "application/json", "Content-Length": Buffer.byteLength(out), "Access-Control-Allow-Origin": origin || "null", "Cache-Control": "no-store", "Connection": "close" });
      res.end(out, function () { if (bye) setTimeout(function () { drop(s); }, 50); });
    });
  };
}

/** What the app put into the launch request, or null: another app may launch this service too. */
function asked() {
  try {
    var me = tizen.application.getCurrentApplication(), r = me.getRequestedAppControl(); // eslint-disable-line no-undef
    var from = r.callerAppId, own = me.appInfo && me.appInfo.packageId;
    if (from && own && String(from).split(".")[0] !== own) return null;
    var data = r.appControl.data;
    for (var i = 0; i < data.length; i++) if (data[i].key === "skmate-qr") {
      var v = JSON.parse(data[i].value[0]);
      return v && v.v === 1 && v.port > 1023 && v.port < 65536 && v.port % 1 === 0 && MARK.test(v.app) && MARK.test(v.service) ? v : null;
    }
  } catch (e) { /* no request, or not ours */ }
  return null;
}

function request() {
  var v = asked();
  if (!v) { if (!now) rest(); return; }
  if (now && now.port === v.port && now.app === v.app) return;
  if (now) drop(now);
  clearTimeout(idle);
  var s = now = { port: v.port, app: v.app, service: v.service, server: null, sockets: [], page: null, token: "", state: { state: "wait" }, lease: null };
  s.server = http.createServer(control(s));
  s.server.maxConnections = 8;
  s.server.setTimeout(SOCKET_MS, function (x) { x.destroy(); });
  s.server.on("connection", function (x) {
    s.sockets.push(x);
    x.on("close", function () { var i = s.sockets.indexOf(x); if (i >= 0) s.sockets.splice(i, 1); });
  });
  s.server.on("clientError", function (e, x) { if (x && x.destroy) x.destroy(); });
  // The port is taken: silence. The app hears nothing with the right mark and asks again with another port.
  s.server.on("error", function () { drop(s); });
  s.server.listen(s.port, "127.0.0.1");
  renew(s);
}

// Some sets give the first request only to onStart, others to onRequest: the same one twice changes nothing.
module.exports.onStart = request;
module.exports.onRequest = request;
module.exports.onStop = module.exports.onExit = function () { if (now) drop(now); clearTimeout(idle); };
