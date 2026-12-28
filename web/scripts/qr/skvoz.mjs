// The whole way without internet: the app itself in a headless Chrome as on an LG TV, the package's own service behind its
// Luna bus, and the phone's page in a second tab that types a playlist and sends it. Chrome is started with every outside
// name unresolvable, so nothing but the two local addresses can answer.
//   node scripts/qr/skvoz.mjs <chrome> <address of the running app> [folder for pictures] [--lan]
// SAMSUNG=1: a Samsung TV, with the very service file of the -wifi package; the browser asks it over 127.0.0.1 itself.
// NO_SERVICE=1: the older package. SILENT=1: a service that does not answer, then answers when the window asks again.
// --lan: the machine's real home address instead of 127.0.0.1. Needs release/webos-service (npm run package) or makes it.
import { spawn } from "node:child_process";
import { createRequire } from "node:module";
import { cpSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { lanPage } from "../../apps/tv/platform/lan/page.mjs";
import { qrService } from "../../apps/tv/platform/tizen/qr.mjs";

const [chrome, app, shots] = process.argv.slice(2).filter((a) => a !== "--lan");
const web = fileURLToPath(new URL("../..", import.meta.url));
const work = mkdtempSync(join(tmpdir(), "skmate-qr-"));
const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));
const must = (ok, what) => { if (!ok) throw new Error(`не так: ${what}`); console.log(`  есть: ${what}`); };

// ---- the service as it lies in the package, with a stand-in for the TV's bus ----
const dir = join(work, "service");
mkdirSync(dir);
for (const n of ["main.js", "server.js", "package.json"]) cpSync(join(web, "apps/tv/platform/webos/service", n), join(dir, n));
writeFileSync(join(dir, "page.html"), lanPage());
const require = createRequire(join(dir, "main.js"));
const Module = require("node:module");
const methods = {};
class Service { activityManager = { create: (_, f) => f({}), complete: (_, f) => f({}) }; register(name, request, cancel) { methods[name] = { request, cancel }; } }
const load = Module._load;
Module._load = function (n, ...a) { return n === "webos-service" ? Service : load.call(this, n, ...a); };
// All that reaches the TV over the air, as it came: the first line, the headers and the body of every request.
const http = require("node:http"), air = [], create = http.createServer;
http.createServer = (handle) => create((req, res) => { air.push(req.method, req.url, ...req.rawHeaders); req.on("data", (c) => air.push(c.toString("latin1"))); handle(req, res); });
const server = require("./server.js");
if (!process.argv.includes("--lan")) server.homeAddresses = () => ["127.0.0.1"];
require("./main.js");
// The Samsung service in this Node, with a stand-in for the TV's `tizen`; 127.0.0.1 is a home address only here.
const samsung = !!process.env.SAMSUNG;
let request = null, silent = !!process.env.SILENT;
const tizenService = { exports: {} };
if (samsung) {
  const os = require("node:os"), lan = process.argv.includes("--lan");
  const tizen = { application: { getCurrentApplication: () => ({ appInfo: { packageId: "SkMateIPTV" }, exit: () => undefined, getRequestedAppControl: () => request }) } };
  new Function("module", "exports", "require", "tizen", lan ? qrService() : qrService().replace("return x === 10 ||", "return x === 127 || x === 10 ||"))(tizenService, tizenService.exports,
    (n) => (n === "os" && !lan ? { ...os, networkInterfaces: () => ({ wlan0: [{ family: "IPv4", internal: false, address: "127.0.0.1" }] }) } : require(n)), tizen);
}

// ---- Chrome over its debugging protocol ----
const proc = spawn(chrome, ["--headless=new", "--remote-debugging-port=0", `--user-data-dir=${join(work, "profile")}`, "--no-first-run", "--no-default-browser-check", "--disable-gpu", "--disable-extensions", "--window-size=1920,1080",
  `--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE localhost , EXCLUDE 127.0.0.1${server.homeAddresses().map((a) => ` , EXCLUDE ${a}`).join("")}`, ...(process.platform === "linux" ? ["--no-sandbox"] : []), "about:blank"], { stdio: ["ignore", "ignore", "pipe"] });
