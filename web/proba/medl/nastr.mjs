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
  await send("Page.navigate", { url: kind === "web" ? O + "/" : "file://" + path.join(dir, "index.html") });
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
const med = (a) => a.slice().sort((x, y) => x - y)[Math.floor(a.length / 2)], RUNS = +(process.env.RUNS || 3), all = {}, moved = {};
async function round(motion) {
  dir = path.resolve(DIRS[motion]);
  const L = await open({ set: { motion: "on" }, look: process.env.LOOK || "full" }), out = {};
  const act = async (name, k, n = 1, gap = 700) => { for (let i = 0; i < n; i++) { await L.ev("__f.length=0;__k.length=0;__e.length=0;1"); await L.key(k, gap); const d = JSON.parse(await L.ev("JSON.stringify([__k[0],__f])")), at = d[0], f = d[1].filter((t) => t >= at - 17 && t < at + Math.min(gap, 900)); let long = 0, stall = 0, sum = 0, top = 0; for (let j = 1; j < f.length; j++) { const g = f[j] - f[j - 1]; sum++; if (g > top) top = g; if (g > 34) long++; if (g > 100) stall++; }
    const first = d[1].filter((t) => t > at + 1); (out[name] = out[name] || []).push({ first: (first[1] || first[0] || at + 999) - at, n: sum, long, stall, top }); const e = JSON.parse(await L.ev('JSON.stringify(__e)')); for (const x of e) (moved[name] = moved[name] || new Set()).add(x); } };
  try {
    await L.until(`!!document.querySelector('[data-focus^="ch-"]')`, "каналы", 90000); await sleep(+(process.env.REST || 12000)); await slowOn(L); await L.ev(`document.querySelector('[data-focus^="ch-"]').focus()`); await sleep(800);
        const held = async (name, k, n) => { await L.ev("__f.length=0;__k.length=0;1"); const x = { key: k, code: k, windowsVirtualKeyCode: CODES[k] }; for (let i = 0; i < n; i++) { await L.send("Input.dispatchKeyEvent", { type: "keyDown", autoRepeat: i > 0, ...x }); await sleep(i ? 90 : 400); } await L.send("Input.dispatchKeyEvent", { type: "keyUp", ...x }); await sleep(900); const d = JSON.parse(await L.ev("JSON.stringify([__k[0],__f])")), f = d[1].filter((t) => t >= d[0] - 17); let long = 0, stall = 0, top = 0; for (let j = 1; j < f.length; j++) { const g = f[j] - f[j - 1]; if (g > top) top = g; if (g > 34) long++; if (g > 100) stall++; } (out[name] = out[name] || []).push({ first: f[1] - d[0], n: f.length - 1, long, stall, top }); };
    const to = async (id) => { await L.ev(`document.querySelector('[data-focus="${id}"]').focus()`); await sleep(900); if (await L.focus() !== id) throw new Error("нет " + id + " " + await L.focus()); };
    for (let c = 0; c < 4; c++) {
      await L.ev(`document.querySelector('[data-focus="nav-live"]').focus()`); await sleep(500); for (let i = 0; i < 8 && await L.focus() !== "nav-settings"; i++) await L.key("ArrowDown", 150);
      await act("открыть настройки", "Enter", 1, 1500); if (!await L.ev(`!!document.querySelector(".set-peek")`)) throw new Error("нет просмотра " + await L.focus());
      if (c === 0) { console.log(tag, motion, "переключателей в просмотре", await L.ev(`document.querySelectorAll(".set-peek .st-switch").length`), "data-look", await L.ev(`document.documentElement.getAttribute("data-look")`)); await L.shot("nastroyki-" + motion); }
      await act("по разделам с остановкой", "ArrowDown", 11, 900); await held("удержание вверх", "ArrowUp", 11);
      for (const id of ["sheet-quick", "sheet-player", "sheet-appearance"]) { await to(id); await act("открыть раздел", "Enter", 1, 900); await act("строки вниз", "ArrowDown", 5, 520); await act("назад к разделам", "Escape", 1, 900); if (await L.focus() !== id) throw new Error("не вернулись " + await L.focus()); }
      await act("закрыть настройки", "Escape", 1, 900);
    }
    if (L.errors.length) console.log(tag, "ошибки", JSON.stringify(L.errors.slice(0, 2)));
  } catch (e) { console.log(tag, motion, "ОШИБКА", e.message, L.errors.slice(0, 2)); await L.shot("err-" + motion); } finally { await L.close(); }
  for (const [k, v] of Object.entries(out)) { const t = v.length > 4 ? v : v.slice(1), n = t.reduce((a, x) => a + x.n, 0); ((all[k] = all[k] || {})[motion] = all[k][motion] || []).push({ first: med(t.map((x) => x.first)), long: 100 * t.reduce((a, x) => a + x.long, 0) / Math.max(1, n), stall: t.reduce((a, x) => a + x.stall, 0), top: med(t.map((x) => x.top)) }); }
}
for (let i = 0; i < RUNS; i++) for (const m of i % 2 ? ["imena", "novyy"] : ["novyy", "imena"]) await round(m);
for (const [k, v] of Object.entries(all)) { const say = (m, f, d = 0) => (v[m] || []).map((x) => x[f].toFixed(d)).join("/"); console.log(`== ${tag} | ${k} | первый кадр мс: имена ${say("imena", "first")} новый ${say("novyy", "first")} | самый длинный: имена ${say("imena", "top")} новый ${say("novyy", "top")} | дольше 34 мс, %: имена ${say("imena", "long", 1)} новый ${say("novyy", "long", 1)} | дольше 100: имена ${say("imena", "stall")} новый ${say("novyy", "stall")}`); }
for (const [k, v] of Object.entries(moved)) console.log(`== ${tag} | ${k} | двигалось: ${[...v].slice(0, 12).join('; ')}`);
srv.closeAllConnections?.(); srv.close(); process.exit(0);
