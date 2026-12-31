// Плеер и пульт: node hls.mjs <метка> <web|file> <папка> <zamer|bench|nuzhno>; CPU, CHROME, DPORT, STOP, RUNS
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import zlib from "node:zlib"; import { spawn, execSync } from "node:child_process"; import crypto from "node:crypto";
const [tag, kind, dirArg, stepsArg = "vremya"] = process.argv.slice(2), dir = path.resolve(dirArg), CPU = +(process.env.CPU || 1), NET = +(process.env.NET || 0), LAT = +(process.env.LAT || 0), HLS = path.resolve(process.env.HLS || "hls");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms)), PORT = 10000 + Math.floor(Math.random() * 9000), O = `http://127.0.0.1:${PORT}`;
const T = { ".html": "text/html", ".js": "text/javascript", ".chunk": "text/javascript", ".css": "text/css", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".jpg": "image/jpeg", ".woff2": "font/woff2", ".m3u8": "application/vnd.apple.mpegurl", ".ts": "video/mp2t" };
const f = (t) => new Date(t).toISOString().replace(/[-:T]/g, "").slice(0, 14) + " +0000", t0 = Math.floor(Date.now() / 36e5) * 36e5;
let g = "<tv>"; for (let i = 0; i < 60; i++) g += `<channel id="c${i}"><display-name>Канал ${i}</display-name></channel>`; for (let i = 0; i < 60; i++) for (let h = -6; h < 18; h++) g += `<programme start="${f(t0 + h * 36e5)}" stop="${f(t0 + (h + 1) * 36e5)}" channel="c${i}"><title>Передача ${i} выпуск ${h + 7}</title><desc>Описание</desc></programme>`; g += "</tv>";
const zipped = new Map(); let sent = {}, gone = null, pieces = [];
const srv = http.createServer((q, s) => {
  const p = decodeURIComponent(q.url.split("?")[0]), C = { "Access-Control-Allow-Origin": "*", "Cache-Control": "no-store" };
  if (p === "/pl.m3u") { s.writeHead(200, C); return s.end(`#EXTM3U url-tvg="${O}/g.xml"\n` + Array.from({ length: 300 }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 10}",Канал ${i}\n${O}/hls/live.m3u8?c=${i}`).join("\n")); }
  if (p === "/films.m3u") { s.writeHead(200, C); return s.end("#EXTM3U\n" + Array.from({ length: 60 }, (_, i) => `#EXTINF:-1 group-title="Кино ${i % 5}",Фильм номер ${i} (${1980 + i % 40})\n${O}/v/${i}.mp4`).join("\n")); }
  if (p === "/g.xml") { s.writeHead(200, C); return s.end(g); }
  if (p.startsWith("/hls/")) { if (/\.ts$/.test(p)) pieces.push(Date.now()); const F = path.join(HLS, path.basename(p)); if (!fs.existsSync(F)) { s.writeHead(404, C); return s.end(); } s.writeHead(200, { ...C, "Content-Type": T[path.extname(F)] }); return s.end(fs.readFileSync(F)); }
  const F = path.join(dir, p === "/" ? "index.html" : p);
  if (kind !== "web" || !F.startsWith(dir) || !fs.existsSync(F) || (gone && gone.test(p))) { s.writeHead(404, C); return s.end(); }
  const raw = fs.readFileSync(F), text = /\.(html|js|chunk|css|json|svg)$/.test(F); if (text && !zipped.has(F)) zipped.set(F, zlib.gzipSync(raw)); const b = text ? zipped.get(F) : raw;
  sent[p] = [raw.length, b.length]; s.writeHead(200, { ...C, "Content-Type": T[path.extname(F)] || "application/octet-stream", ...(text ? { "Content-Encoding": "gzip" } : {}), "Content-Length": b.length }); s.end(b);
});
await new Promise((r) => srv.listen(PORT, "127.0.0.1", r));
const UA = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/79.0.3945.79 Safari/537.36 WebAppManager";
const seedOf = (o) => `(function(){try{if(!localStorage.getItem("proba")){localStorage.setItem("proba","1");var S=function(k,v){localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v))};
${o.fresh ? "" : `S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"${O}/pl.m3u"},{id:"2",name:"Фильмы",url:"${O}/films.m3u",kind:"movies"}],activeId:"1"});S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});`}
S("skmate.settings.v1",${JSON.stringify({ language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, autoUpdate: false, metadataOn: false, preview: false, vodApart: true, motion: "off", engine: "auto", ...o.set })});["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275","skmate.quickZoom280"].forEach(function(k){S(k,"1")})}}catch(e){}
var cp=HTMLMediaElement.prototype.canPlayType;HTMLMediaElement.prototype.canPlayType=function(x){return /mpegurl/i.test(x)?(window.__own||""):cp.call(this,x)};var m=window.__m={ends:[],gaps:[],prev:0,list:0,app:0,play:0,errs:[]};window.addEventListener("error",function(e){m.errs.push(String(e.message))});window.addEventListener("unhandledrejection",function(e){m.errs.push("p:"+String(e.reason))});
window.addEventListener("keydown",function(){requestAnimationFrame(function(){setTimeout(function(){m.ends.push(Date.now())},0)})},true);var tick=function(){var n=performance.now();if(m.list&&m.prev&&n-m.prev>150)m.gaps.push([Math.round(m.prev),Math.round(n-m.prev)]);m.prev=n;var a=document.getElementById("app");if(!m.app&&a&&a.firstChild)m.app=n;if(!m.list&&document.querySelector('[data-focus^="ch-"]'))m.list=n;if(m.press&&!m.play){var v=document.querySelectorAll("video");for(var i=0;i<v.length;i++)if(v[i].currentTime>0&&v[i].readyState>2)m.play=n}requestAnimationFrame(tick)};requestAnimationFrame(tick)})();`;
const CODES = { Enter: 13, Escape: 27, ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40 };
async function open(o = {}) {
  const prof = fs.mkdtempSync(path.join(process.cwd(), "prof-")), DP = process.env.DPORT; sent = {};
  const cp = spawn(process.env.CHROME || "google-chrome", ["--headless=new", "--no-sandbox", `--remote-debugging-port=${DP || 0}`, `--user-data-dir=${prof}`, "--no-first-run", "--mute-audio", "--disable-features=BuiltInHlsPlayer,BuiltinHlsPlayer,HlsPlayer,BuiltInHlsMP4,NativeHls", "--autoplay-policy=no-user-gesture-required", "--allow-file-access-from-files", "--disable-web-security", "--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1", "--window-size=1920,1080", "about:blank"], { stdio: "ignore" });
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
  await send("Runtime.enable"); await send("Page.enable"); await send("Network.enable"); await send("Network.setUserAgentOverride", { userAgent: o.w ? "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36" : UA }); if (o.w) await send("Emulation.setTouchEmulationEnabled", { enabled: true, maxTouchPoints: 5 });
  await send("Emulation.setDeviceMetricsOverride", { width: o.w || 1920, height: o.h || 1080, deviceScaleFactor: 1, mobile: !!o.w, fitWindow: false });
  const src = seedOf(o); const put = await send("Page.addScriptToEvaluateOnNewDocument", { source: src + (o.js || "") }); if (put.error || put.code) await send("Page.addScriptToEvaluateOnLoad", { scriptSource: src + (o.js || "") });
  if (CPU > 1) await send("Emulation.setCPUThrottlingRate", { rate: CPU });
  if (NET) await send("Network.emulateNetworkConditions", { offline: false, latency: LAT, downloadThroughput: NET * 125, uploadThroughput: NET * 125 });
  await send("Page.navigate", { url: kind === "web" ? O + "/" : "file://" + path.join(dir, "index.html") });
  const close = async () => { try { await Promise.race([send("Browser.close"), sleep(1500)]); } catch {} cp.kill("SIGKILL"); if (DP) try { execSync(process.env.STOP, { stdio: "ignore" }); } catch {} await sleep(500); try { fs.rmSync(prof, { recursive: true, force: true, maxRetries: 5 }); } catch {} };
  return { send, ev, until, key, shot, errors, asked, close, focus: () => ev(`(function(){var e=document.activeElement;return e?(e.getAttribute("data-focus")||e.className||e.tagName):""})()`) };
}
const CH = `!!document.querySelector('[data-focus^="ch-"]')`, click = (id) => `(function(){var e=document.querySelector('[data-focus="${id}"]');if(!e)return false;e.click();return true})()`;
const med = (a) => { const b = a.filter((x) => x != null).sort((x, y) => x - y); return b.length ? b[Math.floor((b.length - 1) / 2)] : null; };
// Каждые полсекунды и с передышками до 5 с: одинаково в каждом проходе.
const RITM = { chasto: Array(60).fill(500), pauzy: [400, 400, 500, 500, 500, 500, 2000, 400, 400, 400, 3000, 500, 500, 500, 1500, 500, 500, 4000, 400, 400, 400, 400, 2800, 500, 500, 500, 3300, 500, 500, 5000, 400, 400] };
const meshok = `(function(){var t=performance.now(),x=0;for(var i=0;i<3e7;i++)x=(x+i*7)%1000003;return Math.round(performance.now()-t)})()`;
const press = async (L, ritm) => { const sends = []; await L.ev(`document.querySelector('[data-focus^="ch-"]').focus();__m.ends=[];0`); let i = 0; for (const ms of ritm) { const k = Math.floor(i++ / 4) % 2 ? "ArrowUp" : "ArrowDown", x = { key: k, code: k, windowsVirtualKeyCode: CODES[k] }; sends.push(Date.now()); void L.send("Input.dispatchKeyEvent", { type: "keyDown", ...x }); void L.send("Input.dispatchKeyEvent", { type: "keyUp", ...x }); await sleep(ms); }
  await sleep(1500); const ends = await L.ev("__m.ends"); return { n: sends.length, got: ends.length, ms: sends.map((s, j) => (ends[j] ? ends[j] - s : null)) }; };
