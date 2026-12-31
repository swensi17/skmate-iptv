// node start.mjs <метка> <web|file> <папка> [шаги]; переменные: CPU, NET=kbps, LAT, CHROME, DPORT, RUNS
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import zlib from "node:zlib"; import { spawn, execSync } from "node:child_process"; import crypto from "node:crypto";
const [tag, kind, dirArg, stepsArg = "vremya"] = process.argv.slice(2), dir = path.resolve(dirArg), CPU = +(process.env.CPU || 1), NET = +(process.env.NET || 0), LAT = +(process.env.LAT || 0), HLS = path.resolve(process.env.HLS || "hls");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms)), PORT = 8900 + Math.floor(Math.random() * 90), O = `http://127.0.0.1:${PORT}`;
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
var tick=function(){var n=performance.now(),a=document.getElementById("app");if(!m.app&&a&&a.firstChild)m.app=n;if(!m.list&&document.querySelector('[data-focus^="ch-"]'))m.list=n;if(m.press&&!m.play){var v=document.querySelectorAll("video");for(var i=0;i<v.length;i++)if(v[i].currentTime>0&&v[i].readyState>2)m.play=n}requestAnimationFrame(tick)};requestAnimationFrame(tick);var F=window.__f=[],K=window.__k=[];var fr=function(t){F.push(t);requestAnimationFrame(fr)};requestAnimationFrame(fr);window.addEventListener('keydown',function(){K.push(performance.now())},true)})();`;
const CODES = { Enter: 13, Escape: 27, ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40 };
async function open(o = {}) {
  const prof = fs.mkdtempSync(path.join(process.cwd(), "prof-")), DP = process.env.DPORT; sent = {};
  const cp = spawn(process.env.CHROME || "google-chrome", ["--headless=new", "--no-sandbox", `--remote-debugging-port=${DP || 0}`, `--user-data-dir=${prof}`, "--no-first-run", "--mute-audio", "--autoplay-policy=no-user-gesture-required", "--allow-file-access-from-files", "--disable-web-security", "--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1", "--window-size=1920,1080", "about:blank"], { stdio: "ignore" });
  let dp = DP; for (let i = 0; i < 300 && !dp; i++) { await sleep(100); try { dp = fs.readFileSync(path.join(prof, "DevToolsActivePort"), "utf8").split("\n")[0]; } catch {} }
  let tab; for (let i = 0; i < 300 && !tab; i++) { try { tab = (await (await fetch(`http://127.0.0.1:${dp}/json`)).json()).find((t) => t.type === "page"); } catch {} if (!tab) await sleep(200); }
  const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; });
  let id = 0; const wait = new Map(), errors = [], asked = [];
  ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id) { wait.get(d.id)?.(d); wait.delete(d.id); } else if (d.method === "Runtime.exceptionThrown") errors.push(String(d.params.exceptionDetails?.exception?.description ?? d.params.exceptionDetails?.text).slice(0, 300)); else if (d.method === "Network.requestWillBeSent") asked.push(d.params.request.url.split("/").pop()); };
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
  await send("Page.navigate", { url: kind === "web" ? O + "/" : "file://" + path.join(o.d, "index.html") });
  const close = async () => { stopSlow(); try { await Promise.race([send("Browser.close"), sleep(1500)]); } catch {} cp.kill("SIGKILL"); if (DP) try { execSync(process.env.STOP, { stdio: "ignore" }); } catch {} await sleep(500); try { fs.rmSync(prof, { recursive: true, force: true, maxRetries: 5 }); } catch {} };
  return { send, ev, until, key, shot, errors, asked, close, focus: () => ev(`(function(){var e=document.activeElement;return e?(e.getAttribute("data-focus")||e.className||e.tagName):""})()`) };
}

