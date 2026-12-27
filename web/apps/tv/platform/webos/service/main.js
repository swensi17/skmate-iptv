/*
 * The LG service (uz.skmate.iptv.service): opens the page for a phone when the app shows its QR and closes it with the
 * window. The app holds a subscription to "open"; its end (the window closed, the app closed or gone) closes the port,
 * and so does an app that has stopped saying "alive". Kept to what every webOS runs: Node 0.10-20, no dependencies.
 */
"use strict";
var fs = require("fs");
var path = require("path");
var Service = require("webos-service");
var server = require("./server");

var APP = "uz.skmate.iptv";
/** The app says "alive" every 15 s; a suspended or frozen one does not. */
var LEASE_MS = 45000;

var service = new Service(APP + ".service");
var now = null; // { token of the subscription, message, page, activity, lease }
var turn = 0;

/** Another app of the TV has no business here. A web app is named by its id; an unnamed caller is a developer's shell. */
function ours(m) { var s = String(m.sender || ""); return s === "" || s === APP || s.indexOf(APP + ".") === 0 || s.indexOf(APP + " ") === 0; }
function answer(m, o) { try { m.respond(o); } catch (e) { /* the app is gone */ } }
function refuse(m, why) { answer(m, { returnValue: false, errorCode: 1, errorText: why }); }

/** Without an activity of its own a service is stopped after five idle seconds. */
function hold(s) {
  service.activityManager.create("skmate-qr", function (activity) {
    if (now === s) s.activity = activity; else release(activity);
  });
}
function release(activity) { try { service.activityManager.complete(activity, function () { /* the service may sleep */ }); } catch (e) { /* none */ } }

function drop(s, why) {
  if (now !== s) return;
  now = null;
  clearTimeout(s.lease);
  if (s.page) s.page.close(why);
  if (s.activity) release(s.activity);
}
function renew(s) { clearTimeout(s.lease); s.lease = setTimeout(function () { drop(s, "left"); }, LEASE_MS); }

var B64 = /^[A-Za-z0-9_-]+$/;
function text(v, size) { return typeof v === "string" && v.length === size && B64.test(v); }

service.register("open", function (m) {
  var p = m.payload || {}, pin = p.pin !== undefined;
  if (!ours(m)) { refuse(m, "not_allowed"); return; }
  if (!m.isSubscription || p.v !== 1 || !text(p.token, 22) || (pin && (!/^\d{6}$/.test(p.pin) || !text(p.pinToken, 22) || !text(p.pinKey, 43)))) { refuse(m, "bad_request"); return; }
  if (now) drop(now, "replaced");
  var s = now = { id: m.uniqueToken, message: m, page: null, activity: null, lease: null, turn: ++turn };
  hold(s);
  renew(s);
  var address = server.homeAddresses()[0];
  if (!address) { drop(s, "no_address"); refuse(m, "no_address"); return; }
  fs.readFile(path.join(__dirname, "page.html"), "utf8", function (bad, html) {
    if (now !== s) return;
    if (bad) { drop(s, "error"); refuse(m, "no_page"); return; }
    server.open({
      address: address, page: html, token: p.token, pin: pin ? p.pin : null, pinToken: p.pinToken, pinKey: p.pinKey,
      onSeen: function () { answer(m, { state: "seen" }); },
      onBox: function (box, by) { answer(m, { state: "box", by: by, iv: box.iv, data: box.data }); },
      onClose: function (why) { answer(m, { state: "closed", why: why }); drop(s, why); }
    }, function (e, page) {
      if (e) { drop(s, "error"); refuse(m, e.message); return; }
      if (now !== s) { page.close("left"); return; }
      s.page = page;
      answer(m, { state: "open", v: 1, address: page.address, port: page.port });
    });
  });
}, function (m) { if (now && now.id === m.uniqueToken) drop(now, "left"); });

service.register("alive", function (m) {
  if (!ours(m)) { refuse(m, "not_allowed"); return; }
  if (now && now.page && !now.page.here()) drop(now, "address");
  if (now) renew(now);
  answer(m, { open: !!now });
});

service.register("close", function (m) {
  if (!ours(m)) { refuse(m, "not_allowed"); return; }
  if (now) drop(now, "closed");
  answer(m, {});
});
