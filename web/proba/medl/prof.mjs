// node start.mjs <метка> <web|file> <папка> [шаги]; переменные: CPU, NET=kbps, LAT, CHROME, DPORT, RUNS
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import zlib from "node:zlib"; import { spawn, execSync } from "node:child_process"; import crypto from "node:crypto";
const [tag, kind, dirArg, stepsArg = "vremya"] = process.argv.slice(2), DIRS = Object.fromEntries((process.env.DIRS).split(",").map((x) => x.split("="))), CPU = +(process.env.CPU || 1), NET = +(process.env.NET || 0), LAT = +(process.env.LAT || 0), HLS = path.resolve(process.env.HLS || "hls");
let dir = path.resolve(dirArg); const sleep = (ms) => new Promise((r) => setTimeout(r, ms)), PORT = 8900 + Math.floor(Math.random() * 90), O = `http://127.0.0.1:${PORT}`;
const T = { ".html": "text/html", ".js": "text/javascript", ".chunk": "text/javascript", ".css": "text/css", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".jpg": "image/jpeg", ".woff2": "font/woff2", ".m3u8": "application/vnd.apple.mpegurl", ".ts": "video/mp2t" };
const f = (t) => new Date(t).toISOString().replace(/[-:T]/g, "").slice(0, 14) + " +0000", t0 = Math.floor(Date.now() / 36e5) * 36e5;
let g = "<tv>"; for (let i = 0; i < 60; i++) g += `<channel id="c${i}"><display-name>Канал ${i}</display-name></channel>`; for (let i = 0; i < 60; i++) for (let h = -6; h < 18; h++) g += `<programme start="${f(t0 + h * 36e5)}" stop="${f(t0 + (h + 1) * 36e5)}" channel="c${i}"><title>Передача ${i} выпуск ${h + 7}</title><desc>Описание</desc></programme>`; g += "</tv>";
const zipped = new Map(); let sent = {}, gone = null;
const srv = http.createServer((q, s) => {
  const p = decodeURIComponent(q.url.split("?")[0]), C = { "Access-Control-Allow-Origin": "*", "Cache-Control": "no-store" };
  if (p === "/pl.m3u") { s.writeHead(200, C); return s.end(`#EXTM3U url-tvg="${O}/g.xml"\n` + Array.from({ length: +(process.env.N || 3000) }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 10}",Канал ${i}\n${O}/hls/live.m3u8?c=${i}`).join("\n")); }
  if (p === "/films.m3u") { s.writeHead(200, C); return s.end("#EXTM3U\n" + Array.from({ length: 60 }, (_, i) => `#EXTINF:-1 group-title="Кино ${i % 5}",Фильм номер ${i} (${1980 + i % 40})\n${O}/v/${i}.mp4`).join("\n")); }
  if (p === "/g.xml") { s.writeHead(200, C); return s.end(g); }
  if (p.startsWith("/hls/")) { const F = path.join(HLS, path.basename(p)); if (!fs.existsSync(F)) { s.writeHead(404, C); return s.end(); } s.writeHead(200, { ...C, "Content-Type": T[path.extname(F)] }); return s.end(fs.readFileSync(F)); }
  const F = path.join(dir, p === "/" ? "index.html" : p);
  if (kind !== "web" || !F.startsWith(dir) || !fs.existsSync(F) || (gone && gone.test(p))) { s.writeHead(404, C); return s.end(); }
  const raw = fs.readFileSync(F), text = /\.(html|js|chunk|css|json|svg)$/.test(F); if (text && !zipped.has(F)) zipped.set(F, zlib.gzipSync(raw)); const b = text ? zipped.get(F) : raw;
  sent[p] = [raw.length, b.length]; s.writeHead(200, { ...C, "Content-Type": T[path.extname(F)] || "application/octet-stream", ...(text ? { "Content-Encoding": "gzip" } : {}), "Content-Length": b.length }); s.end(b);
});
await new Promise((r) => srv.listen(PORT, "127.0.0.1", r));
const UA = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/79.0.3945.79 Safari/537.36 WebAppManager";
const seedOf = (o) => `(function(){try{if(!localStorage.getItem("proba")){localStorage.setItem("proba","1");var S=function(k,v){localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v))};
${o.fresh ? "" : `S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"${O}/pl.m3u"},{id:"2",name:"Фильмы",url:"${O}/films.m3u",kind:"movies"}],activeId:"1"});S("skmate.termsAccepted","99");S("skmate.look",${JSON.stringify(process.env.LOOK || "light")});S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});`}
S("skmate.settings.v1",${JSON.stringify({ language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, autoUpdate: false, metadataOn: false, preview: false, vodApart: true, motion: "on", engine: "hls", ...o.set })});["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275","skmate.quickZoom280"].forEach(function(k){S(k,"1")})}}catch(e){}
var m=window.__m={list:0,app:0,play:0,errs:[]};window.addEventListener("error",function(e){m.errs.push(String(e.message))});window.addEventListener("unhandledrejection",function(e){m.errs.push("p:"+String(e.reason))});
var tick=function(){var n=performance.now(),a=document.getElementById("app");if(!m.app&&a&&a.firstChild)m.app=n;if(!m.list&&document.querySelector('[data-focus^="ch-"]'))m.list=n;if(m.press&&!m.play){var v=document.querySelectorAll("video");for(var i=0;i<v.length;i++)if(v[i].currentTime>0&&v[i].readyState>2)m.play=n}requestAnimationFrame(tick)};requestAnimationFrame(tick);var F=window.__f=[],K=window.__k=[];var fr=function(t){F.push(t);requestAnimationFrame(fr)};requestAnimationFrame(fr);window.addEventListener('keydown',function(){K.push(performance.now())},true);var E=window.__e=[];['transitionend','animationend','webkitAnimationEnd'].forEach(function(n){document.addEventListener(n,function(e){E.push((e.propertyName||e.animationName)+' '+String(e.target.className).slice(0,40))},true)})})();`;
const CODES = { Enter: 13, Escape: 27, ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40 };
let traced = [], tracedDone = null;
async function open(o = {}) {
  const prof = fs.mkdtempSync(path.join(process.cwd(), "prof-")), DP = process.env.DPORT; sent = {};
  const cp = spawn(process.env.CHROME || "google-chrome", ["--headless=new", "--no-sandbox", `--remote-debugging-port=${DP || 0}`, `--user-data-dir=${prof}`, "--no-first-run", "--mute-audio", "--autoplay-policy=no-user-gesture-required", "--allow-file-access-from-files", "--disable-web-security", "--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1", "--window-size=1920,1080", "about:blank"], { stdio: "ignore" });
  let dp = DP; for (let i = 0; i < 300 && !dp; i++) { await sleep(100); try { dp = fs.readFileSync(path.join(prof, "DevToolsActivePort"), "utf8").split("\n")[0]; } catch {} }
  let tab; for (let i = 0; i < 300 && !tab; i++) { try { tab = (await (await fetch(`http://127.0.0.1:${dp}/json`)).json()).find((t) => t.type === "page"); } catch {} if (!tab) await sleep(200); }
  const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; });
  let id = 0; const wait = new Map(), errors = [], asked = [];
  ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.method === "Tracing.dataCollected") { for (const x of d.params.value) traced.push(x); } else if (d.method === "Tracing.tracingComplete") tracedDone?.(); if (d.id) { wait.get(d.id)?.(d); wait.delete(d.id); } else if (d.method === "Runtime.exceptionThrown") errors.push(String(d.params.exceptionDetails?.exception?.description ?? d.params.exceptionDetails?.text).slice(0, 300)); else if (d.method === "Network.requestWillBeSent") asked.push(d.params.request.url.split("/").pop()); };
  const send = (method, params = {}) => new Promise((r) => { wait.set(++id, (d) => r(d.result ?? d)); ws.send(JSON.stringify({ id, method, params })); });
  const ev = async (e) => { const r = await send("Runtime.evaluate", { expression: e, returnByValue: true }); if (r.exceptionDetails || r.wasThrown) throw new Error(JSON.stringify(r).slice(0, 300)); return r.result?.value; };
  const until = async (e, what, ms = 60000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await ev(e)) return Date.now() - t; } catch {} await sleep(50); } throw new Error("не дождались: " + what); };
  const key = async (k, ms = 300) => { const x = { key: k, code: k, windowsVirtualKeyCode: CODES[k], ...(k === "Enter" ? { text: "\r" } : {}) }; await send("Input.dispatchKeyEvent", { type: "keyDown", ...x }); await sleep(30); await send("Input.dispatchKeyEvent", { type: "keyUp", ...x }); await sleep(ms); };
  const shot = async (n) => { try { const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 70 }); fs.writeFileSync(`${tag}-${n}.jpg`, Buffer.from(r.data, "base64")); } catch (e) { console.log("снимок", n, e.message); } };
  await send("Runtime.enable"); await send("Page.enable"); await send("Network.enable"); await send("Network.setUserAgentOverride", { userAgent: UA });
  await send("Emulation.setDeviceMetricsOverride", { width: o.w || 1920, height: o.h || 1080, deviceScaleFactor: 1, mobile: !!o.w, fitWindow: false });
  const src = seedOf(o); const put = await send("Page.addScriptToEvaluateOnNewDocument", { source: src }); if (put.error || put.code) await send("Page.addScriptToEvaluateOnLoad", { scriptSource: src });
  if (CPU > 1) await send("Emulation.setCPUThrottlingRate", { rate: CPU });
  if (NET) await send("Network.emulateNetworkConditions", { offline: false, latency: LAT, downloadThroughput: NET * 125, uploadThroughput: NET * 125 });
  await send("Page.navigate", { url: kind === "web" ? O + "/" : "file://" + path.join(dir, "index.html") });
  const close = async () => { try { await Promise.race([send("Browser.close"), sleep(1500)]); } catch {} cp.kill("SIGKILL"); if (DP) try { execSync(process.env.STOP, { stdio: "ignore" }); } catch {} await sleep(500); try { fs.rmSync(prof, { recursive: true, force: true, maxRetries: 5 }); } catch {} };
  return { send, ev, until, key, shot, errors, asked, close, focus: () => ev(`(function(){var e=document.activeElement;return e?(e.getAttribute("data-focus")||e.className||e.tagName):""})()`) };
}


