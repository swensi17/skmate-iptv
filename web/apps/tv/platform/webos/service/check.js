/*
 * The checks of the LG service, a plain script so that they run on every Node the TVs have (0.12, 8, 12, 16, 20):
 * `node check.js`. The TV's own module webos-service is a stand-in here. Not packed (scripts/package-tv.mjs names its files).
 */
"use strict";
var assert = require("assert"), http = require("http"), net = require("net"), fs = require("fs"), path = require("path"), vm = require("vm"), os = require("os");
var Module = require("module");
var server = require("./server");

// ---- the phone's cryptography, as the page has it ----
var box = { Uint8Array: Uint8Array, Int32Array: Int32Array, DataView: DataView, ArrayBuffer: ArrayBuffer, Math: Math, unescape: unescape, encodeURIComponent: encodeURIComponent, String: String,
  btoa: function (s) { return new Buffer(s, "binary").toString("base64"); }, atob: function (s) { return new Buffer(s, "base64").toString("binary"); } };
vm.runInNewContext(fs.readFileSync(path.join(__dirname, "../../lan/crypto.js"), "utf8") + "\nthis.out = LanCrypto;", box);
var C = box.out;
var EX = JSON.parse(fs.readFileSync(path.join(__dirname, "../../lan/examples.json"), "utf8")).examples;
function hex(a) { var s = ""; for (var i = 0; i < a.length; i++) s += (a[i] + 256).toString(16).slice(1); return s; }
function un(h) { var o = new Uint8Array(h.length / 2); for (var i = 0; i < o.length; i++) o[i] = parseInt(h.substr(i * 2, 2), 16); return o; }
function unb(t) { var b = new Buffer(t.replace(/-/g, "+").replace(/_/g, "/"), "base64"), o = new Uint8Array(b.length); for (var i = 0; i < b.length; i++) o[i] = b[i]; return o; }

var tests = [], page = "<!doctype html>the page";
function test(name, f) { tests.push([name, f]); }
/** One request; [then](status, body, headers), status 0 when the line is cut or refused. */
function ask(port, method, url, headers, body, then) {
  var h = { Host: "127.0.0.1:" + port }, told = false;
  Object.keys(headers || {}).forEach(function (k) { h[k] = headers[k]; });
  if (body !== null && body !== undefined && h["Content-Length"] === undefined) h["Content-Length"] = Buffer.byteLength(body);
  function tell(a, b, c) { if (!told) { told = true; then(a, b, c); } }
  var r = http.request({ host: "127.0.0.1", port: port, method: method, path: url, headers: h, agent: false }, function (res) {
    var t = "";
    res.setEncoding("utf8");
    res.on("data", function (c) { t += c; });
    res.on("end", function () { tell(res.statusCode, t, res.headers); });
  });
  r.on("error", function () { tell(0, "", {}); });
  if (body) r.write(body);
  r.end();
}
var KEY = EX[0].key, MARK = EX[0].mark, PINKEY = EX[1].key, PINMARK = EX[1].mark, GOOD = JSON.stringify(EX[0].body);
/** The page on 127.0.0.1, which only a check may use as a home address. */
function open(o, then) {
  var log = { boxes: [], seen: 0, closed: [] };
  var all = { address: "127.0.0.1", ports: [0], page: page, token: MARK, pin: "123456", pinToken: PINMARK, pinKey: PINKEY,
    onSeen: function () { log.seen++; }, onBox: function (b, by) { log.boxes.push([by, b]); }, onClose: function (w) { log.closed.push(w); } };
  Object.keys(o).forEach(function (k) { all[k] = o[k]; });
  server.open(all, function (e, p) { then(e, p, log); });
}
/** Runs the steps one after another. */
function steps(list, done) { var i = 0; (function next() { var f = list[i++]; if (f) f(next); else done(); })(); }

