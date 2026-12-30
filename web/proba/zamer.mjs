import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
/* node zamer.mjs <dist> <tag> <out.json> [profile] */
const [dist, tag, out, prof] = process.argv.slice(2); const only = process.env.ONLY ? new RegExp(process.env.ONLY) : null;
const early = `(()=>{const m=window.__m={long:[],fr:[],on:false,at:{}};try{new PerformanceObserver(l=>{for(const e of l.getEntries())m.long.push([e.startTime,e.duration])}).observe({entryTypes:["longtask"]})}catch(e){}
let p=0;const f=t=>{if(m.on&&p)m.fr.push(t-p);p=t;if(m.look&&!m.at[m.look]){if(m.look==="@"?((document.elementFromPoint(960,620)||document.body).closest(".kn-card")):document.querySelector(m.look))m.at[m.look]=performance.now()}requestAnimationFrame(f)};m.look='[data-focus^="ch-"]';requestAnimationFrame(f)})();`;
fs.copyFileSync(new URL("./v1.json", import.meta.url), "v1.json"); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
const L = await lab({ dist, N: 20000, G: 1500, port: 8951, boot: 100, first: 6, early, set: { preview: false } });
const R = {}; const q = L.ev;
const pm = async () => Object.fromEntries((await L.send("Performance.getMetrics")).metrics.map((x) => [x.name, x.value]));
const until = async (s, ms = 90000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await q(`!!document.querySelector(${JSON.stringify(s)})`)) return true; } catch {} await sleep(50); } throw new Error("нет " + s); };
const quiet = async (ms = 900, most = 40000) => { const t = Date.now(); let last = await pm(), still = Date.now(); while (Date.now() - t < most) { await sleep(150); const now = await pm(); if (now.TaskDuration - last.TaskDuration > 0.045) still = Date.now(); last = now; if (Date.now() - still > ms) return; } };
/** What a piece of use costs: tasks, frames, style and layout. */
const seg = async (name, f) => {
  if (only && !only.test(name)) { await f(); return; }
  await quiet(); await q(`__m.long=[];__m.fr=[];__m.on=true;0`); const a = await pm(); if (prof === "prof") { await L.send("Profiler.enable"); await L.send("Profiler.start"); } if (prof === "trace") await L.tracing(true); const t = Date.now();
  const extra = await f() ?? {}; await quiet(500);
  if (prof === "trace") { await L.tracing(false); console.log(`== ${tag} ${name} TRACE\n` + Object.entries(L.trace).sort((a, b) => b[1][0] - a[1][0]).slice(0, 26).map(([k, v]) => `==   ${v[0].toFixed(0).padStart(6)} x${v[1]} ${k}`).join("\n")); }
  if (prof === "prof") { const { profile } = await L.send("Profiler.stop"); fs.writeFileSync(`${tag}-${name}.cpuprofile`, JSON.stringify(profile)); }
  const b = await pm(), m = await q(`(()=>{__m.on=false;return{long:__m.long.map(x=>x[1]),fr:__m.fr}})()`), d = (k) => (b[k] - a[k]);
  const dl = m.long; R[name] = { ...extra, work: Math.round(d("TaskDuration") * 1000), script: Math.round(d("ScriptDuration") * 1000), style: Math.round(d("RecalcStyleDuration") * 1000), layout: Math.round(d("LayoutDuration") * 1000), nStyle: d("RecalcStyleCount"), nLayout: d("LayoutCount"), long: dl.length, longMax: Math.round(Math.max(0, ...dl)), longSum: Math.round(dl.reduce((x, y) => x + y, 0)), lost: Math.round(m.fr.reduce((x, y) => x + Math.max(0, Math.round(y / 16.7) - 1), 0)), nodes: b.Nodes, focus: await L.focus() };
  void t; console.log(tag, name, JSON.stringify(R[name]));
};
const hold = async (k, n, step = 100) => { const t = Date.now(), all = []; for (let i = 0; i < n; i++) { all.push(L.down(k, i > 0)); await sleep(step); } await Promise.all(all); await L.up(k); return { ms: Date.now() - t - n * step }; };
/** Separate presses, each to its frame. */
const steps = async (k, n) => { let sum = 0, most = 0; for (let i = 0; i < n; i++) { const t = Date.now(); await L.down(k); await q(`new Promise(r=>requestAnimationFrame(()=>setTimeout(r,0)))`); const d = Date.now() - t; sum += d; most = Math.max(most, d); await L.up(k); await sleep(60); } return { step: Math.round(sum / n), stepMax: most }; };
const open = (nav, sel) => async () => { await q(`__m.at={};__m.look=${JSON.stringify(sel)};__m.t0=performance.now();document.querySelector('[data-focus="nav-${nav}"]').click()`); await until(sel === "@" ? ".kn-row .kn-card" : sel); await sleep(sel === "@" ? 1500 : 0); return { open: Math.round(await q(`__m.at[__m.look]-__m.t0`)) }; };
try {
  await until('[data-focus^="ch-"]'); await L.send("Performance.enable");
  R.first = { ms: Math.round(await q(`__m.at[__m.look]`)) }; await quiet(3000, 90000);
  R.first.work = Math.round((await pm()).TaskDuration * 1000); R.first.longMax = Math.round(await q(`Math.max(0,...__m.long.map(x=>x[1]))`)); R.first.longSum = Math.round(await q(`__m.long.reduce((a,x)=>a+x[1],0)`)); console.log(tag, "first", JSON.stringify(R.first));
  // the start of every day: all is kept already
  await L.send("Page.navigate", { url: "about:blank" }); await sleep(500); await L.send("Page.navigate", { url: "http://127.0.0.1:8951/" }); await sleep(300); await until('[data-focus^="ch-"]'); const s0 = await q(`__m.at[__m.look]`);
  await quiet(2500, 60000); R.start = { ms: Math.round(s0), work: Math.round((await pm()).TaskDuration * 1000), longMax: Math.round(await q(`Math.max(0,...__m.long.map(x=>x[1]))`)), longSum: Math.round(await q(`__m.long.reduce((a,x)=>a+x[1],0)`)) }; console.log(tag, "start", JSON.stringify(R.start));
  await q(`document.querySelector('[data-focus^="ch-"]').focus()`); await L.shot(`${tag}-kanaly.jpg`);
  await seg("kanaly-vniz40", () => hold("ArrowDown", 40)); await seg("kanaly-shag", () => steps("ArrowDown", 15));
  await seg("media-otkryt", open("kino", '[data-focus^="kn-top-"]')); await L.shot(`${tag}-media.jpg`);
  await q(`document.querySelector('[data-focus^="kn-top-"]').focus()`); await seg("media-vpravo20", () => hold("ArrowRight", 20)); await seg("media-vniz40", () => hold("ArrowDown", 40)); await L.shot(`${tag}-media-niz.jpg`);
  await seg("media-vpravo-niz", () => hold("ArrowRight", 10)); await seg("media-shag", () => steps("ArrowUp", 15));
  await seg("epg-otkryt", open("guide", '[data-focus="guide-grid"]')); await L.shot(`${tag}-epg.jpg`);
  await q(`document.querySelector('[data-focus="guide-grid"]').focus()`); await seg("epg-vpravo20", () => hold("ArrowRight", 20)); await seg("epg-vniz40", () => hold("ArrowDown", 40));
  await seg("kanaly-otkryt", open("live", '[data-focus^="ch-"]')); await seg("media-snova", open("kino", "@")); await seg("kanaly-snova", open("live", '[data-focus^="ch-"]'));
  await q(`document.querySelector('[data-focus="nav-kino"]').click()`); await sleep(1500); await L.shot(`${tag}-snova.jpg`);
  const look = () => q(`JSON.stringify({f:document.activeElement?.dataset?.focus??null,top:document.querySelector(".kn-page").scrollTop,h:document.querySelector(".kn-page").scrollHeight,left:document.activeElement?.closest?.(".kn-strip")?.scrollLeft,rows:Array.from(document.querySelectorAll(".kn-row")).filter(r=>r.querySelector(".kn-card")).length,cards:document.querySelectorAll(".kn-card").length})`);
  await q(`(()=>{const p=document.querySelector(".kn-page").getBoundingClientRect();Array.from(document.querySelectorAll(".kn-card")).find(x=>x.getBoundingClientRect().top>p.top+100)?.focus()})()`); await hold("ArrowRight", 14, 120); await sleep(600); const x1 = await look();
  await L.key("Enter", 4000); await L.shot(`${tag}-film.jpg`); await L.key("Escape", 2500); const x2 = await look(); console.log(`== ${tag} возврат из фильма`, x1, x2); await L.shot(`${tag}-vozvrat.jpg`);
  for (let i = 0; i < 60; i++) { await L.down("ArrowUp", i > 0); await sleep(120); } await L.up("ArrowUp"); await sleep(1500); console.log(`== ${tag} вверх до конца`, await look()); await L.shot(`${tag}-verh.jpg`);
  R.errors = L.errors.slice(0, 3); console.log(tag, "ошибки", JSON.stringify(R.errors));
} catch (e) { console.log(tag, "ERR", e.stack); await L.shot(`${tag}-err.jpg`).catch(() => 0); process.exitCode = 1; } finally { fs.writeFileSync(out, JSON.stringify(R)); await L.close(); }
process.exit(process.exitCode ?? 0);
