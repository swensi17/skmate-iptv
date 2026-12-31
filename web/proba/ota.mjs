// Обновление по воздуху: node ota.mjs <метка> <web|file> <папка пакета или сайта> <шаги>; выложенные сборки в $VYL/{B,C,X}. OLD=1: старая линия.
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import zlib from "node:zlib"; import { spawn, execSync } from "node:child_process"; import crypto from "node:crypto";
const [tag, kind, dirArg, stepsArg = "vremya"] = process.argv.slice(2), dir = path.resolve(dirArg), CPU = +(process.env.CPU || 1), NET = +(process.env.NET || 0), LAT = +(process.env.LAT || 0), HLS = path.resolve(process.env.HLS || "hls");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms)), PORT = 8900 + Math.floor(Math.random() * 90), O = `http://127.0.0.1:${PORT}`;
const T = { ".html": "text/html", ".js": "text/javascript", ".chunk": "text/javascript", ".css": "text/css", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".jpg": "image/jpeg", ".woff2": "font/woff2", ".m3u8": "application/vnd.apple.mpegurl", ".ts": "video/mp2t" };
const f = (t) => new Date(t).toISOString().replace(/[-:T]/g, "").slice(0, 14) + " +0000", t0 = Math.floor(Date.now() / 36e5) * 36e5;
let g = "<tv>"; for (let i = 0; i < 60; i++) g += `<channel id="c${i}"><display-name>Канал ${i}</display-name></channel>`; for (let i = 0; i < 60; i++) for (let h = -6; h < 18; h++) g += `<programme start="${f(t0 + h * 36e5)}" stop="${f(t0 + (h + 1) * 36e5)}" channel="c${i}"><title>Передача ${i} выпуск ${h + 7}</title><desc>Описание</desc></programme>`; g += "</tv>";
const zipped = new Map(); let sent = {}, gone = null;
// skmate.uz по http приходит сюда (по https не отвечает, как на старых ТВ); swensi17.github.io не отвечает.
const VYL = path.resolve(process.env.VYL || "vyl"), OLD = !!process.env.OLD; let site = null, sbor = null; const f0 = () => ({ corrupt: null, cut: null, delay: 0, got: [] }); let ota = f0();
let webdir = dir, netGida = false, gidov = 0;
async function vydat(q, s, p, C) {
  const F = path.join(VYL, site || "нет", p); if (!site || !fs.existsSync(F)) { s.writeHead(404, C); return s.end(); }
  let b = fs.readFileSync(F); if (/update(-old)?\.json$/.test(p)) { s.writeHead(200, C); return s.end(b); }
  ota.got.push(p.split("/").pop()); if (ota.delay) await sleep(ota.delay);
  if (ota.corrupt && ota.corrupt(p)) { b = Buffer.from(b); b[b.length >> 1] ^= 1; }
  s.writeHead(200, { ...C, "Content-Length": b.length }); if (ota.cut && ota.cut(p)) { s.write(b.subarray(0, b.length >> 1)); await sleep(200); return s.destroy(); } s.end(b);
}
const srv = http.createServer((q, s) => {
  const p = decodeURIComponent(q.url.split("?")[0]), C = { "Access-Control-Allow-Origin": "*", "Cache-Control": "no-store" };
  if (/^skmate\.uz/.test(q.headers.host || "")) return vydat(q, s, p, C);
  if (kind === "web") C["Cache-Control"] = "max-age=600"; // как GitHub Pages
  if (p === "/msx.html") { s.writeHead(200, { ...C, "Content-Type": "text/html" }); return s.end(`<body style="margin:0"><iframe id="m" src="/?msx=1&b=1" style="border:0;width:1920px;height:1080px"></iframe>`); }
  if (p === "/pl.m3u") { s.writeHead(200, C); return s.end(`#EXTM3U url-tvg="${O}/g.xml"\n` + Array.from({ length: 300 }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 10}",Канал ${i}\n${O}/hls/live.m3u8?c=${i}`).join("\n")); }
  if (p === "/films.m3u") { s.writeHead(200, C); return s.end("#EXTM3U\n" + Array.from({ length: 60 }, (_, i) => `#EXTINF:-1 group-title="Кино ${i % 5}",Фильм номер ${i} (${1980 + i % 40})\n${O}/v/${i}.mp4`).join("\n")); }
  if (p === "/g.xml") { if (netGida) { s.writeHead(404, C); return s.end(); } gidov++; s.writeHead(200, C); return s.end(g); }
  if (p.startsWith("/hls/")) { const F = path.join(HLS, path.basename(p)); if (!fs.existsSync(F)) { s.writeHead(404, C); return s.end(); } s.writeHead(200, { ...C, "Content-Type": T[path.extname(F)] }); return s.end(fs.readFileSync(F)); }
  const F = path.join(webdir, p === "/" ? "index.html" : p);
  if (kind !== "web" || !F.startsWith(webdir) || !fs.existsSync(F) || (gone && gone.test(p))) { s.writeHead(404, { "Access-Control-Allow-Origin": "*" }); return s.end(); }
  const raw = fs.readFileSync(F), text = /\.(html|js|chunk|css|json|svg)$/.test(F); if (text && !zipped.has(F)) zipped.set(F, zlib.gzipSync(raw)); const b = text ? zipped.get(F) : raw;
  sent[p] = [raw.length, b.length]; s.writeHead(200, { ...C, "Content-Type": T[path.extname(F)] || "application/octet-stream", ...(text ? { "Content-Encoding": "gzip" } : {}), "Content-Length": b.length }); s.end(b);
});
await new Promise((r) => srv.listen(PORT, "127.0.0.1", r));
const UA = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/79.0.3945.79 Safari/537.36 WebAppManager";
const seedOf = (o) => `(function(){try{if(!localStorage.getItem("proba")){localStorage.setItem("proba","1");var S=function(k,v){localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v))};
${o.fresh ? "" : `S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"${O}/pl.m3u"},{id:"2",name:"Фильмы",url:"${O}/films.m3u",kind:"movies"}],activeId:"1"});S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});`}
S("skmate.settings.v1",${JSON.stringify({ language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, autoUpdate: false, metadataOn: false, preview: false, vodApart: true, motion: "off", engine: "hls", ...o.set })});["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275","skmate.quickZoom280"].forEach(function(k){S(k,"1")})}}catch(e){}
var cp=HTMLMediaElement.prototype.canPlayType;HTMLMediaElement.prototype.canPlayType=function(x){return /mpegurl/i.test(x)?"":cp.call(this,x)};var m=window.__m={list:0,app:0,play:0,errs:[]};window.addEventListener("error",function(e){m.errs.push(String(e.message))});window.addEventListener("unhandledrejection",function(e){m.errs.push("p:"+String(e.reason))});
var tick=function(){var n=performance.now(),a=document.getElementById("app");if(!m.app&&a&&a.firstChild)m.app=n;if(!m.list&&document.querySelector('[data-focus^="ch-"]'))m.list=n;if(m.press&&!m.play){var v=document.querySelectorAll("video");for(var i=0;i<v.length;i++)if(v[i].currentTime>0&&v[i].readyState>2)m.play=n}requestAnimationFrame(tick)};requestAnimationFrame(tick)})();`;
const CODES = { Enter: 13, Escape: 27, ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40 };
async function open(o = {}) {
  const prof = o.prof || fs.mkdtempSync(path.join(process.cwd(), "prof-")), DP = process.env.DPORT; sent = {};
  try { for (const n of ["DevToolsActivePort", "SingletonLock", "SingletonSocket", "SingletonCookie"]) fs.rmSync(path.join(prof, n), { force: true }); } catch {}
  const cp = spawn(process.env.CHROME || "google-chrome", ["--headless=new", "--no-sandbox", `--remote-debugging-port=${DP || 0}`, `--user-data-dir=${prof}`, "--no-first-run", "--mute-audio", "--disable-features=BuiltInHlsPlayer,BuiltinHlsPlayer,HlsPlayer,BuiltInHlsMP4,NativeHls,LocalNetworkAccessChecks,PrivateNetworkAccessChecks", "--autoplay-policy=no-user-gesture-required", "--allow-file-access-from-files", "--disable-web-security", `--host-resolver-rules=MAP skmate.uz:80 127.0.0.1:${PORT} , MAP skmate.uz:443 127.0.0.1:1 , MAP swensi17.github.io 127.0.0.1:1 , MAP * ~NOTFOUND , EXCLUDE 127.0.0.1`, "--window-size=1920,1080", "about:blank"], { stdio: "ignore" });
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
  await send("Page.navigate", { url: kind === "web" ? O + (o.at || "/") : "file://" + path.join(dir, "index.html") });
  const close = async (ostavit) => { if (ostavit !== "сразу") await sleep(DP ? 7000 : 1500); try { if (ostavit === "сразу") cp.kill("SIGKILL"); else await Promise.race([send("Browser.close"), sleep(1500)]); } catch {} cp.kill("SIGKILL"); if (DP) try { execSync(process.env.STOP, { stdio: "ignore" }); } catch {} await sleep(500); if (!ostavit) try { fs.rmSync(prof, { recursive: true, force: true, maxRetries: 5 }); } catch {} };
  return { prof, send, ev, until, key, shot, errors, asked, close, focus: () => ev(`(function(){var e=document.activeElement;return e?(e.getAttribute("data-focus")||e.className||e.tagName):""})()`) };
}
const CH = `!!document.querySelector('[data-focus^="ch-"]')`, click = (id) => `(function(){var e=document.querySelector('[data-focus="${id}"]');if(!e)return false;e.click();return true})()`;
const KEY = OLD ? "skmate.ota.old.v1" : "skmate.ota.v1", V = { B: "2.9.33", X: "2.9.34", C: "2.9.35", P: process.env.PV || "пакет" };
const ST = `(JSON.parse(localStorage.getItem("${KEY}")||"{}"))`, VER = `(window.__versiya||"пакет")`;
const manOf = (x) => JSON.parse(JSON.parse(fs.readFileSync(path.join(VYL, x, `update${OLD ? "-old" : ""}.json`), "utf8")).payload), buildOf = (x) => manOf(x).build;
let plokho = 0; const say = (ok, t) => { if (!ok) plokho++; console.log(`== ${ok ? "ДА " : "НЕТ"} ${tag} ${t}`); };
const wv = (L, e) => L.ev(e);
/** Обещание в старом движке: ответ через window. */
const wait = async (L, code, ms = 60000) => { await L.ev(`(function(){window.__r=null;(${code})(function(v){window.__r=JSON.stringify(v===undefined?null:v)});})()`); await L.until("window.__r!==null", "ответ страницы", ms); return JSON.parse(await L.ev("window.__r")); };
const reload = async (L) => { await L.ev("window.__byla=1"); L.errors.length = 0; await L.send("Page.reload", {}); await L.until("!window.__byla&&document.readyState==='complete'", "перезапуск", 60000); };
const ready = (L, v, ms = 90000) => L.until(`${VER}===${JSON.stringify(V[v])}&&${CH}`, `сборка ${v} с каналами`, ms);
const kandidat = (L, x, ms = 240000) => L.until(`((${ST}.candidate||{}).build||0)>=${buildOf(x)}||((${ST}.current||{}).build||0)>=${buildOf(x)}`, "сборка " + x + " скачана", ms);
/** Всё, что держит ТВ: сборка -> число файлов. */
const kept = (L) => wait(L, `function(done){var r=indexedDB.open("skmate-ota",1);r.onsuccess=function(){var d=r.result,o={},c=d.transaction("files").objectStore("files").openCursor();c.onsuccess=function(){var k=c.result;if(!k){d.close();done(o);return}var b=String(k.key).split("/")[0];o[b]=(o[b]||0)+1;k.continue()}};r.onerror=function(){done({})}}`);
/** Суммы хранимых файлов сборки: сколько сошлось. */
const summy = (L, x) => { const m = manOf(x); return wait(L, `function(done){var m=${JSON.stringify(m.files)},n=Object.keys(m),bad=[],i=0,r=indexedDB.open("skmate-ota",1);r.onsuccess=function(){var d=r.result;(function next(){if(i>=n.length){d.close();done({all:n.length,bad:bad});return}var f=n[i++],g=d.transaction("files").objectStore("files").get("${m.build}/"+f);g.onsuccess=function(){if(!g.result){bad.push("нет "+f);next();return}var fr=new FileReader();fr.onload=function(){if(window.__skmateShell.sha256(fr.result)!==m[f].sha256)bad.push(f);next()};fr.readAsArrayBuffer(g.result)}})()}}`, 240000); };
/** Каждый поздний кусок сборки отдаётся оболочкой и исполняется. */
const kuski = (L, x) => { const names = Object.keys(manOf(x).files).filter((n) => /\.chunk$/.test(n)); return wait(L, `function(done){var n=${JSON.stringify(names)},bad=[],i=0;(function next(){if(i>=n.length){done({all:n.length,bad:bad});return}var f=n[i++];System["import"]("./assets/"+f).then(next,function(e){bad.push(f+": "+e);next()})})()}`, 240000); };
const LOST = `(function(){var e=document.querySelector(".view-lost");return e?e.innerText.replace(/\\s+/g," "):""})()`;
const nav = async (L, id) => { if (await L.ev(click("nav-" + id))) return true; await L.ev(`(function(){var b=[].slice.call(document.querySelectorAll('[data-focus]')).filter(function(e){return /more|menu/.test(e.getAttribute('data-focus'))})[0];b&&b.click()})()`); await sleep(600); return L.ev(click("nav-" + id)); };
const EKR = [["guide", `!!document.querySelector('[data-focus="guide-grid"],[class*="gc-"]')`], ["movies", `!!document.querySelector(".poster")`], ["search", `!!document.querySelector('input,[data-focus^="search"],[class*="search"]')`], ["kino", null], ["settings", `!!document.querySelector(".st-sheet [data-focus]")`]];
/** Экраны по одному; возвращает, какие не открылись. */
async function ekrany(L, what, snim) {
  const bad = [], ok = []; for (const [id, sel] of EKR) { try { if (!await nav(L, id)) { bad.push(id + ": нет в меню"); continue; } if (sel) await L.until(`${sel}||${LOST}!==""`, id, 25000); else await sleep(3500); const l = await L.ev(LOST); if (l) bad.push(`${id}: ${l}`); else ok.push(id); } catch (e) { bad.push(`${id}: ${e.message}`); } if (snim) await L.shot(snim + "-" + id); if (id === "settings") { await L.key("Escape"); await L.key("Escape"); } }
  say(!bad.length, `${what}: экраны ${ok.join()}${bad.length ? "; НЕ открылись " + bad.join(" | ") : ""}; ошибки ${JSON.stringify(L.errors.concat(await L.ev("__m.errs")).slice(0, 3))}`); return bad;
}
async function kanal(L, what) {
  if (process.env.NOPLAY) return; await nav(L, "live"); await L.until(CH, "каналы");
  try { await L.ev(`document.querySelector('[data-focus^="ch-"]').click();__m.play=0;__m.press=performance.now()`); const ms = await L.until("__m.play>0", "картинка", 40000); say(true, `${what}: канал играет, ${ms} мс`); } catch (e) { say(false, `${what}: ${e.message}`); await L.shot("kanal-err"); }
}
const oshibka = (L) => L.ev(`localStorage.getItem("skmate.ota.error")||""`);
const shag = async (name, f) => { site = null; ota = f0(); console.log(`-- ${tag}: ${name}`); const Ls = []; const start = async (o) => { const L = await open(o); Ls.push(L); return L; }; try { await f(start); } catch (e) { say(false, `${name}: ${e.message}`); const L = Ls[Ls.length - 1]; if (L) try { console.log("   состояние", await L.ev(`localStorage.getItem("${KEY}")`), "ошибка", await oshibka(L), "версия", await L.ev(VER), JSON.stringify(L.errors.slice(0, 3))); await L.shot("oshibka-" + name.replace(/[^а-яa-z0-9]+/gi, "-")); } catch {} } finally { for (const L of Ls) try { await L.close(); } catch {} } };
const HELD = 24000;
/** Поток гида: родной, без Worker, отказ при создании, ошибка сразу, молчит. */
const POTOK = (kak) => `;(function(){var w=window.__w={sozdan:[],pisem:0,oshibok:[]},P=window.Worker,kak="${kak}";
if(kak==="net"){try{delete window.Worker}catch(e){}window.Worker=undefined;return}
window.Worker=function(u,o){w.sozdan.push(String(u).slice(0,5));if(kak==="otkaz")throw new Error("нельзя");
if(kak==="oshibka"){var x={postMessage:function(){},terminate:function(){},addEventListener:function(){}};setTimeout(function(){x.onerror&&x.onerror({message:"не запустился"})},50);return x}
if(kak==="molchit")return{postMessage:function(){},terminate:function(){},addEventListener:function(){}};
var y=o?new P(u,o):new P(u);y.addEventListener("message",function(){w.pisem++});y.addEventListener("error",function(e){w.oshibok.push(String(e.message))});return y}})();`;
const GIDEST = `/выпуск \\d/.test(document.body.innerText)`;
async function gidGotov(L, kak, what) { let ms = null; try { ms = await L.until(GIDEST, "передачи в списке", 90000); } catch {} await sleep(1500); const w = await L.ev("window.__w"), rodnoy = kak === "rodnoy"; say(ms !== null && (rodnoy ? w.sozdan.length === 1 && w.pisem > 5 && !w.oshibok.length : true), `${what}, поток ${kak}: ${ms === null ? "гида НЕТ" : `гид в списке за ${Math.round(ms / 100) / 10} с`}, создан ${JSON.stringify(w.sozdan)}, писем ${w.pisem}, ошибок ${JSON.stringify(w.oshibok)}, гид запрошен ${gidov}`); await L.shot("potok-" + kak); }
const steps = {
  /** Поток гида в пакете как есть. */
  async paket() { for (const kak of ["rodnoy", "net", "otkaz", "oshibka", "molchit"]) await shag("пакет, поток " + kak, async (start) => { netGida = false; gidov = 0; const L = await start({ js: POTOK(kak) }); await L.until(CH, "каналы"); await gidGotov(L, kak, "пакет"); }); },
  /** Поток гида в сборке, пришедшей по воздуху: до неё гида нет. */
  async potok() {
    const m = manOf("B"), svoi = Object.keys(m.files).filter((n) => /guide\.worker/.test(n)); say(svoi.length === 1, `в подписанном списке обновления: ${svoi.map((n) => `${n}, ${m.files[n].size} байт`).join()}`);
    for (const kak of ["rodnoy", "net", "otkaz", "oshibka", "molchit"]) await shag("обновление, поток " + kak, async (start) => {
      netGida = true; gidov = 0; site = "B"; const L = await start({ js: POTOK(kak) }); await ready(L, "P"); await kandidat(L, "B"); const s = await summy(L, "B"); say(!s.bad.length, `суммы: сошлось ${s.all - s.bad.length} из ${s.all}`); netGida = false; await reload(L); await ready(L, "B"); await gidGotov(L, kak, "после обновления");
    });
  },
  /** 1 и 3: пакет -> B -> C -> назад на B. */
  async obnova() {
    await shag("обновление, следующая версия, откат", async (start) => {
      site = "B"; const L = await start(); await ready(L, "P"); const t = await kandidat(L, "B"); say(await L.ev(VER) === V.P, `прошлая сборка работает, пока новая скачивается; скачана за ${Math.round(t / 1000)} с, запросов файлов ${ota.got.length} из ${Object.keys(manOf("B").files).length}`);
      const s = await summy(L, "B"); say(!s.bad.length, `суммы: сошлось ${s.all - s.bad.length} из ${s.all} ${s.bad.join()}`);
      await reload(L); await ready(L, "B"); say(true, "после перезапуска работает B"); await L.shot("B");
      await ekrany(L, "B", "B"); await kanal(L, "B");
      const k = await kuski(L, "B"); say(!k.bad.length, `B: поздних кусков исполнено ${k.all - k.bad.length} из ${k.all} ${k.bad.slice(0, 3).join(" | ")}`);
      await sleep(HELD); say(await L.ev(`${ST}.current.build`) === buildOf("B"), "B закреплена через 20 с");
      if (!OLD) { await L.ev(`(function(){var s=JSON.parse(localStorage.getItem("skmate.settings.v1"));s.language="en";localStorage.setItem("skmate.settings.v1",JSON.stringify(s))})()`); await reload(L); await ready(L, "B"); say(/Guide|Search|Home/.test(await L.ev("document.body.innerText")) && await L.ev("document.documentElement.lang") === "en", "B: английский открылся из хранилища"); await L.ev(`(function(){var s=JSON.parse(localStorage.getItem("skmate.settings.v1"));s.language="ru";localStorage.setItem("skmate.settings.v1",JSON.stringify(s))})()`); }
      // Следующая версия приходит, пока B открыта и её экраны ещё не читались.
      site = "C"; ota = f0(); await reload(L); await ready(L, "B"); await kandidat(L, "C"); say(await L.ev(VER) === V.B, "C скачана, на экране B");
      await sleep(Math.max(0, HELD - 8000)); console.log("   хранится", JSON.stringify(await kept(L))); await ekrany(L, "B, когда C уже скачана"); await kanal(L, "B, когда C уже скачана");
      await reload(L); await ready(L, "C"); await ekrany(L, "C"); await kanal(L, "C"); await sleep(HELD);
      const st = JSON.parse(await L.ev(`localStorage.getItem("${KEY}")`)), kp = await kept(L); say(st.current?.build === buildOf("C") && st.previous?.build === buildOf("B") && kp[buildOf("B")] === Object.keys(manOf("B").files).length + 1 && kp[buildOf("C")] === Object.keys(manOf("C").files).length + 1, `C в работе, B хранится целиком для отката: ${JSON.stringify(kp)}`);
      // Откат: та же запись, что делает кнопка (rollback.ts), сайт недоступен.
      site = null; await L.ev(`(function(){var s=${ST};var bad=s.bad.concat(${buildOf("C")});localStorage.setItem("skmate.ota.left",JSON.stringify(bad));localStorage.setItem("${KEY}",JSON.stringify({current:s.previous,previous:null,candidate:null,tries:0,bad:bad}))})()`);
      await reload(L); await ready(L, "B"); await ekrany(L, "после отката на B без сети"); site = "C"; ota = f0(); await reload(L); await ready(L, "B"); await sleep(15000); say(!ota.got.length && !await L.ev(`(${ST}.candidate||null)`), "отменённая C сама не возвращается");
    });
  },
  /** Приложение само ставит найденное (как у зрителей по умолчанию). */
  async samo() {
    await shag("обновление само", async (start) => { site = "B"; const L = await start({ set: { updateOnStart: true, autoUpdate: true } }); await ready(L, "P"); const t = await L.until(`${VER}===${JSON.stringify(V.B)}&&${CH}`, "само перешло на B", 300000); say(true, `само скачало и перешло на B за ${Math.round(t / 1000)} с`); await ekrany(L, "B, само"); });
    await shag("первый запуск: условия и мастер", async (start) => { site = "B"; const L = await start({ fresh: true }); await L.until(`!!document.querySelector(".terms")`, "условия"); await kandidat(L, "B"); await reload(L); await L.until(`${VER}===${JSON.stringify(V.B)}&&!!document.querySelector(".terms")`, "условия в B"); await sleep(1500); await L.ev(click("terms-accept")); await L.until(`!!document.querySelector(".sw-col [data-focus]")`, "мастер", 20000); say(true, "B: условия и мастер открылись"); });
  },
  /** 2: обрывы, битый кусок, место. */
  async sboi() {
    await shag("выключение посреди скачивания", async (start) => {
      site = "B"; ota.delay = 400; let L = await start(); await ready(L, "P"); const all = Object.keys(manOf("B").files).length; const t = Date.now(); while (ota.got.length < 20 && Date.now() - t < 60000) await sleep(100); const n = ota.got.length; await L.close("сразу"); site = null;
      const L2 = await start({ prof: L.prof }); await ready(L2, "P"); say(!await L2.ev(`(${ST}.candidate||null)`), `выключен на ${n}-м файле из ${all}: снова рабочая прошлая версия, недокачанная не записана`); await ekrany(L2, "прошлая версия после обрыва, без сети");
      site = "B"; ota = f0(); await reload(L2); await ready(L2, "P"); await kandidat(L2, "B"); say(ota.got.length <= all, `докачано: запрошено ${ota.got.length} из ${all}`); const s = await summy(L2, "B"); say(!s.bad.length, `суммы после докачки ${s.all - s.bad.length} из ${s.all} ${s.bad.join()}`); await reload(L2); await ready(L2, "B"); await ekrany(L2, "B после докачки");
    });
    await shag("связь рвётся на одном файле", async (start) => {
      site = "B"; const victim = Object.keys(manOf("B").files).filter((n) => /\.(chunk|js)$/.test(n))[10]; ota.cut = (p) => p.endsWith(victim); const L = await start(); await ready(L, "P"); await L.until(`(localStorage.getItem("skmate.ota.error")||"")!==""`, "запись об обрыве", 60000); say(!await L.ev(`(${ST}.candidate||null)`), `обрыв на ${victim}: не записана, причина «${await oshibka(L)}»`);
      await reload(L); await ready(L, "P"); await ekrany(L, "прошлая версия, пока связь рвётся"); ota.cut = null; await reload(L); await ready(L, "P"); await kandidat(L, "B"); await reload(L); await ready(L, "B"); say(true, "связь вернулась: B встала");
    });
    await shag("один битый кусок на сайте", async (start) => {
      site = "B"; const victim = Object.keys(manOf("B").files).filter((n) => /\.(chunk|js)$/.test(n))[5]; ota.corrupt = (p) => p.endsWith(victim); const L = await start(); await ready(L, "P"); await L.until(`(localStorage.getItem("skmate.ota.error")||"")!==""`, "запись о битом", 60000); say(!await L.ev(`(${ST}.candidate||null)`), `битый ${victim}: не записана, причина «${await oshibka(L)}»`);
      await reload(L); await ready(L, "P"); say(true, "после перезапуска рабочая прошлая версия"); ota.corrupt = null; await reload(L); await ready(L, "P"); await kandidat(L, "B"); await reload(L); await ready(L, "B"); say(true, "исправленный файл: B встала");
    });
    await shag("подпись чужая", async (start) => { site = "Z"; const L = await start(); await ready(L, "P"); await sleep(20000); say(!ota.got.length && !await L.ev(`(${ST}.candidate||null)`), `чужая подпись: файлов запрошено ${ota.got.length}, работает ${await L.ev(VER)}`); });
    await shag("нет места (отказ хранилища)", async (start) => {
      site = "B"; const js = `;(function(){if(localStorage.getItem("proba.mesto")==="est")return;var P=IDBObjectStore.prototype,o=P.put,n=0;P.put=function(v,k){if(/^\\d+\\//.test(String(k))&&++n>12)throw new DOMException("full","QuotaExceededError");return o.apply(this,arguments)}})();`;
      const L = await start({ js }); await ready(L, "P"); await L.until(`(localStorage.getItem("skmate.ota.error")||"")!==""`, "запись о месте", 90000); say(!await L.ev(`(${ST}.candidate||null)`), `места нет: не записана, причина «${await oshibka(L)}»`); await reload(L); await ready(L, "P"); await ekrany(L, "прошлая версия без места"); await L.ev(`localStorage.setItem("proba.mesto","est")`); await reload(L); await ready(L, "P"); await kandidat(L, "B"); await reload(L); await ready(L, "B"); say(true, "место появилось: B встала");
    });
    if (!OLD) await shag("нет места (предел браузера)", async (start) => {
      site = "B"; const L = await start(); await ready(L, "P"); let put = null; for (const origin of ["file://", "file:///"]) { const r = await L.send("Storage.overrideQuotaForOrigin", { origin, quotaSize: 2500000 }); put = put || (r.error || r.code ? null : origin); if (put) break; }
      const est = await wait(L, `function(d){navigator.storage.estimate().then(function(e){d([e.quota,e.usage])},function(e){d(String(e))})}`); console.log("   предел", put, JSON.stringify(est)); await sleep(35000); say(!await L.ev(`(${ST}.candidate||null)`), `предел ${JSON.stringify(est)}: сборка не записана, причина «${await oshibka(L)}»`); await reload(L); await ready(L, "P"); say(true, "прошлая версия работает");
    });
    await shag("кусок пропал с диска ТВ после установки", async (start) => {
      site = "B"; const L = await start(); await ready(L, "P"); await kandidat(L, "B"); await reload(L); await ready(L, "B"); await sleep(HELD); const f = Object.keys(manOf("B").files).find((n) => /^GuideView-.*chunk$/.test(n)) || Object.keys(manOf("B").files).find((n) => /\.chunk$/.test(n));
      await wait(L, `function(done){var r=indexedDB.open("skmate-ota",1);r.onsuccess=function(){var d=r.result,t=d.transaction("files","readwrite");t.objectStore("files")["delete"]("${buildOf("B")}/${f}");t.oncomplete=function(){d.close();done(1)}}}`); await reload(L); await L.until(CH, "каналы"); say(await L.ev(VER) === V.P, `без ${f} запустилась ${await L.ev(VER)}`); await L.until(`!${ST}.broken`, "файлы докачаны", 120000); await reload(L); await ready(L, "B"); await ekrany(L, "B после починки"); });
  },
  /** Сломанная сборка (подписана, но не рисует ничего): что видит зритель и выходит ли ТВ сам. */
  async slomana() {
    await shag("сломанная сборка", async (start) => {
      site = "X"; const L = await start(); await ready(L, "P"); await kandidat(L, "X"); const kto = [];
      for (let i = 0; i < 9; i++) { await reload(L); await sleep(i < 5 ? 65000 : 6000); kto.push(await L.ev(`document.getElementById("app").firstChild?"рабочая "+${VER}:"пусто"`).catch((e) => e.message)); if (i === 0) await L.shot("slomana"); }
      console.log("   запуски подряд:", kto.join(", "), "состояние", await L.ev(`localStorage.getItem("${KEY}")`)); const zhiv = kto.slice(-3).some((x) => /рабочая/.test(x)); (process.env.ZHDEM ? say : (ok, t) => console.log(`== ${ok ? "ДА " : "НЕТ (ждали)"} ${tag} ${t}`))(zhiv, "ТВ сам ушёл со сломанной сборки");
      site = "C"; let ok = false; for (let i = 0; i < 4 && !ok; i++) { await reload(L); await sleep(45000); ok = await L.ev(VER) === V.C && await L.ev(CH); } say(ok, "следующая исправленная сборка встала сама");
    });
  },
  /** Библиотека плеера прежней версии пропала с сайта: сообщение, кнопка, новая версия. */
  async pleer() {
    // Свой плеер потоков у браузера стенда выключен, как в прежних Chrome.
    const js = `;(function(){var P=HTMLMediaElement.prototype,d=Object.getOwnPropertyDescriptor(P,"src");Object.defineProperty(P,"src",{configurable:true,enumerable:true,get:d.get,set:function(v){d.set.call(this,/m3u8/.test(String(v))?"data:video/mp4;base64,AAAA":v)}})})();`;
    const NOV = path.resolve(process.env.NOV);
    for (const nov of [true, false]) await shag("библиотека плеера, " + (nov ? "вышла новая версия" : "та же версия"), async (start) => {
      webdir = dir; gone = /\/hls-/; const L = await start({ js }); await L.until(CH, "каналы"); await sleep(4000); await L.ev("window.__byla=1"); await L.ev(`document.querySelector('[data-focus^="ch-"]').click()`);
      const t = `(function(){var e=document.querySelector(".pv-error-title,.pv-error-quiet-title");return e?e.innerText:""})()`; if (nov) webdir = NOV; await L.until(`${t}!==""`, "ошибка плеера", 60000); const text = await L.ev(t); gone = null; await L.ev("__m.press=performance.now()"); await L.ev(click("pl-retry"));
      if (nov) { await L.until("!window.__byla", "новая страница", 20000); await L.until(CH, "каналы"); await L.ev(`document.querySelector('[data-focus^="ch-"]').click();__m.press=performance.now()`); }
      await L.until("__m.play>0", "картинка", 30000); say(nov ? await L.ev(VER) === V.C : await L.ev("!!window.__byla"), `«${text}», кнопка: ${nov ? "страница открыта заново, " + await L.ev(VER) : "без перезагрузки"}, канал играет`); });
  },
  /** Прошлые пакеты: их оболочки обновлением не меняются. */
  async prezhnie() { await shag("старый пакет", async (start) => { site = "B"; const L = await start({ js: `;localStorage.setItem("skmate.ota.source","http://skmate.uz/update${OLD ? "-old" : ""}.json");` }); await L.until(CH, "каналы"); await kandidat(L, "B"); await reload(L); await ready(L, "B"); await ekrany(L, "B в старой оболочке"); await kanal(L, "B в старой оболочке"); await sleep(HELD); for (let i = 0; i < 2; i++) { await reload(L); await ready(L, "B"); } say(true, "B держится после ещё двух запусков"); }); },
  /** 4: сайт и MSX. Папка = сайт прежней версии, новая: $NOV. */
  async vkladka() {
    const NOV = path.resolve(process.env.NOV);
    for (const [name, at] of [["сайт", "/"], ["MSX страницей", "/?msx=1&b=1"], ["MSX в рамке", "/msx.html"]]) for (const pause of [0, 30000]) await shag(`${name}, выкладка через ${pause / 1000} с`, async (start) => {
      webdir = dir; const L = await start({ at }); const W = /рамке/.test(name) ? "(document.getElementById('m').contentWindow)" : "window", D = `${W}.document`;
      const inn = { ...L, ev: (e) => L.ev(/рамке/.test(name) ? `${W}.eval(${JSON.stringify(e)})` : e) }; inn.until = async (e, what, ms = 60000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await inn.ev(e)) return Date.now() - t; } catch {} await sleep(50); } throw new Error("не дождались: " + what); };
      await inn.until(CH, "каналы"); await sleep(pause); webdir = NOV; await inn.ev("window.__byla=1");
      const itog = []; for (const [id, sel] of EKR) { if (!await nav(inn, id)) { itog.push(id + " нет в меню"); continue; } await sleep(4000); let l = await inn.ev(LOST); const est = sel ? await inn.ev(sel) : null, pusto = await inn.ev(`(function(){var m=document.querySelector("main.content");return m?m.innerText.trim().length:-1})()`);
        if (l) { await L.shot(`vkl-${at.replace(/\W/g, "")}-${pause}-${id}`); await inn.ev(click("view-again")); let novaya = true; try { await inn.until("!window.__byla", "новая версия", 20000); await inn.until(sel || `document.querySelector("main.content").innerText.length>0`, id, 20000); } catch (e) { novaya = e.message; } itog.push(`${id} сообщение «${l}», кнопка: ${novaya === true ? "открылась новая " + await inn.ev(VER) : novaya}`); if (novaya !== true) plokho++; break; }
        itog.push(`${id} ${est === false ? "НЕ ОТКРЫЛСЯ" : "открыт"} (${pusto})`); if (est === false) plokho++; if (id === "settings") { await L.key("Escape"); await L.key("Escape"); } }
      console.log(`== ${tag} ${name}, выкладка через ${pause / 1000} с: ${itog.join("; ")}; ошибки ${JSON.stringify(L.errors.slice(0, 2))}`);
      if (!process.env.NOPLAY && pause === 0) { webdir = dir; const M = await start({ at: "/" }); await M.until(CH, "каналы"); webdir = NOV; await sleep(1000); await M.ev(`document.querySelector('[data-focus^="ch-"]').click();__m.press=performance.now()`); let r; try { r = "играет, " + await M.until("__m.play>0", "картинка", 30000) + " мс"; } catch { r = await M.ev(`(function(){var e=document.querySelector(".pv-error-title,.pv-error-quiet-title");return e?"сообщение «"+e.innerText+"»":"ни картинки, ни сообщения"})()`); } console.log(`== ${tag} канал в прежней вкладке сразу после выкладки: ${r}`); }
    });
  },
};
for (const s of stepsArg.split(",")) await steps[s]();
console.log(`== ${tag} ИТОГ: ${plokho ? "плохих " + plokho : "всё хорошо"}`);
srv.closeAllConnections?.(); srv.close(); process.exit(0);