/* Одно и то же с анимациями и без них. RUNS кругов, порядок чередуется. */
let medl = null; const stopSlow = () => { if (medl) { medl.kill("SIGTERM"); medl = null; } };
const COUNT = "(function(){var t=performance.now(),x=0;for(var i=0;i<4e7;i++)x=(x*31+i)|0;window.__x=x;return performance.now()-t})()";
/** Замедление включается, когда приложение уже открыто; один и тот же счёт до и после говорит, включилось ли оно. */
async function slowOn(L) {
  const cal = async () => { const a = []; for (let i = 0; i < 5; i++) a.push(await L.ev(COUNT)); return a.sort((x, y) => x - y)[2]; };
  const rest = async () => { await L.ev("__f.length=0;1"); await sleep(3000); const f = JSON.parse(await L.ev("JSON.stringify(__f)")); let n = 0; for (let j = 1; j < f.length; j++) if (f[j] - f[j - 1] > 34) n++; return `кадров ${Math.round(f.length / 3)} в с, дольше 34 мс ${(100 * n / Math.max(1, f.length - 1)).toFixed(1)}%`; };
  const was = await cal(), r0 = await rest();
  if (process.env.SLOW) { medl = spawn("python3", ["medl.py", ...process.env.SLOW.split(" ")], { stdio: "inherit" }); await sleep(1500); } else await L.send("Emulation.setCPUThrottlingRate", { rate: +(process.env.RATE || 6) });
  await cal(); const now = await cal(), k = now / was;
  console.log(`== ${tag} ЗАМЕДЛЕНИЕ счёт ${was.toFixed(0)} мс, стало ${now.toFixed(0)} мс, в ${k.toFixed(1)} раза | покой до: ${r0} | покой после: ${await rest()} | вид ${await L.ev("document.documentElement.getAttribute('data-look')")}`);
  if (k < 3.5) throw new Error("замедление не включилось: " + k.toFixed(1));
}
const med = (a) => a.slice().sort((x, y) => x - y)[Math.floor(a.length / 2)], RUNS = +(process.env.RUNS || 4), all = {};
const DIRS = process.env.DIRS.split(",").map((x) => x.split("="));
async function round(name, d) {
  const L = await open({ d, set: { motion: "on" } });
  // Как в сравнении: нажатия каждые 100 мс, вниз 40, вверх 25.
  const held = async (what, k, n) => { await sleep(1500); const from = await L.focus(); await L.ev("__f.length=0;1"); const t = Date.now(); const x = { key: k, code: k, windowsVirtualKeyCode: CODES[k] };
    for (let i = 0; i < n; i++) { const w = t + i * 100 - Date.now(); if (w > 0) await sleep(w); void L.send("Input.dispatchKeyEvent", { type: "keyDown", autoRepeat: i > 0, ...x }); } await sleep(100); await L.send("Input.dispatchKeyEvent", { type: "keyUp", ...x }); await sleep(300);
    const f = JSON.parse(await L.ev("JSON.stringify(__f)")), g = f.slice(1).map((v, i) => v - f[i]); const to = await L.focus(); if (from === to) throw new Error("не сдвинулось " + what);
    ((all[what] = all[what] || {})[name] = all[what][name] || []).push({ long: 100 * g.filter((v) => v > 32).length / g.length, stall: g.filter((v) => v > 100).length, worst: Math.max(...g), n: g.length }); };
  try {
    await L.until(`!!document.querySelector('[data-focus^="ch-"]')`, "каналы", 90000); await sleep(12000); await slowOn(L); await L.ev(`document.querySelector('[data-focus^="ch-"]').focus()`);
    await held("вниз", "ArrowDown", 40); await held("вверх", "ArrowUp", 25);
    if (L.errors.length) console.log(tag, "ошибки", JSON.stringify(L.errors.slice(0, 2)));
  } catch (e) { console.log(tag, name, "ОШИБКА", e.message, L.errors.slice(0, 2)); await L.shot("err-" + name); } finally { await L.close(); }
}
for (let i = 0; i < RUNS; i++) for (const [n, d] of i % 2 ? DIRS.slice().reverse() : DIRS) await round(n, d);
for (const [k, v] of Object.entries(all)) for (const [n] of DIRS) { const r = v[n] || [], say = (f, q = 0) => `${med(r.map((x) => x[f])).toFixed(q)} (${r.map((x) => x[f].toFixed(q)).join("/")})`; if (r.length) console.log(`== ${tag} | ${k} | ${n} | дольше 32 мс, % ${say("long", 1)} | дольше 100 ${say("stall")} | самый долгий ${say("worst")} | кадров ${say("n")}`); }
srv.closeAllConnections?.(); srv.close(); process.exit(0);