const end = async (code) => { proc.kill(); await sleep(500); try { rmSync(work, { recursive: true, force: true }); } catch { /* Windows lets go later */ } process.exit(code); };
setTimeout(() => { console.error("не уложилось в 120 с"); void end(1); }, 120_000);
const ws = new WebSocket(await new Promise((ok, no) => { let t = ""; proc.stderr.on("data", (d) => { t += d; const m = /ws:\/\/\S+/.exec(t); if (m) ok(m[0]); }); proc.on("exit", () => no(new Error("chrome ended"))); }));
await new Promise((ok) => { ws.onopen = ok; });
let id = 0;
const waits = new Map(), hears = [];
ws.onmessage = (e) => { const m = JSON.parse(e.data); if (m.id) { waits.get(m.id)?.(m); waits.delete(m.id); } else hears.forEach((f) => f(m)); };
const cdp = (method, params = {}, sessionId) => new Promise((ok, no) => { waits.set(++id, (m) => (m.error ? no(new Error(`${method}: ${m.error.message}`)) : ok(m.result))); ws.send(JSON.stringify({ id, method, params, sessionId })); });
async function tab(before) {
  const { targetId } = await cdp("Target.createTarget", { url: "about:blank", newWindow: true }); // two devices: neither covers the other, or the TV would close its port
  const { sessionId } = await cdp("Target.attachToTarget", { targetId, flatten: true });
  const on = (m, p) => cdp(m, p, sessionId);
  await on("Page.enable"); await on("Runtime.enable"); await on("Network.enable"); await on("Emulation.setFocusEmulationEnabled", { enabled: true });
  if (before) await before(on, sessionId);
  const run = async (expression) => { const r = await on("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? "page error"); return r.result.value; };
  const until = async (expression, what, ms = 20_000) => { for (let t = 0; t < ms; t += 150) { const v = await run(expression).catch(() => null); if (v) return v; await sleep(150); } await shot("failed"); throw new Error(`не дождались: ${what}`); };
  const shot = async (name) => { if (shots) { mkdirSync(shots, { recursive: true }); writeFileSync(join(shots, `${name}.png`), Buffer.from((await on("Page.captureScreenshot")).data, "base64")); } };
  return { on, run, until, shot, go: (url) => on("Page.navigate", { url }), sessionId };
}

try {
  // The bus: PalmServiceBridge of the page speaks to main.js here.
  let token = 0;
  const live = new Map();
  const tv = await tab(async (on, sessionId) => {
    if (samsung) {
      await on("Emulation.setUserAgentOverride", { userAgent: `${(await cdp("Browser.getVersion")).userAgent} Tizen 6.0`, acceptLanguage: "ru-RU,ru" });
      await on("Runtime.addBinding", { name: "__launch" });
      await on("Page.addScriptToEvaluateOnNewDocument", { source: `(() => { let n = 0; const no = {}; window.__refused = (i, name) => no[i]({ name });
        window.tizen = { ApplicationControlData: function (key, value) { this.key = key; this.value = value; }, ApplicationControl: function (o, u, m, c, data) { this.data = data; },
          application: { getCurrentApplication: () => ({ appInfo: { packageId: "SkMateIPTV" }, exit() {} }), launchAppControl(c, id, ok, bad) { no[++n] = bad; __launch(JSON.stringify({ i: n, id, data: c.data })); } } }; })()` });
      hears.push((m) => {
        if (m.method !== "Runtime.bindingCalled" || m.sessionId !== sessionId || m.params.name !== "__launch") return;
        const { i, id, data } = JSON.parse(m.params.payload);
        if (process.env.NO_SERVICE || id !== "SkMateIPTV.Service") { void on("Runtime.evaluate", { expression: `__refused(${i}, "NotFoundError")` }); return; }
        if (silent) return;
        request = { callerAppId: "SkMateIPTV.SkMate", appControl: { data } };
        tizenService.exports.onRequest();
      });
      return;
    }
    await on("Runtime.addBinding", { name: "__luna" });
    await on("Page.addScriptToEvaluateOnNewDocument", { source: `(() => { let n = 0; const all = {}; window.__lunaSays = (i, t) => all[i] && all[i].onservicecallback && all[i].onservicecallback(t);
      window.PalmServiceBridge = function () { this.i = ++n; all[this.i] = this; }; PalmServiceBridge.prototype.call = function (u, p) { __luna(JSON.stringify({ i: this.i, u, p })); }; PalmServiceBridge.prototype.cancel = function () { __luna(JSON.stringify({ i: this.i, cancel: 1 })); delete all[this.i]; }; })()` });
    hears.push((m) => {
      if (m.method !== "Runtime.bindingCalled" || m.sessionId !== sessionId) return;
      if (silent) return;
      const { i, u, p, cancel } = JSON.parse(m.params.payload);
      const say = (o) => { void on("Runtime.evaluate", { expression: `__lunaSays(${i}, ${JSON.stringify(JSON.stringify({ returnValue: true, ...o }))})` }).catch(() => undefined); };
      if (cancel) { const s = live.get(i); live.delete(i); if (s) methods.open.cancel(s); return; }
      const name = u.replace("luna://uz.skmate.iptv.service/", ""), payload = JSON.parse(p);
      if (!methods[name] || process.env.NO_SERVICE) { say({ returnValue: false, errorCode: -1, errorText: `Service does not exist: ${u}` }); return; }
      const msg = { payload, sender: "uz.skmate.iptv", isSubscription: !!payload.subscribe, uniqueToken: `t${++token}`, respond: say };
      if (msg.isSubscription) live.set(i, msg);
      methods[name].request(msg);
    });
  });
  await tv.go(app);
  await tv.until(`!!document.querySelector('[data-focus^="sw-"]')`, "мастер первого запуска");
  // The terms lie over the wizard and take Back for "leave the app": accepted first, as a person does.
  await tv.until(`(() => { const b = [...document.querySelectorAll(".terms button")].pop(); if (b) b.click(); return !document.querySelector(".terms"); })()`, "условия приняты");
  for (let i = 0; i < 12 && !(await tv.run(`!!document.querySelector('[data-focus="sw-card-remote"]')`)); i++) {
    await tv.run(`(document.querySelector('[data-focus="sw-skip-profile"]') || document.querySelector('[data-focus="sw-next"]') || document.querySelector('[data-focus="sw-start"]') || document.querySelector('.setup-wizard .st-focusable'))?.click()`);
    await sleep(700);
  }
  await tv.run(`document.querySelector('[data-focus="sw-card-remote"]').click()`);
  if (process.env.NO_SERVICE) {
    await tv.until(`document.querySelector('.link-scrim') && !document.querySelector('[data-focus="link-way"]')`, "окно без домашней сети");
    must(!(await tv.run(`/192\\.168|127\\.0/.test(document.querySelector('.link-scrim').innerText)`)), "старый пакет: окно идёт через интернет");
    if (samsung) must(!(await tv.run(`!!document.querySelector('.link-scrim .code-pack')`)), "samsung: пробный пакет не советуется");
    else {
      const line = await tv.until(`document.querySelector('.link-scrim .code-pack')?.innerText`, "строка про пакет");
      must(line.includes("SkMate-IPTV-webos"), line);
    }
    await sleep(500);
    await tv.shot("staryj-paket");
    await end(0);
  }
  if (silent) {
    must(await tv.run(`!!document.querySelector('.link-scrim .code-qr-wait')`), "служба молчит: сначала кружок с подписью");
    // There is no internet here either: the window says so in its words, and offers the home network again.
    await tv.until(`document.querySelector('.link-scrim .dialog-body')?.innerText`, "слова вместо пустого окна");
    must(!(await tv.run(`document.querySelector('.link-scrim').innerText.includes("SkMate-IPTV-")`)), "молчащей службе новый пакет не советуют");
    await tv.shot("sluzhba-molchit");
    silent = false;
    await tv.run(`document.querySelector('[data-focus="link-way"]').click()`);
  }
  const url = await tv.until(`document.querySelector('.link-scrim svg[role=img][aria-label^="http://"]')?.getAttribute('aria-label')`, "QR домашней сети");
  must(/^http:\/\/[\d.]+:\d+\/#[A-Za-z0-9_-]{43}$/.test(url), `QR ведёт на сам телевизор: ${url.split("#")[0]}`);
  must(await tv.run(`!!document.querySelector('[data-focus="link-way"]')`), "кнопка «Телефон в другой сети»");
  await sleep(500);
  must((await tv.run(`document.activeElement?.dataset.focus`)) === "link-code", "пульт стоит на QR");
  await tv.shot("tv-qr");

  const phone = await tab(async (on) => { await on("Emulation.setDeviceMetricsOverride", { width: 390, height: 780, deviceScaleFactor: 2, mobile: true }); await on("Emulation.setUserAgentOverride", { userAgent: (await cdp("Browser.getVersion")).userAgent, acceptLanguage: "ru-RU,ru" }); });
  const asked = [];
  hears.push((m) => { if (m.sessionId === phone.sessionId && m.method === "Network.requestWillBeSent" && !m.params.request.url.startsWith("data:")) asked.push(m.params.request); });
  await phone.go(url);
  await phone.until(`document.readyState === "complete" && !!document.getElementById("go")`, "страница телефона");
  must(await phone.run(`!(window.isSecureContext && location.hostname !== "127.0.0.1") && !document.getElementById("form").hidden && document.getElementById("ask").hidden`), "страница открыта по http, PIN не спрашивает");
  await phone.shot("telefon");
  await phone.run(`for (const [i, v] of [["server", "http://example.com:8080"], ["user", "proba"], ["pass", "slovo-proba"]]) { const e = document.getElementById(i); e.value = v; e.dispatchEvent(new Event("input")); } document.getElementById("go").click()`);
  await phone.until(`document.body.classList.contains("sent")`, "«Отправлено» на телефоне");
  await sleep(700);
  await phone.shot("telefon-otpravleno");
  const got = await tv.until(`document.querySelector('.link-confirm-url')?.innerText`, "вопрос на телевизоре");
  must(got === "http://example.com:8080 · proba", `на телевизоре: ${got}`);
  await tv.shot("tv-vopros");
  const heard = air.join("\n");
  must(asked.every((r) => r.url.startsWith(url.split("#")[0])), `телефон обращался только к телевизору (${asked.length} запроса)`);
  must(heard.includes("POST\n/send") && /"data":"[A-Za-z0-9_-]{22,}"/.test(heard), "по сети пришёл закрытый ящик");
  must(!heard.includes(url.split("#")[1]), "ключа из QR в сети нет");
  must(!["slovo-proba", "proba", "example.com"].some((w) => heard.includes(w)), "адреса, логина и пароля открытым текстом в сети нет");
  must(await fetch(`${url.split("#")[0]}ping`).then(() => false, () => true), "порт закрыт после передачи");

  // Cancelled: a new page with a new key; the window closed: no page.
  await tv.run(`document.querySelector('[data-focus="link-reject"]').click()`);
  const next = await tv.until(`document.querySelector('.link-scrim svg[role=img][aria-label^="http://"]')?.getAttribute('aria-label')`, "новый QR после отмены");
  must(next.split("#")[1] !== url.split("#")[1], "ключ новый");
  // By hand: the PIN from the screen.
  const pin = await tv.run(`document.querySelector('.link-scrim .code-digits').innerText`);
  await phone.go("about:blank"); await phone.go(next.split("#")[0]);
  await phone.until(`document.getElementById("ask") && !document.getElementById("ask").hidden`, "страница спрашивает PIN");
  await phone.shot("telefon-pin");
  await phone.run(`(() => { const e = document.getElementById("pin"); e.value = "${pin}"; e.dispatchEvent(new Event("input")); document.getElementById("go").click(); })()`);
  await phone.until(`!document.getElementById("form").hidden && !document.getElementById("warn").hidden`, "PIN принят, предупреждение видно");
  await phone.shot("telefon-po-pin");
  await tv.on("Input.dispatchKeyEvent", { type: "keyDown", key: "GoBack", windowsVirtualKeyCode: 461 });
  await tv.until(`!document.querySelector('.link-scrim')`, "окно закрыто кнопкой «Назад»");
  await sleep(300);
  must(await fetch(`${next.split("#")[0]}ping`).then(() => false, () => true), "порт закрыт вместе с окном");
  await phone.run(`for (const [i, v] of [["server", "http://example.com:8080"], ["user", "u"], ["pass", "p"]]) { const e = document.getElementById(i); e.value = v; e.dispatchEvent(new Event("input")); } document.getElementById("go").click()`);
  must((await phone.until(`document.getElementById("st").textContent`, "ответ страницы")).includes("гостевой"), "телефону сказано про ту же сеть, гостевую и VPN");
  await phone.shot("telefon-net-svyazi");
  console.log("сквозной путь без интернета прошёл");
  await end(0);
} catch (e) { console.error(String(e?.message ?? e)); await end(1); }