test("the examples both sides agree on, and the published ones", function (done) {
  EX.forEach(function (x) {
    assert.strictEqual(C.mark(x.key), x.mark);
    assert.strictEqual(hex(C.hkdf(unb(x.key), new Uint8Array(0), C.utf8("skmate-lan-v1"), 32)), x.cipherKeyHex);
    assert.strictEqual(JSON.stringify(C.seal(x.key, unb(x.body.iv), x.json)), JSON.stringify(x.body));
  });
  assert.strictEqual(hex(C.sha256(C.utf8("abc"))), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"); // FIPS 180
  assert.strictEqual(hex(C.sha256(C.utf8("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"))), "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1");
  assert.strictEqual(hex(C.hkdf(un("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b"), un("000102030405060708090a0b0c"), un("f0f1f2f3f4f5f6f7f8f9"), 42)),
    "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"); // RFC 5869, case 1
  assert.strictEqual(hex(C.gcmSeal(un("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308"), un("cafebabefacedbaddecaf888"), un("feedfacedeadbeeffeedfacedeadbeefabaddad2"),
    un("d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a721c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39"))),
    "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662" + "76fc6ece0f4e1768cddf8853bb2d551b"); // the GCM specification, case 16
  done();
});

test("the page, the ping and nothing else", function (done) {
  open({}, function (e, p, log) {
    assert.ifError(e);
    steps([
      function (n) { ask(p.port, "GET", "/", {}, null, function (s, b, h) { assert.strictEqual(s, 200); assert.strictEqual(b, page); assert.ok(/default-src 'none'/.test(h["content-security-policy"])); assert.strictEqual(h["cache-control"], "no-store"); assert.strictEqual(log.seen, 1); n(); }); },
      function (n) { ask(p.port, "GET", "/ping", {}, null, function (s, b) { assert.strictEqual(b, '{"app":"skmate","v":1}'); n(); }); },
      function (n) { ask(p.port, "GET", "/../main.js", {}, null, function (s) { assert.strictEqual(s, 404); n(); }); },
      function (n) { ask(p.port, "GET", "/main.js", {}, null, function (s) { assert.strictEqual(s, 404); n(); }); },
      function (n) { ask(p.port, "GET", "/send", {}, null, function (s) { assert.strictEqual(s, 405); n(); }); },
      function (n) { p.close("closed"); n(); }
    ], done);
  });
});

test("another Host, another Origin, a wrong key", function (done) {
  open({}, function (e, p, log) {
    var mine = "http://127.0.0.1:" + p.port;
    function send(h, status) { return function (n) { ask(p.port, "POST", "/send", h, GOOD, function (s) { assert.strictEqual(s, status, JSON.stringify(h) + " " + s); n(); }); }; }
    steps([
      send({ "X-Skmate-Key": MARK, Host: "evil.example" }, 403),
      send({ "X-Skmate-Key": MARK, Host: "127.0.0.1" }, 403),
      send({ "X-Skmate-Key": MARK, Origin: "https://evil.example" }, 403),
      send({ "X-Skmate-Key": MARK, Origin: "null" }, 403),
      send({}, 403),
      send({ "X-Skmate-Key": PINMARK }, 403), // the PIN's key before the PIN was given
      send({ "X-Skmate-Key": MARK.slice(0, 21) + "A" }, 403),
      function (n) { assert.strictEqual(log.boxes.length, 0); n(); },
      send({ "X-Skmate-Key": MARK, Origin: mine }, 200),
      function (n) { assert.strictEqual(JSON.stringify(log.boxes), JSON.stringify([["qr", { iv: EX[0].body.iv, data: EX[0].body.data }]])); n(); }
    ], done);
  });
});

test("one playlist, a repeat is turned away and the port closes by itself", function (done) {
  open({}, function (e, p, log) {
    steps([
      function (n) { ask(p.port, "POST", "/send", { "X-Skmate-Key": MARK }, GOOD, function (s) { assert.strictEqual(s, 200); n(); }); },
      function (n) { ask(p.port, "POST", "/send", { "X-Skmate-Key": MARK }, GOOD, function (s) { assert.strictEqual(s, 410); n(); }); },
      function (n) { setTimeout(n, 700); },
      function (n) { ask(p.port, "GET", "/ping", {}, null, function (s) { assert.strictEqual(s, 0); assert.strictEqual(log.boxes.length, 1); assert.deepEqual(log.closed, ["used"]); n(); }); }
    ], done);
  });
});

test("too big and broken bodies", function (done) {
  open({}, function (e, p, log) {
    var h = { "X-Skmate-Key": MARK };
    steps([
      function (n) { ask(p.port, "POST", "/send", h, new Array(server.MAX_BODY + 2).join("x"), function (s) { assert.strictEqual(s, 413); n(); }); },
      function (n) { // no length told beforehand
        var s = net.connect(p.port, "127.0.0.1"), heard = "", bit = new Array(16385).join("x");
        s.setEncoding("utf8");
        s.on("data", function (c) { heard += c; });
        s.on("error", function () { /* cut */ });
        s.on("close", function () { assert.ok(/^HTTP\/1\.1 413 /.test(heard), heard.slice(0, 40)); n(); });
        s.write("POST /send HTTP/1.1\r\nHost: 127.0.0.1:" + p.port + "\r\nX-Skmate-Key: " + MARK + "\r\nTransfer-Encoding: chunked\r\n\r\n");
        for (var i = 0; i < 5; i++) s.write("4000\r\n" + bit + "\r\n");
      },
      function (n) { ask(p.port, "POST", "/send", h, "not json", function (s) { assert.strictEqual(s, 400); n(); }); },
      function (n) { ask(p.port, "POST", "/send", h, '{"v":2,"iv":"AAECAwQFBgcICQoL","data":"AAAAAAAAAAAAAAAAAAAAAAAA"}', function (s) { assert.strictEqual(s, 400); n(); }); },
      function (n) { ask(p.port, "POST", "/send", h, '{"v":1,"iv":"short","data":"AAAAAAAAAAAAAAAAAAAAAAAA"}', function (s) { assert.strictEqual(s, 400); n(); }); },
      function (n) { ask(p.port, "GET", "/ping", {}, null, function (s) { assert.strictEqual(s, 200); assert.strictEqual(log.boxes.length, 0); p.close("closed"); n(); }); }
    ], done);
  });
});

test("the PIN: five wrong ones lock it, the QR goes on", function (done) {
  open({}, function (e, p, log) {
    function pin(v, status, more) { return function (n) { ask(p.port, "POST", "/pin", {}, JSON.stringify({ pin: v }), function (s, b) { assert.strictEqual(s, status); if (more) more(JSON.parse(b)); n(); }); }; }
    steps([
      pin("000000", 403, function (a) { assert.strictEqual(a.left, 4); }), pin("1", 403), pin(123456, 403), pin("123457", 403), pin("999999", 403, function (a) { assert.strictEqual(a.left, 0); }),
      pin("123456", 429),
      function (n) { ask(p.port, "POST", "/send", { "X-Skmate-Key": MARK }, GOOD, function (s) { assert.strictEqual(s, 200); assert.strictEqual(log.boxes[0][0], "qr"); n(); }); }
    ], done);
  });
});

test("the right PIN gives a key of its own", function (done) {
  open({}, function (e, p, log) {
    steps([
      function (n) { ask(p.port, "POST", "/pin", {}, '{"pin":"123456"}', function (s, b) { assert.strictEqual(s, 200); assert.strictEqual(JSON.parse(b).key, PINKEY); n(); }); },
      function (n) { ask(p.port, "POST", "/send", { "X-Skmate-Key": PINMARK }, JSON.stringify(EX[1].body), function (s) { assert.strictEqual(s, 200); assert.strictEqual(log.boxes[0][0], "pin"); n(); }); }
    ], done);
  });
});

test("the time runs out, also for a phone that holds the line", function (done) {
  open({ lifeMs: 300 }, function (e, p, log) {
    var cut = false, s = net.connect(p.port, "127.0.0.1");
    s.on("close", function () { cut = true; });
    s.on("error", function () { /* cut */ });
    s.write("POST /send HTTP/1.1\r\nHost: 127.0.0.1:" + p.port + "\r\nX-Skmate-Key: " + MARK + "\r\nContent-Length: 500\r\n\r\n{");
    setTimeout(function () {
      assert.ok(cut); assert.deepEqual(log.closed, ["time"]);
      ask(p.port, "GET", "/ping", {}, null, function (st) { assert.strictEqual(st, 0); done(); });
    }, 600);
  });
});

test("a taken port gives way to the next, no port at all is said", function (done) {
  var busy = http.createServer().listen(0, "127.0.0.1", function () {
    var n = busy.address().port;
    open({ ports: [n, 0] }, function (e, p) {
      assert.ifError(e); assert.notStrictEqual(p.port, n); p.close("closed");
      open({ ports: [n] }, function (e2) { assert.strictEqual(e2.message, "no_port"); busy.close(); done(); });
    });
  });
});

test("the home address: a cable before Wi-Fi, no tunnels, no public one", function (done) {
  function v4(a) { return [{ family: "IPv4", internal: false, address: a }]; }
  assert.deepEqual(server.homeAddresses({ lo: [{ family: "IPv4", internal: true, address: "127.0.0.1" }], wlan0: v4("192.168.1.7"), "p2p-wlan0-0": v4("192.168.49.1"), eth0: [{ family: "IPv6", internal: false, address: "fe80::1" }, { family: 4, internal: false, address: "10.0.0.5" }], tun0: v4("10.8.0.2") }), ["10.0.0.5", "192.168.1.7"]);
  assert.deepEqual(server.homeAddresses({ eth0: v4("8.8.8.8"), wlan0: v4("169.254.3.3"), usb0: v4("172.32.0.1"), usb1: v4("100.64.0.1") }), []);
  done();
});

// ---- main.js with a stand-in for the TV's webos-service ----
var methods = {}, activities = 0;
function Service() { this.activityManager = { create: function (n, f) { activities++; f({ activityId: activities }); }, complete: function (a, f) { activities--; f({}); } }; }
Service.prototype.register = function (name, request, cancel) { methods[name] = { request: request, cancel: cancel }; };
var load = Module._load;
Module._load = function (name) { return name === "webos-service" ? Service : load.apply(this, arguments); };
var realHome = server.homeAddresses, tokens = 0;
function call(method, payload, sender, sub) {
  var m = { payload: payload, sender: sender === undefined ? "uz.skmate.iptv" : sender, isSubscription: !!sub, uniqueToken: "t" + (++tokens), said: [], respond: function (o) { this.said.push(JSON.parse(JSON.stringify(o))); } };
  methods[method].request(m);
  return m;
}
var ASK = { v: 1, token: MARK, pin: "123456", pinToken: PINMARK, pinKey: PINKEY };

test("the service: opens for the app, closes with its subscription, holds itself awake meanwhile", function (done) {
  server.homeAddresses = function () { return ["127.0.0.1"]; };
  var made = path.join(__dirname, "page.html"), had = fs.existsSync(made);
  if (!had) { fs.writeFileSync(made, page); process.on("exit", function () { fs.unlinkSync(made); }); }
  function finish() { server.homeAddresses = realHome; done(); }
  require("./main");
  assert.strictEqual(call("open", ASK, "com.other.app", true).said[0].errorText, "not_allowed");
  assert.strictEqual(call("open", ASK, "uz.skmate.iptvfake", true).said[0].errorText, "not_allowed");
  assert.strictEqual(call("open", ASK, undefined, false).said[0].errorText, "bad_request");
  assert.strictEqual(call("open", { v: 1, token: "x" }, undefined, true).said[0].errorText, "bad_request");
  assert.strictEqual(activities, 0);
  var m = call("open", ASK, "uz.skmate.iptv 1012", true), port = 0, second;
  steps([
    function (n) { setTimeout(n, 200); },
    function (n) { port = m.said[0].port; assert.strictEqual(m.said[0].state, "open"); assert.strictEqual(m.said[0].address, "127.0.0.1"); assert.strictEqual(activities, 1); assert.strictEqual(call("alive", {}).said[0].open, true); n(); },
    function (n) { ask(port, "GET", "/", {}, null, function (s) { assert.strictEqual(s, 200); assert.strictEqual(m.said[1].state, "seen"); n(); }); },
    function (n) { methods.open.cancel(m); assert.strictEqual(activities, 0); setTimeout(n, 100); }, // the window or the app is gone
    function (n) { ask(port, "GET", "/ping", {}, null, function (s) { assert.strictEqual(s, 0); assert.strictEqual(call("alive", {}).said[0].open, false); n(); }); },
    function (n) { second = call("open", ASK, undefined, true); setTimeout(n, 200); },
    function (n) { port = second.said[0].port; ask(port, "POST", "/send", { "X-Skmate-Key": MARK }, GOOD, function (s) { assert.strictEqual(s, 200); assert.strictEqual(second.said[1].state, "box"); assert.strictEqual(second.said[1].by, "qr"); assert.strictEqual(second.said[1].data, EX[0].body.data); n(); }); },
    function (n) { setTimeout(n, 600); },
    function (n) { assert.strictEqual(second.said[2].state, "closed"); assert.strictEqual(activities, 0); second = call("open", ASK, undefined, true); setTimeout(n, 200); },
    function (n) { call("close", {}); assert.strictEqual(second.said[1].state, "closed"); ask(second.said[0].port, "GET", "/ping", {}, null, function (s) { assert.strictEqual(s, 0); n(); }); },
    function (n) { server.homeAddresses = function () { return []; }; assert.strictEqual(call("open", ASK, undefined, true).said[0].errorText, "no_address"); assert.strictEqual(activities, 0); n(); }
  ], finish);
});

(function run(i) {
  if (i === tests.length) { console.log("ok " + tests.length + ", node " + process.version + " " + os.platform()); process.exit(0); }
  var slow = setTimeout(function () { console.error("no end: " + tests[i][0]); process.exit(1); }, 10000);
  tests[i][1](function () { clearTimeout(slow); console.log("  " + tests[i][0]); run(i + 1); });
})(0);