const kanal = async (L) => { pieces = []; await L.ev(`__m.play=0;__m.press=performance.now();window.__t=Date.now();document.querySelector('[data-focus^="ch-"]').click();0`); const t = await L.ev("window.__t"); let play = null; try { await L.until("__m.play>0", "картинка", 40000); play = Math.round(await L.ev("__m.play-__m.press")); } catch { await L.shot("net-kartinki"); } return { play, piece: pieces.length ? pieces[0] - t : null }; };
const OTM = `({eval:window.__hlsEval?Math.round(window.__hlsEval):null,run:window.__hlsRun?Math.round(window.__hlsRun):null,list:Math.round(__m.list),gaps:__m.gaps.slice().sort(function(a,b){return b[1]-a[1]}).slice(0,4)})`;
const steps = {
  async zamer() {
    const all = {};
    for (let n = 0; n < +(process.env.RUNS || 5); n++) for (const v of ["chasto", "pauzy", "srazu", "pokoy"]) {
      const L = await open(); try {
        await L.until(CH, "каналы", 120000); let o = null; if (RITM[v]) { o = await press(L, RITM[v]); await sleep(1000); } else await sleep(v === "srazu" ? 300 : 12000);
        const h = await L.ev(OTM), k = await kanal(L), row = { otvet: o ? Math.max(...o.ms.map((x) => x ?? 0)) : null, dolgih: o ? o.ms.filter((x) => x > 200).length : null, dva: o ? o.ms.slice().sort((a, b) => b - a).slice(0, 3) : null, sbylos: o ? `${o.got}/${o.n}` : null, ...k, ...h, temp: await L.ev(meshok) };
        (all[v] ??= []).push(row); console.log(`   ${tag} ${n + 1} ${v} ${JSON.stringify(row)}`); if (L.errors.length) console.log("   ошибки", JSON.stringify(L.errors.slice(0, 2)));
      } catch (e) { console.log(tag, "ОШИБКА", v, e.message, L.errors.slice(0, 2)); await L.shot("err-" + v); } finally { await L.close(); }
    }
    for (const [v, r] of Object.entries(all)) console.log(`== ${tag} ${v}: ${r[0].otvet != null ? `самый долгий ответ медиана ${med(r.map((x) => x.otvet))}, худший ${Math.max(...r.map((x) => x.otvet))}, все ${r.map((x) => x.otvet).join()}; ` : ""}первый кадр медиана ${med(r.map((x) => x.play))}, все ${r.map((x) => x.play).join()}; первый кусок ${med(r.map((x) => x.piece))}; пробег цикла ${med(r.map((x) => x.temp))} мс`);
    fs.writeFileSync(`${tag}.json`, JSON.stringify(all));
  },
  /** Разбор и запуск файла hls в самом движке: как есть, со скобками вокруг тела, лёгкая сборка (UMD, для сравнения полная UMD). */
  async bench() {
    const file = fs.readdirSync(path.join(dir, "assets")).find((n) => /^hls-legacy-.*\.chunk$/.test(n)), code = fs.readFileSync(path.join(dir, "assets", file), "utf8");
    const i = code.search(/execute:\s*\(?function\s*\(\)\s*\{/), head = code.slice(0, 260).replace(/\n/g, " "), end = code.slice(-120); console.log(`   начало ${head}\n   конец ${end}`);
    const VAR = { "как есть": code }; const p = skobki(code); if (p) VAR["тело в скобках"] = p; else console.log("   скобки не поставлены", i);
    for (const n of ["hls.min.js", "hls.light.min.js"]) VAR[n] = fs.readFileSync(path.join(process.env.HLSDIST, n), "utf8");
    const L = await open(); try { await L.until(CH, "каналы", 120000); await sleep(12000); const out = {};
      for (let n = 0; n < 5; n++) for (const [k, c] of Object.entries(VAR)) { const src = `(function(){var R=null,S=window.System;window.System={register:function(a,b){R=b||a}};var t0=performance.now();try{(0,eval)(${JSON.stringify(c + "\n//" + n + k)})}finally{window.System=S}var t1=performance.now(),err="";if(R)try{var d=R(function(a){return a},{meta:{url:location.href},import:function(){}});d.execute()}catch(e){err=String(e)}return{razbor:Math.round(t1-t0),zapusk:Math.round(performance.now()-t1),err:err}})()`; const r = await L.ev(src); (out[k] ??= []).push(r); await sleep(300); }
      for (const [k, r] of Object.entries(out)) console.log(`== ${tag} файл плеера, ${k}, ${VAR[k].length} зн: разбор ${med(r.map((x) => x.razbor))}, запуск ${med(r.map((x) => x.zapusk))}, вместе ${med(r.map((x) => x.razbor + x.zapusk))} мс ${r[0].err}`); } catch (e) { console.log(tag, "ОШИБКА bench", e.message); } finally { await L.close(); }
  },
  /** Когда плеер не нужен, его не запускают; когда может понадобиться, только скачивают (сайт). */
  async nuzhno() {
    const mem = (id) => `;localStorage.setItem("skmate.engineFor.v1",JSON.stringify({"${O}/hls/live.m3u8":"${id}","${O}/hls/a.m3u8":"${id}","${O}/hls/b.m3u8":"${id}"}));`;
    for (const [name, js, want] of [["движок сам не умеет", "", [1, 1]], ["умеет, ещё не играл", `;window.__own="maybe";`, [kind === "web" ? 1 : 0, 0]], ["умеет и играл сам", `;window.__own="maybe";` + mem("native"), [0, 0]], ["играл плеер Samsung", `;window.__own="maybe";` + mem("avplay>avplay>" + Math.floor(Date.now() / 864e5)), [0, 0]], ["играл hls", `;window.__own="maybe";` + mem("hlsjs"), [1, 1]]]) {
      const L = await open({ js }); try { await L.until(CH, "каналы", 120000); await sleep(9000); const got = L.asked.filter((n) => /^hls-.*\.(js|chunk)$/.test(n)).length, run = await L.ev("!!(window.__hlsEval||window.__hlsRun)"), ok = (!!got === !!want[0]) && run === !!want[1]; const k = await kanal(L); console.log(`== ${ok ? "ДА " : "НЕТ"} ${tag} ${name}: файл запрошен ${got}, запущен ${run}; канал ${k.play} мс, ошибки ${JSON.stringify(L.errors.slice(0, 2))}`); } catch (e) { console.log(`== НЕТ ${tag} ${name}: ${e.message}`); } finally { await L.close(); }
    }
  },
};
/** Обе обёртки в скобках: движок разбирает тело один раз, а не трижды. */
function skobki(code) {
  const c = code.replace(/\s*;?window\.__hlsEval=performance\.now\(\);?\s*$/, ""), m = /System\.register\((\[[^\]]*\]),\s*(function\s*\([^)]*\)\s*\{[^{}]*?return\s*\{[^]*?execute:\s*)(function\s*\(\)\s*\{)/.exec(c), t = /\}\s*\}\s*\}\s*\)\s*(?:\}\(\)\s*)?;?\s*$/.exec(c); if (!m || !t) return null;
  const outer = m.index + m[0].length - m[2].length - m[3].length, inner = m.index + m[0].length - m[3].length, at = t.index + 1, close = c.indexOf(")", at);
  return c.slice(0, outer) + "(" + c.slice(outer, inner) + "(" + c.slice(inner, at) + ")" + c.slice(at, close) + ")" + c.slice(close);
}
for (const s of stepsArg.split(",")) await steps[s]();
srv.closeAllConnections?.(); srv.close(); process.exit(0);