/* Из чего состоит шаг: сначала лента браузера, потом образцы работы скрипта. Сборка несжатая. */
dir = path.resolve(DIRS.novyy);
const sum = {}, prof = {}, ROUNDS = +(process.env.RUNS || 5);
const add = (o, step, k, v) => { const x = o[step] = o[step] || {}; (x[k] = x[k] || []).push(v); };
const med = (a) => a.slice().sort((x, y) => x - y)[Math.floor(a.length / 2)];
function tape(step, ev) {
  const byT = new Map(); for (const e of ev) if (e.ph === "X" && e.dur !== undefined) { const k = e.pid + ":" + e.tid; if (!byT.has(k)) byT.set(k, []); byT.get(k).push(e); }
  let main = null, best = -1; for (const [k, l] of byT) { const n = l.filter((e) => /^(FunctionCall|UpdateLayoutTree|RecalculateStyles|Layout)$/.test(e.name)).reduce((a, e) => a + e.dur, 0); if (n > best) { best = n; main = k; } }
  const self = {}, st = []; let elems = 0;
  for (const e of byT.get(main).sort((x, y) => x.ts - y.ts || y.dur - x.dur)) { while (st.length && st[st.length - 1].ts + st[st.length - 1].dur <= e.ts) st.pop(); self[e.name] = (self[e.name] || 0) + e.dur; if (st.length) self[st[st.length - 1].name] -= e.dur; st.push(e); if (/UpdateLayoutTree|RecalculateStyles/.test(e.name)) elems += e.args?.elementCount || 0; }
  for (const [k, v] of Object.entries(self)) add(sum, step, k, v / 1000); add(sum, step, "~ элементов в пересчёте стилей", elems);
  let r = 0; for (const [k, l] of byT) if (k !== main) for (const e of l) if (e.name === "RasterTask") r += e.dur; add(sum, step, "~ RasterTask", r / 1000);
}
function samples(step, p) {
  const incl = {}, own = {}; let total = 0, hits = 0;
  const kids = p.nodes ? new Map(p.nodes.map((n) => [n.id, n])) : null;
  const name = (n) => { const f = n.callFrame || n; return (f.functionName || "(без имени)") + ":" + (f.lineNumber ?? ""); };
  const walk = (n, seen) => { const k = name(n), h = n.hitCount || 0; own[k] = (own[k] || 0) + h; hits += h; let all = h; const nw = seen.has(k) ? seen : new Set(seen).add(k); for (const c of n.children || []) all += walk(kids ? kids.get(c) : c, nw); if (!seen.has(k)) incl[k] = (incl[k] || 0) + all; return all; };
  walk(p.nodes ? p.nodes[0] : p.head, new Set()); total = p.nodes ? (p.endTime - p.startTime) / 1000 : (p.endTime - p.startTime) * 1000;
  for (const [k, v] of Object.entries(incl)) add(prof, step, "I " + k, v * total / hits); for (const [k, v] of Object.entries(own)) add(prof, step, "S " + k, v * total / hits);
}
for (const how of ["tape", "samples"]) {
  const L = await open({ set: { motion: "on" } });
  try {
    await L.until(`!!document.querySelector('[data-focus^="ch-"]')`, "каналы", 90000); await sleep(12000); if (how === "samples") { await L.send("Profiler.enable"); await L.send("Profiler.setSamplingInterval", { interval: 500 }); }
    const act = async (step, k, c, gap = 900) => {
      if (how === "tape") { traced = []; await L.send("Tracing.start", { categories: "-*,devtools.timeline,disabled-by-default-devtools.timeline", options: "" }); } else await L.send("Profiler.start");
      await L.key(k, gap);
      if (how === "tape") { const done = new Promise((r) => { tracedDone = r; }); await L.send("Tracing.end"); await Promise.race([done, sleep(8000)]); if (c) tape(step, traced); } else { const r = await L.send("Profiler.stop"); if (c) samples(step, r.profile); }
    };
    for (let c = 0; c <= ROUNDS; c++) {
      await L.ev(`document.querySelector('[data-focus="nav-live"]').focus()`); await sleep(500); for (let i = 0; i < 8 && await L.focus() !== "nav-settings"; i++) await L.key("ArrowDown", 150);
      await act("открыть настройки", "Enter", c, 1200);
      for (const id of ["sheet-player", "sheet-appearance"]) { await L.ev(`document.querySelector('[data-focus="${id}"]').focus()`); await sleep(900); await act("открыть " + id, "Enter", c); await act("назад из " + id, "Escape", c); }
      await act("закрыть настройки", "Escape", c);
    }
  } catch (e) { console.log(tag, "ОШИБКА", e.message, L.errors.slice(0, 2)); } finally { await L.close(); }
}
for (const [step, o] of Object.entries(sum)) { const l = Object.entries(o).map(([k, v]) => [k, med(v)]).filter((x) => x[1] >= 0.3).sort((a, b) => b[1] - a[1]); console.log(`== ${tag} | лента | ${step} | ` + l.slice(0, 16).map(([k, v]) => `${k} ${v.toFixed(1)}`).join(", ")); }
for (const [step, o] of Object.entries(prof)) for (const w of ["I", "S"]) { const l = Object.entries(o).filter(([k]) => k[0] === w && !/\((root|program|idle)\)/.test(k)).map(([k, v]) => [k.slice(2), v.length * 2 < ROUNDS ? 0 : med(v)]).filter((x) => x[1] >= 0.5).sort((a, b) => b[1] - a[1]); console.log(`== ${tag} | скрипт ${w === "I" ? "с вызовами" : "сам"} | ${step} | ` + l.slice(0, w === "I" ? 45 : 25).map(([k, v]) => `${k} ${v.toFixed(1)}`).join(", ")); }
srv.closeAllConnections?.(); srv.close(); process.exit(0);
