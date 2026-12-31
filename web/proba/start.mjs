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
  if (p === "/pl.m3u") { s.writeHead(200, C); return s.end(`#EXTM3U url-tvg="${O}/g.xml"\n` + Array.from({ length: 300 }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 10}",Канал ${i}\n${O}/hls/live.m3u8?c=${i}`).join("\n")); }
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
${o.fresh ? "" : `S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"${O}/pl.m3u"},{id:"2",name:"Фильмы",url:"${O}/films.m3u",kind:"movies"}],activeId:"1"});S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});`}
S("skmate.settings.v1",${JSON.stringify({ language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, autoUpdate: false, metadataOn: false, preview: false, vodApart: true, motion: "off", engine: "hls", ...o.set })});["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275","skmate.quickZoom280"].forEach(function(k){S(k,"1")})}}catch(e){}
var cp=HTMLMediaElement.prototype.canPlayType;HTMLMediaElement.prototype.canPlayType=function(x){return /mpegurl/i.test(x)?"":cp.call(this,x)};var m=window.__m={list:0,app:0,play:0,errs:[]};window.addEventListener("error",function(e){m.errs.push(String(e.message))});window.addEventListener("unhandledrejection",function(e){m.errs.push("p:"+String(e.reason))});
var tick=function(){var n=performance.now(),a=document.getElementById("app");if(!m.app&&a&&a.firstChild)m.app=n;if(!m.list&&document.querySelector('[data-focus^="ch-"]'))m.list=n;if(m.press&&!m.play){var v=document.querySelectorAll("video");for(var i=0;i<v.length;i++)if(v[i].currentTime>0&&v[i].readyState>2)m.play=n}requestAnimationFrame(tick)};requestAnimationFrame(tick)})();`;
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
  const src = seedOf(o); const put = await send("Page.addScriptToEvaluateOnNewDocument", { source: src }); if (put.error || put.code) await send("Page.addScriptToEvaluateOnLoad", { scriptSource: src });
  if (CPU > 1) await send("Emulation.setCPUThrottlingRate", { rate: CPU });
  if (NET) await send("Network.emulateNetworkConditions", { offline: false, latency: LAT, downloadThroughput: NET * 125, uploadThroughput: NET * 125 });
  await send("Page.navigate", { url: kind === "web" ? O + "/" : "file://" + path.join(dir, "index.html") });
  const close = async () => { try { await Promise.race([send("Browser.close"), sleep(1500)]); } catch {} cp.kill("SIGKILL"); if (DP) try { execSync(process.env.STOP, { stdio: "ignore" }); } catch {} await sleep(500); try { fs.rmSync(prof, { recursive: true, force: true, maxRetries: 5 }); } catch {} };
  return { send, ev, until, key, shot, errors, asked, close, focus: () => ev(`(function(){var e=document.activeElement;return e?(e.getAttribute("data-focus")||e.className||e.tagName):""})()`) };
}
const CH = `!!document.querySelector('[data-focus^="ch-"]')`, click = (id) => `(function(){var e=document.querySelector('[data-focus="${id}"]');if(!e)return false;e.click();return true})()`;
const med = (a) => a.filter((x) => x != null).sort((x, y) => x - y)[Math.floor((a.filter((x) => x != null).length - 1) / 2)];
const steps = {
  async vremya() {
    const rows = [];
    for (let n = 0; n < +(process.env.RUNS || 5); n++) for (const rest of [0, 9000]) {
      const L = await open(); try {
        await L.until(CH, "каналы"); const list = Math.round(await L.ev("__m.list")), app = Math.round(await L.ev("__m.app")), first = Object.entries(sent).filter(([k]) => /\.(js|css|chunk)$/.test(k)), at = first.map(([k]) => k);
        await sleep(rest); await L.ev(`document.querySelector('[data-focus^="ch-"]').focus();__m.press=performance.now()`); await L.ev(`document.querySelector('[data-focus^="ch-"]').click()`);
        let play = null; if (!process.env.NOPLAY) try { await L.until("__m.play>0", "картинка", 30000); play = Math.round(await L.ev("__m.play-__m.press")); } catch { await L.shot("net-kartinki"); }
        rows.push({ rest, app, list, play, raw: first.reduce((a, [, v]) => a + v[0], 0), gz: first.reduce((a, [, v]) => a + v[1], 0), files: at, errs: await L.ev("__m.errs") });
      } catch (e) { console.log(tag, "ОШИБКА", e.message, L.errors.slice(0, 3)); await L.shot("err"); } finally { await L.close(); }
    }
    for (const rest of [0, 9000]) { const r = rows.filter((x) => x.rest === rest); if (r.length) console.log(`== ${tag} пауза ${rest}: первый кадр ${med(r.map((x) => x.app))}, каналы ${med(r.map((x) => x.list))}, картинка от нажатия ${med(r.map((x) => x.play))} мс; js+css ${med(r.map((x) => x.raw))} (gzip ${med(r.map((x) => x.gz))}); все ${JSON.stringify(r.map((x) => [x.app, x.list, x.play]))}`); }
    if (rows[0]) console.log(`==   ${tag} файлы до каналов ${rows[0].files.join(" ")} ошибки ${JSON.stringify(rows.flatMap((x) => x.errs).slice(0, 4))}`);
  },
  /** Экраны: открываются, и каждый элемент выглядит как прежде (стили в файл, сравнение: sravni.mjs). */
  async ekrany() {
    const out = {}, dump = (root) => `(function(){var o={},r=document.querySelector('${root}');if(!r)return null;var all=[r].concat([].slice.call(r.querySelectorAll("*")));all.forEach(function(e){if(!e.className||typeof e.className!=="string")return;var p=[],x=e;for(var i=0;i<3&&x&&x!==document.body;i++,x=x.parentElement)p.unshift((x.tagName+"."+(typeof x.className==="string"?x.className:"")).replace(/\\s+/g,"."));var k=p.join(">");if(o[k])return;var c=getComputedStyle(e),s={};for(var j=0;j<c.length;j++){var n=c[j];if(!/^(transform|perspective-origin|transform-origin|-webkit-locale|inline-size|block-size|width|height|left|right|top|bottom|inset.*|animation.*|opacity|transition.*)$/.test(n))s[n]=c.getPropertyValue(n)}o[k]=s});return JSON.stringify(o)})()`;
    const go = async (name, o, f, root) => { const L = await open(o); try { await f(L); await sleep(1200); await L.shot(name); const d = await L.ev(dump(root)); out[name] = d ? JSON.parse(d) : null; console.log(`== ${tag} ${name}: элементов ${d ? Object.keys(out[name]).length : "НЕТ"}, фокус ${await L.focus()}, ошибки ${JSON.stringify(L.errors.concat(await L.ev("__m.errs")).slice(0, 3))}`); } catch (e) { console.log(`== ${tag} ${name} ОШИБКА ${e.message} ${JSON.stringify(L.errors.slice(0, 3))}`); await L.shot(name + "-err"); } finally { await L.close(); } };
    for (const [m, s] of (kind === "web" && !process.env.DPORT ? [["tv", {}], ["tel", { w: 390, h: 844 }]] : [["tv", {}]])) {
      const nav = async (L, id) => { await L.until(CH, "каналы"); if (!await L.ev(click("nav-" + id))) { await L.ev(`(function(){var b=[].slice.call(document.querySelectorAll('[data-focus]')).filter(function(e){return /more|menu/.test(e.getAttribute('data-focus'))})[0];b&&b.click()})()`); await sleep(600); if (!await L.ev(click("nav-" + id))) throw new Error("нет nav-" + id + ": " + await L.ev(`[].slice.call(document.querySelectorAll('.tb-rail [data-focus]')).map(function(e){return e.getAttribute('data-focus')}).join()`)); } };
      await go(m + "-kanaly", s, (L) => L.until(CH, "каналы"), "main.content");
      await go(m + "-gid", s, async (L) => { await L.until(CH, "каналы"); await sleep(1500); await nav(L, "guide"); await L.until(`!!document.querySelector('[data-focus="guide-grid"],.gc-item,[class*="gc-"]')`, "телегид", 15000); }, "main.content");
      await go(m + "-gid-pervym", { ...s, set: { liveOpensIn: "guide" } }, (L) => L.until(`!!document.querySelector('[data-focus="guide-grid"],[class*="gc-"]')`, "телегид", 20000), "main.content");
      await go(m + "-filmy", s, async (L) => { await sleep(1500); await nav(L, "movies"); await L.until(`!!document.querySelector(".poster")`, "постеры", 15000); }, "main.content");
      await go(m + "-film", s, async (L) => { await sleep(1500); await nav(L, "movies"); await L.until(`!!document.querySelector(".poster")`, "постеры", 15000); await L.ev(`document.querySelector('[data-focus^="vod-folder-"]').click()`); await L.until(`!!document.querySelector('.poster:not([data-focus^="vod-folder"])')`, "фильмы папки", 15000); await L.ev(`document.querySelector('.poster:not([data-focus^="vod-folder"])').click()`); await L.until(`!!document.querySelector(".film")`, "страница фильма", 15000); }, ".film");
      await go(m + "-nastroiki", s, async (L) => { await nav(L, "settings"); await L.until(`!!document.querySelector(".st-sheet [data-focus]")`, "настройки", 15000); }, ".st-sheet");
      await go(m + "-usloviya", { ...s, fresh: true }, async (L) => { await L.until(`!!document.querySelector(".terms")`, "условия"); await sleep(2500); }, ".terms");
      await go(m + "-master", { ...s, fresh: true }, async (L) => { await L.until(`!!document.querySelector(".terms")`, "условия"); await sleep(1500); await L.ev(click("terms-accept")); await L.until(`!!document.querySelector(".sw-col [data-focus]")`, "мастер", 15000); }, "#app");
      await go(m + "-master-ekran", { ...s, fresh: true }, async (L) => { await L.until(`!!document.querySelector(".terms")`, "условия"); await sleep(1500); await L.ev(click("terms-accept")); await L.until(`!!document.querySelector(".sw-col [data-focus]")`, "мастер", 15000); await L.ev(click("sw-next")); }, "#app");
      await go(m + "-angl", { ...s, set: { language: "en" } }, async (L) => { await L.until(CH, "каналы"); console.log(`== ${tag} английский: ${await L.ev(`document.documentElement.lang+" "+document.body.innerText.replace(/\\s+/g," ").slice(0,160)`)}`); }, "main.content");
    }
    fs.writeFileSync(`${tag}-stili.json`, JSON.stringify(out));
  },
  /** Кусок пропал: повтор, сообщение, кнопка с пульта. */
  async sboi() {
    const assets = path.join(dir, "assets"), hide = (re) => { const moved = fs.readdirSync(assets).filter((n) => re.test(n)); moved.forEach((n) => fs.renameSync(path.join(assets, n), path.join(assets, n + ".net"))); return () => moved.forEach((n) => fs.renameSync(path.join(assets, n + ".net"), path.join(assets, n))); };
    const lost = `(function(){var e=document.querySelector(".view-lost");return e?e.innerText.replace(/\\s+/g," "):""})()`;
    for (const [name, re] of [["весь кусок", /^GuideView-/], ["только стили", /^GuideView-.*\.css$/]]) {
      if (kind === "file" && /стили/.test(name)) continue;
      const back = hide(re), L = await open(); let there = false; try {
        await L.until(CH, "каналы"); await L.ev(click("nav-guide")); const ms = await L.until(lost + `!==""`, "сообщение", 15000); console.log(`== ${tag} ${name}: сообщение через ${ms} мс: ${await L.ev(lost)}; фокус ${await L.focus()}; запросов ${L.asked.filter((n) => /^GuideView/.test(n)).length}`); await L.shot("sboi");
        back(); there = true; await L.key("Enter"); const ok = await L.until(`!!document.querySelector('[data-focus="guide-grid"]')`, "телегид после повтора", 20000); console.log(`== ${tag} ${name}: по кнопке открылся через ${ok} мс, стиль на месте ${await L.ev(`getComputedStyle(document.querySelector(".screen.gd")).position`)}`); await L.shot("sboi-posle");
      } catch (e) { console.log(`== ${tag} ${name} ОШИБКА ${e.message} ${JSON.stringify(L.errors.slice(0, 3))}`); await L.shot("sboi-err"); } finally { if (!there) back(); await L.close(); }
    }
    { const back = hide(/^GuideView-/), L = await open(); try { await L.until(CH, "каналы"); await L.ev(click("nav-guide")); await L.until(lost + `!==""`, "сообщение", 15000); await L.ev("window.__staraya=1"); await L.key("Enter"); await L.until("!window.__staraya", "перезагрузка", 15000); await L.until(lost + `!==""`, "сообщение после перезагрузки", 20000); await sleep(400); console.log(`== ${tag} новая версия: страница открыта заново, раздел сохранён: ${await L.ev(lost)}`); await L.key("Escape"); await sleep(500); console.log(`== ${tag} назад из незагруженного: фокус ${await L.focus()}`); } catch (e) { console.log(`== ${tag} новая версия ОШИБКА ${e.message}`); } finally { back(); await L.close(); } }
    { const back = hide(/^hls[-.]/), L = await open(); try { await L.until(CH, "каналы"); await sleep(4000); await L.ev(`document.querySelector('[data-focus^="ch-"]').click();__m.press=performance.now()`); await L.until(`!!document.querySelector(".pv-error-title,.pv-error-quiet-title")`, "ошибка плеера", 60000); console.log(`== ${tag} библиотека потоков: ${await L.ev(`document.querySelector(".pv-error-title,.pv-error-quiet-title").innerText`)}`); await L.shot("sboi-pleer"); back(); await L.ev(click("pl-retry")); const ms = await L.until("__m.play>0", "картинка после повтора", 30000); console.log(`== ${tag} библиотека потоков: по кнопке играет через ${ms} мс`); } catch (e) { console.log(`== ${tag} библиотека потоков ОШИБКА ${e.message}; картинка ${await L.ev("__m.play")}; журнал ${await L.ev(`(localStorage.getItem("skmate.journal")||localStorage.getItem("skmate.journal.v1")||"").slice(-900)`)}`); await L.shot("sboi-pleer-err"); try { back(); } catch {} } finally { await L.close(); } }
  },
};
for (const s of stepsArg.split(",")) await steps[s]();
srv.closeAllConnections?.(); srv.close(); process.exit(0);
