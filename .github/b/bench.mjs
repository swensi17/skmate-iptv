// node bench.mjs <distdir> <old|t4> <yosso|team> <rate> <out.json> [prof]
import { spawn } from "node:child_process"; import http from "node:http"; import { readFileSync, existsSync, writeFileSync, mkdtempSync, rmSync } from "node:fs"; import { join, extname } from "node:path";
const [,, dist, kind, list, rateS, out, prof] = process.argv; const rate = +rateS, PORT = 9777;
const here = import.meta.dirname; const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const T = { ".html":"text/html",".js":"text/javascript",".css":"text/css",".json":"application/json",".png":"image/png",".woff2":"font/woff2",".svg":"image/svg+xml" };
const reqs = { logo: 0 };
const srv = http.createServer((q, s) => {
  const p = decodeURIComponent(q.url.split("?")[0]).replace(/^\/old\//, "/"); s.setHeader("Access-Control-Allow-Origin", "*");
  if (p.startsWith("/logo/")) { reqs.logo++; if (p.includes("bad")) { s.statusCode = 404; return s.end(); } s.setHeader("Content-Type", "image/svg+xml"); s.setHeader("Cache-Control","max-age=9999"); return s.end(`<svg xmlns="http://www.w3.org/2000/svg" width="200" height="120"><rect width="200" height="120" fill="#36c"/><text x="20" y="70" font-size="40">${p.length}</text></svg>`); }
  if (p.startsWith("/s/")) return; // a stream that never answers
  if (/\.(m3u|gz)$/.test(p)) { const f = join(here, "data", p); if (!existsSync(f)) { s.statusCode = 404; return s.end(); } return s.end(readFileSync(f)); }
  let f = join(dist, p === "/" ? "index.html" : p); if (!existsSync(f)) { s.statusCode = 404; return s.end(); }
  let b = readFileSync(f); s.setHeader("Content-Type", T[extname(f)] ?? "application/octet-stream");
  if (kind === "t4" && f.endsWith("index.html")) b = Buffer.from(String(b).replace(/<script type="module"[\s\S]*?<\/script>/g, "").replace(/<link rel="modulepreload"[^>]*>/g, "").replace(/ nomodule/g, ""));
  s.end(b);
}).listen(PORT);
const dir = mkdtempSync(join(here, "prof-"));
const chrome = spawn("google-chrome", ["--headless=new", "--no-sandbox", "--remote-debugging-port=9778", `--user-data-dir=${dir}`, "--window-size=1920,1080", "--no-first-run", "--mute-audio", "--disable-extensions", "--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE localhost", "about:blank"], { stdio: "ignore" });
let ws, id = 0; const wait = new Map(); const errs = [];
for (let i = 0; i < 60; i++) { try { const t = (await (await fetch("http://127.0.0.1:9778/json")).json()).find((x) => x.type === "page"); ws = new WebSocket(t.webSocketDebuggerUrl); break; } catch { await sleep(300); } }
await new Promise((r) => ws.addEventListener("open", r));
ws.addEventListener("message", (m) => { const d = JSON.parse(m.data); if (d.id) { const w = wait.get(d.id); wait.delete(d.id); d.error ? w[1](new Error(JSON.stringify(d.error))) : w[0](d.result); } else if (d.method === "Runtime.exceptionThrown") errs.push((d.params.exceptionDetails.exception?.description ?? d.params.exceptionDetails.text).slice(0, 300)); });
const send = (method, params = {}) => new Promise((a, b) => { wait.set(++id, [a, b]); ws.send(JSON.stringify({ id, method, params })); });
const ev = async (e) => { const r = await send("Runtime.evaluate", { expression: e, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? "eval"); return r.result.value; };
await send("Page.enable"); await send("Runtime.enable");
await send("Emulation.setDeviceMetricsOverride", { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false });
const settings = { preview: false, weatherOn: false, motion: "off", language: "ru", epgAuto: true, epgShared: false, autoUpdate: false, updateOnStart: false, programmePosters: false, metadataOn: false, theme: "dark" };
const once = ["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.oldMotion275","skmate.snow281","skmate.quickZoom280","skmate.oldGuide278","skmate.oldGuide289"];
await send("Page.addScriptToEvaluateOnNewDocument", { source: `(function(){
 var old=${kind === "old"};
 // --- the lacks of the engine
 var fg=Object.getOwnPropertyDescriptor(Element.prototype,"scrollHeight"); Object.defineProperty(Element.prototype,"scrollHeight",{configurable:true,get:function(){return this.style&&this.style.rowGap==="1px"&&this.style.visibility==="hidden"?0:fg.get.call(this)}});
 var f0=HTMLElement.prototype.focus; HTMLElement.prototype.focus=function(){return f0.call(this,{preventScroll:true})};
 var qs=Document.prototype.querySelector; Document.prototype.querySelector=function(s){if(s===":focus-within")throw new Error("no");return qs.call(this,s)};
 delete window.scheduler; delete window.requestIdleCallback; delete window.IntersectionObserver; delete window.DecompressionStream;
 if(old){ delete KeyboardEvent.prototype.key; delete KeyboardEvent.prototype.repeat; delete window.fetch; delete Element.prototype.animate; delete window.CSS; ["TextDecoder","Symbol","Map","Set","WeakMap","WeakSet","Promise","queueMicrotask","setImmediate","structuredClone"].forEach(function(k){delete window[k]}); }
 if(location.port==="${PORT}"&&!localStorage.getItem("bench")){ localStorage.setItem("bench","1"); ${JSON.stringify(once)}.forEach(function(k){localStorage.setItem(k,"1")});
  localStorage.setItem("skmate.settings.v1",${JSON.stringify(JSON.stringify(settings))}); localStorage.setItem("skmate.profiles.v1",'{"profiles":[{"id":"main","name":"A"}],"activeId":"main"}');
  localStorage.setItem("skmate.playlists.v1",JSON.stringify({list:[{id:"1",name:"L",url:"http://localhost:${PORT}/${list}.m3u"}],activeId:"1"}));
  localStorage.setItem("skmate.tgWelcome",String(Date.now())); localStorage.setItem("skmate.termsAccepted","99"); }
 var B=window.__b={keys:[],long:[],mut:0};
 try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){B.long.push([e.startTime,e.duration])})}).observe({type:"longtask",buffered:true})}catch(e){}
 var h=function(e){var t0=e.timeStamp,rec={c:e.keyCode,t:e.type,t0:t0,q:performance.now()-t0,n:B.n};B.keys.push(rec);requestAnimationFrame(function(){var c=new MessageChannel();c.port1.onmessage=function(){rec.l=performance.now()-t0};c.port2.postMessage(0)})};
 window.addEventListener("keydown",h,true);window.addEventListener("keyup",h,true);
})()` });
await send("Emulation.setCPUThrottlingRate", { rate });
const res = { dist, kind, list, rate, steps: {}, info: {} }; const now = () => ev("performance.now()");
const VK = { Down: ["ArrowDown", 40], Up: ["ArrowUp", 38], Left: ["ArrowLeft", 37], Right: ["ArrowRight", 39], OK: ["Enter", 13], Back: ["Escape", 27] };
const down = (k, rep = false) => send("Input.dispatchKeyEvent", { type: k === "OK" ? "keyDown" : "rawKeyDown", ...(k === "OK" ? { text: "\r" } : {}), key: VK[k][0], code: VK[k][0], windowsVirtualKeyCode: VK[k][1], autoRepeat: rep });
const up = (k) => send("Input.dispatchKeyEvent", { type: "keyUp", key: VK[k][0], code: VK[k][0], windowsVirtualKeyCode: VK[k][1] });
const quiet = async (still = 700, max = 20000) => { const t = Date.now(); while (Date.now() - t < max) { if (await ev(`(function(){var b=__b.long[__b.long.length-1];return !b||performance.now()-(b[0]+b[1])>${still}})()`)) return true; await sleep(150); } return false; };
const pressed = []; // never awaited: a remote does not wait for the page
const press = async (k, hold = 60) => { pressed.push(down(k)); await sleep(hold); pressed.push(up(k)); };
async function step(name, k, n = 1, gap = 500, settle = true) {
  await ev(`__b.n=${JSON.stringify(name)}`);
  const s = res.steps[name] ??= { lat: [], block: [], total: [] };
  for (let i = 0; i < n; i++) {
    const at = await now(); const t = Date.now(); await press(k); await sleep(Math.max(0, gap - (Date.now() - t)));
    if (settle) await quiet(Math.min(500, gap), 15000);
    const r = await ev(`(function(){var a=${at},ks=__b.keys.filter(function(x){return x.t0>=a-1}),d=ks.filter(function(x){return x.t==="${k === "OK" ? "keyup" : "keydown"}"})[0]||ks[0],L=__b.long.filter(function(x){return x[0]+x[1]>a}),b=0,e=0;L.forEach(function(x){b+=x[1];e=Math.max(e,x[0]+x[1])});return {l:d&&d.l,b:b,e:d?Math.max(d.l||0,e-d.t0):0}})()`);
    s.lat.push(Math.round(r.l ?? -1)); s.block.push(Math.round(r.b)); s.total.push(Math.round(r.e)); (res.trail ??= []).push(name+" > "+await ev(`(document.activeElement&&document.activeElement.dataset&&document.activeElement.dataset.focus||"-")+(document.querySelector(".home-cats.open")?" [кат]":"")`));
  }
}
async function hold(name, k, ms = 3000, every = 100) {
  await ev(`__b.n=${JSON.stringify(name)}`); const at = await now(), i0 = await ev(`+((document.activeElement.closest("[data-index]")||{dataset:{}}).dataset.index)`);
  pressed.push(down(k)); await sleep(450); const t = Date.now(); let n = 1; while (Date.now() - t < ms) { pressed.push(down(k, true)); n++; await sleep(every); } pressed.push(up(k));
  await sleep(300); await quiet(600, 60000);
  const r = await ev(`(function(){var a=${at},ks=__b.keys.filter(function(x){return x.t0>=a-1}),u=ks.filter(function(x){return x.t==="keyup"})[0],L=__b.long.filter(function(x){return x[0]>=a-1}),e=0;L.forEach(function(x){e=Math.max(e,x[0]+x[1])});return {lat:ks.filter(function(x){return x.t==="keydown"}).map(function(x){return Math.round(x.l)}),up:u?Math.round(u.l):-1,after:u?Math.round(Math.max(0,e-u.t0)):-1,i:+((document.activeElement.closest("[data-index]")||{dataset:{}}).dataset.index)}})()`);
  res.steps[name] = { lat: r.lat, release: r.up, runOn: r.after, sent: n, moved: Math.abs(r.i - i0) };
}
const focus = (idf) => ev(`(function(){var e=document.querySelector('[data-focus="${idf}"]');if(e)e.focus();return !!e})()`);
const rail = async (idf) => { await focus("nav-live"); await sleep(1500); await quiet(); await focus(idf); await sleep(400); await quiet(); };
const until = async (e, max) => { const t = Date.now(); while (Date.now() - t < max) { if (await ev(e).catch(() => false)) return Date.now() - t; await sleep(200); } return -1; };
const shot = async (n) => writeFileSync(join(here, `${n}.png`), Buffer.from((await send("Page.captureScreenshot")).data, "base64"));
let fail = null;
try {
  const t0 = Date.now(); await send("Page.navigate", { url: `http://localhost:${PORT}/${kind === "old" ? "old/" : ""}` });
  res.info.firstRow = await until(`!!document.querySelector('.home-rows [data-focus^="ch-"]')`, 180000);
  await ev(`(function(){Array.prototype.forEach.call(document.querySelectorAll("[data-modal] button"),function(b,i,a){if(i===a.length-1)b.click()})})()`).catch(()=>0);
  await sleep(300); if (!(await ev(`!!document.activeElement.closest('.home-rows')`))) await ev(`document.querySelector('.home-rows [data-focus^="ch-"]').focus()`);
  if (prof) { await send("Profiler.enable"); await send("Profiler.setSamplingInterval", { interval: 1000 }); await send("Profiler.start"); }
  const saveProf = async (n) => { if (!prof) return; const { profile } = await send("Profiler.stop"); writeFileSync(`${prof}.${n}.cpuprofile`, JSON.stringify(profile)); await send("Profiler.start"); };
  await ev(`__b.n="start"`); const a = await now();
  for (let i = 0; i < (process.env.TRACE ? 9 : 40); i++) { await press(i % 8 === 7 ? "Up" : "Down"); await sleep(1450); }
  const st = await ev(`(function(){var a=${a};return {l:__b.keys.filter(function(x){return x.t0>=a&&x.t==="keydown"}).map(function(x){return Math.round(x.l===undefined?99999:x.l)}),L:__b.long.filter(function(x){return x[0]>=a}).map(function(x){return Math.round(x[1])})}})()`);
  res.steps["первая минута, вниз"] = { lat: st.l, longest: Math.max(0, ...st.L), long: st.L.reduce((x, y) => x + y, 0) };
  await saveProf("start");
  // The guide in: what is on shows in the rows, and nothing long for 5 s.
  res.info.guide = await until(`!!document.querySelector('.home-rows .lrow-prog:not(.sk-line)')`, 240000);
  res.info.idle = await quiet(6000, 400000); res.info.ready = Date.now() - t0;
  await saveProf("sync"); if (process.env.SHORT) throw new Error("short");
  if (!(await ev(`!!document.activeElement.closest('.home-rows')`))) await ev(`document.querySelector('.home-rows [data-focus^="ch-"]').focus()`);
  if (!process.env.TRACE) await shot(`shot-${kind}-${list}-home`);
  if (process.env.TRACE) {
    const evs=[]; ws.addEventListener("message",(m)=>{const d=JSON.parse(m.data);if(d.method==="Tracing.dataCollected")evs.push(...d.params.value);if(d.method==="Tracing.tracingComplete")evs.done=1;});
    await send("Tracing.start",{transferMode:"ReportEvents",traceConfig:{includedCategories:["devtools.timeline","disabled-by-default-devtools.timeline","blink.user_timing",...(process.env.INV?["disabled-by-default-devtools.timeline.invalidationTracking","disabled-by-default-devtools.timeline.stack"]:["disabled-by-default-blink.debug"])]}});
    const act=async(n,k,w=2500)=>{await ev(`performance.mark("A:${n}")`);await press(k);await sleep(w);};
    for(let i=0;i<4;i++)await act("вниз","Down",1500);
    await act("влево","Left");await act("кат.вниз","Down",1500);await act("вправо","Right");await act("программа","Right",4000);await act("назад в список","Left");
    await act("канал","OK",9000);await act("панель","Left",4000);await act("панель вниз","Down",1500);await act("панель закрыть","Back",2500);await ev(`performance.mark("A:end")`);
    await sleep(500); await send("Tracing.end"); while(!evs.done)await sleep(100);
    writeFileSync(process.env.TRACE,JSON.stringify(evs)); throw new Error("trace done");
  }
  await step("вниз", "Down", 15); await step("вверх", "Up", 8); await hold("удержание вниз", "Down");
  await step("влево: категории", "Left"); await shot(`shot-${kind}-${list}-cats`); await step("категории: вниз", "Down", 8, 350, false); await sleep(1200); await quiet();
  await hold("категории: удержание", "Down", 2000); await ev(`document.querySelector('[data-focus^="g:Группа 5"]').focus()`); await sleep(150); await step("смена категории ОК", "OK", 1, 900);
  await sleep(500); res.info.afterCat = await ev(`document.activeElement.dataset.focus||"потерян"`); if (res.info.afterCat === "потерян") await press("Down"); await sleep(500); await quiet(); await step("влево: категории", "Left"); await step("вправо: в список", "Right");
  await step("вправо: программа", "Right", 1, 900); await shot(`shot-${kind}-${list}-prog`); await step("программа: вниз", "Down", 5); await step("влево: из программы", "Left", 1, 700);
  if (!(await ev(`!!document.activeElement.closest('.home-rows')`))) await ev(`document.querySelector('.home-rows [data-focus^="ch-"]').focus()`);
  await saveProf("list");
  await step("открыть канал", "OK", 1, 1500); if (await ev(`!document.querySelector('.player,.pl,.pv')&&!!document.activeElement.closest('.home-rows')`)) await step("открыть канал", "OK", 1, 1500);
  await sleep(6500); await step("плеер: панель каналов", "Left", 1, 900); await shot(`shot-${kind}-${list}-panel`); await step("панель: вниз", "Down", 6); await hold("панель: удержание", "Down", 2000);
  await step("панель: назад", "Back", 1, 700); await saveProf("player");
  for (let i = 0; i < 5 && !(await ev(`!!document.querySelector('.home-rows')&&!!document.activeElement.closest('.home-rows')`)); i++) { await press("Back"); await sleep(1500); await quiet(); if (await ev(`!!document.querySelector('.home-rows')&&!document.querySelector('.player')`)) break; }
  await rail("nav-settings"); await step("открыть настройки", "OK", 1, 1200); await shot(`shot-${kind}-${list}-set`); await step("настройки: вниз", "Down", 5);
  for (let i = 0; i < 4 && !(await ev(`!!document.activeElement.closest(".home-rows,.tb-rail,nav.rail")`)); i++) { await press("Back"); await sleep(900); await quiet(); }
  await rail("nav-guide"); await step("открыть телегид", "OK", 1, 1500); if (!(await ev(`!!document.activeElement.closest('.content')`))) await step("телегид: войти", "Right", 1, 800);
  await shot(`shot-${kind}-${list}-guide`); await step("телегид: вниз", "Down", 8); await step("телегид: вправо", "Right", 8); await hold("телегид: удержание вниз", "Down", 2000);
  await saveProf("guide");
  res.info.nodes = await ev(`document.getElementsByTagName("*").length`); res.info.ls = await ev(`(function(){var n=0;for(var i=0;i<localStorage.length;i++)n+=(localStorage.getItem(localStorage.key(i))||"").length;return n})()`);
} catch (e) { fail = String(e.stack); await shot("fail").catch(() => 0); }
res.info.logoReq = reqs.logo; res.errs = [...new Set(errs)]; res.fail = fail;
await Promise.allSettled(pressed.map((p) => Promise.race([p, sleep(500)])));
writeFileSync(out, JSON.stringify(res, null, 1));
const med = (a) => { const b = [...a].sort((x, y) => x - y); return b[Math.floor(b.length / 2)]; };
console.log(`== ${dist} ${kind} ${list} x${rate}`, JSON.stringify(res.info), fail ?? "", res.errs.slice(0, 5).join(" | "));
for (const [n, s] of Object.entries(res.steps)) console.log(n.padEnd(28), "med", String(med(s.lat)).padStart(6), "max", String(Math.max(...s.lat)).padStart(6), s.total ? `total ${med(s.total)}/${Math.max(...s.total)}` : "", s.sent ? `sent ${s.sent} moved ${s.moved} release ${s.release} runOn ${s.runOn}` : "", s.long !== undefined ? `longest ${s.longest} sum ${s.long}` : "");
try { await Promise.race([send("Browser.close"), sleep(2000)]); } catch {} await sleep(1500); chrome.kill(); srv.close(); srv.closeAllConnections(); await sleep(1000); for (let i = 0; i < 5; i++) { try { rmSync(dir, { recursive: true, force: true }); break; } catch { await sleep(1000); } } process.exit(0);
