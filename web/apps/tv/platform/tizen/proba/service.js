/*
 * The trial's service on a Samsung TV: the same page and server as on LG (webos/service/server.js), told what to do by
 * the trial's screen over 127.0.0.1. Written for the Node of Tizen 3 (4.4) and later, without dependencies.
 */
"use strict";
var http = require("http");
var fs = require("fs");
var path = require("path");
var lan = require("./server.js");

var CONTROL = 8099;
/** The screen asks for the state every second; a closed one does not, and the page for the phone closes. */
var LEASE_MS = 10000;
var control = null, page = null, lease = null, turn = 0;
var state = { node: process.version, addresses: [], address: "", port: 0, open: false, error: "", seen: false, box: null, by: "", closed: "" };

function shut(why) { clearTimeout(lease); if (page) { var p = page; page = null; p.close(why); } }
function renew() { clearTimeout(lease); lease = setTimeout(function () { shut("left"); }, LEASE_MS); }

function open(o) {
  var mine = ++turn;
  shut("replaced");
  state.addresses = lan.homeAddresses();
  state.address = state.addresses[0] || ""; state.port = 0; state.open = false; state.error = ""; state.seen = false; state.box = null; state.by = ""; state.closed = "";
  if (!state.address) { state.error = "no_address"; return; }
  lan.open({
    address: state.address, page: fs.readFileSync(path.join(__dirname, "page.html"), "utf8"),
    token: o.token, pin: o.pin, pinToken: o.pinToken, pinKey: o.pinKey,
    onSeen: function () { if (mine === turn) state.seen = true; },
    onBox: function (box, by) { if (mine === turn) { state.box = box; state.by = by; } },
    onClose: function (why) { if (mine === turn) { state.open = false; state.closed = why; } }
  }, function (e, p) {
    if (mine !== turn) { if (p) p.close("replaced"); return; }
    if (e) { state.error = e.message; return; }
    page = p; state.port = p.port; state.open = true;
    renew();
  });
}

module.exports.onStart = function () {
  if (control) return;
  control = http.createServer(function (req, res) {
    var text = "";
    var say = function () {
      var out = JSON.stringify(state);
      res.writeHead(200, { "Content-Type": "application/json", "Access-Control-Allow-Origin": "*", "Cache-Control": "no-store" });
      res.end(out);
    };
    if (req.headers.host !== "127.0.0.1:" + CONTROL) { res.writeHead(403); res.end(); return; }
    if (req.method === "GET") { renew(); say(); return; }
    req.on("data", function (c) { text += c; if (text.length > 4096) req.socket.destroy(); });
    req.on("end", function () {
      try { open(JSON.parse(text)); } catch (e) { state.error = String(e && e.message); }
      say();
    });
  });
  control.on("error", function (e) { console.log("control: " + e.message); });
  control.listen(CONTROL, "127.0.0.1");
};
module.exports.onRequest = function () { /* the screen speaks over 127.0.0.1 */ };
module.exports.onStop = module.exports.onExit = function () { shut("exit"); if (control) { control.close(); control = null; } };
