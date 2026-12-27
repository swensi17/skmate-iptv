/*
 * The page the TV gives a phone. SK (from LanPage.kt) says which window it is and holds every sentence; SkSeal closes
 * what is sent. The key comes after the "#" of the QR: no browser sends that part anywhere.
 */
(function () {
  "use strict";
  var $ = function (id) { return document.getElementById(id); };
  var T = SK.text, key = "", busy = false;
  var KEEP = "sk";

  function say(text) { $("status").textContent = text || ""; }
  function show(id) { ["gate", "main", "done"].forEach(function (x) { $(x).hidden = x !== id; }); say(""); if (id === "main") place(); }

  // Kept for a reload of this tab only, and taken out of the address bar, so it stays out of the phone's history.
  function keep(k) { key = k; try { if (k) sessionStorage.setItem(KEEP, k); else sessionStorage.removeItem(KEEP); } catch (e) { /* this page only */ } }
  function start() {
    var m = /^#([A-Za-z0-9_-]{43})$/.exec(location.hash);
    if (m) {
      keep(m[1]);
      $("open").hidden = true;
      try { history.replaceState(null, "", location.pathname); } catch (e) { /* it stays */ }
    } else { try { key = sessionStorage.getItem(KEEP) || ""; } catch (e) { /* none */ } }
    show(key ? "main" : "gate");
  }
  window.addEventListener("hashchange", function () { if (location.hash.length > 1) start(); });

  /** One request: [then](status, response), status 0 when the TV did not answer. */
  function ask(path, type, body, wait, then) {
    var x = new XMLHttpRequest();
    x.open("POST", path);
    x.responseType = "arraybuffer";
    x.timeout = wait;
    if (type) x.setRequestHeader("Content-Type", type);
    if (key) x.setRequestHeader("X-Skmate-Key", SkSeal.id(key));
    x.onload = function () { then(x.status, new Uint8Array(x.response || 0)); };
    x.onerror = x.ontimeout = function () { then(0, new Uint8Array(0)); };
    x.send(body);
  }
  function json(bytes) { try { return JSON.parse(SkSeal.text(bytes)) || {}; } catch (e) { return {}; } }

  function failed(status, body) {
    if (status === 403 || status === 410) keep(""); // a key of a window that is gone
    say(status === 0 ? T.reach : status === 403 || status === 410 ? T.over : status === 413 ? T.big : status === 429 ? T.many : json(body).error || T.unread);
  }

  // ---- the address typed by hand: six digits ----

  var pin = $("pin"), cells = document.querySelectorAll("#pinbox .cell");
  function draw() {
    var v = pin.value.replace(/[^0-9]/g, "").slice(0, 6);
    if (v !== pin.value) pin.value = v;
    for (var i = 0; i < cells.length; i++) {
      cells[i].textContent = v.charAt(i);
      cells[i].classList.toggle("on", i === Math.min(v.length, 5) && document.activeElement === pin);
    }
    if (v.length === 6) enter();
  }
  function enter() {
    if (busy || pin.value.length !== 6) return;
    busy = true;
    key = "";
    ask("/pin", "application/json", JSON.stringify({ pin: pin.value }), 15000, function (status, body) {
      busy = false;
      var k = status === 200 ? json(body).key : "";
      if (k) { keep(k); $("open").hidden = false; show("main"); return; }
      pin.value = ""; draw();
      if (status === 403) say(T.pin); else failed(status, body);
    });
  }
  ["input", "focus", "blur"].forEach(function (e) { pin.addEventListener(e, draw); });
  $("pinbox").addEventListener("click", function () { pin.focus(); });
  $("gateForm").addEventListener("submit", function (e) { e.preventDefault(); enter(); });

  // ---- the kinds of a playlist ----

  var tabs = document.querySelectorAll(".tab"), panels = document.querySelectorAll("form.panel"), pill = $("pill");
  function place() {
    var t = document.querySelector(".tab.active");
    if (t && pill) { pill.style.width = t.offsetWidth + "px"; pill.style.transform = "translateX(" + t.offsetLeft + "px)"; }
  }
  window.addEventListener("resize", place);
  function pick(kind) {
    [].forEach.call(tabs, function (x) { x.classList.toggle("active", x.getAttribute("data-k") === kind); });
    [].forEach.call(panels, function (p) { p.classList.toggle("active", p.getAttribute("data-k") === kind); });
    say(""); place();
  }
  [].forEach.call(tabs, function (t) { t.addEventListener("click", function () { pick(t.getAttribute("data-k")); }); });

  // ---- sending ----

  function working(form, on) { busy = on; form.querySelector("button.go").disabled = on; if (on) say(T.sending); }

  function send(form, fields, file) {
    // A moment for the word "sending" to be drawn: a large file is closed for a second or two.
    setTimeout(function () {
      var iv = SkSeal.iv(), raw = SkSeal.cipherKey(key, "skmate-lan-v1"), about = SkSeal.utf8(JSON.stringify(fields)), body, type;
      if (file) {
        var length = new Uint8Array(4);
        new DataView(length.buffer).setUint32(0, about.length);
        type = "application/octet-stream";
        body = SkSeal.join(iv, SkSeal.sealWith(raw, iv, SkSeal.join(length, about, file)));
      } else {
        type = "application/json";
        body = JSON.stringify({ v: 1, iv: SkSeal.b64u(iv), data: SkSeal.b64u(SkSeal.sealWith(raw, iv, about)) });
      }
      ask("/send", type, body, file ? 180000 : 15000, function (status, answer) {
        working(form, false);
        if (status === 200) { keep(""); show("done"); } else failed(status, answer);
      });
    }, 30);
  }

  [].forEach.call(document.querySelectorAll("form.send"), function (form) {
    form.addEventListener("submit", function (e) {
      e.preventDefault();
      if (busy) return;
      var fields = { kind: form.getAttribute("data-k") }, chosen = form.querySelector("input[type=file]"), file = chosen && chosen.files && chosen.files[0];
      [].forEach.call(form.elements, function (x) {
        if (!x.name || x.type === "file" || (x.type === "checkbox" && !x.checked) || !x.value) return;
        fields[x.name] = x.value;
      });
      if (chosen && !file && (chosen.required || !(fields.server || "").trim())) { say(chosen.getAttribute("data-empty")); return; }
      if (file && file.size > SK.most) { say(T.big); return; }
      working(form, true);
      if (!file) { send(form, fields, null); return; }
      fields.fileName = file.name; fields.fileType = file.type;
      var r = new FileReader();
      r.onload = function () { send(form, fields, new Uint8Array(r.result)); };
      r.onerror = function () { working(form, false); say(T.unread); };
      r.readAsArrayBuffer(file);
    });
  });

  // ---- taking the backup away ----

  var take = $("take");
  if (take) take.addEventListener("click", function () {
    if (busy) return;
    busy = take.disabled = true;
    say(T.loading);
    ask("/take", "", null, 180000, function (status, body) {
      busy = take.disabled = false;
      var plain = status === 200 && body.length > 28 ? SkSeal.openWith(SkSeal.cipherKey(key, "skmate-lan-v1 tv"), body.subarray(0, 12), body.subarray(12)) : null;
      if (!plain) { failed(status, body); return; }
      var file = plain.subarray(4 + new DataView(plain.buffer, plain.byteOffset, 4).getUint32(0));
      var a = document.createElement("a"), url = URL.createObjectURL(new Blob([file], { type: "application/octet-stream" }));
      a.href = url; a.download = "owntv-backup.own";
      document.body.appendChild(a); a.click(); document.body.removeChild(a);
      setTimeout(function () { URL.revokeObjectURL(url); }, 60000);
      say("");
    });
  });

  start();
})();
