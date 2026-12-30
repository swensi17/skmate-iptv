// Первый запуск: node zapusk.mjs <dist> <метка> <out.json>
// VAR: noguide, noworker, noprogress через запятую. RATE: замедление. N: каналов. PROF=1: профиль, TRACE=1: трасса. USE=1: ещё шаги по экранам.
// Процессор берётся из /proc: на старых Chromium другого счётчика нет.
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [dist, tag, out] = process.argv.slice(2), V = (process.env.VAR || "").split(","), RATE = Number(process.env.RATE || 1), N = Number(process.env.N || 20000), PORT = 8951;
const early = `(function(){var m=window.__m={long:[],at:0,sent:0,ticks:[],w:[]};
try{var W=window.Worker;if(W){var P=function(u,o){m.w.push("создан");var w=o?new W(u,o):new W(u);w.addEventListener("error",function(e){m.w.push("ошибка: "+e.message)});return w};P.prototype=W.prototype;window.Worker=P}}catch(e){}
try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){m.long.push([Math.round(e.startTime),Math.round(e.duration)])})}).observe({entryTypes:["longtask"]})}catch(e){}
var f=function(){if(!m.at&&document.querySelector('[data-focus^="ch-"]'))m.at=performance.now();requestAnimationFrame(f)};requestAnimationFrame(f);
${V.includes("noworker") ? "window.Worker=undefined;" : ""}${V.includes("noprogress") ? "var si=window.setInterval;window.setInterval=function(f,ms){return ms===8000?0:si.apply(window,arguments)};" : "var si=window.setInterval;window.setInterval=function(f,ms){if(ms!==8000)return si.apply(window,arguments);return si(function(){m.ticks.push(Math.round(performance.now()));f()},ms)};"}
${process.env.DPORT ? `var B="http://127.0.0.1:${PORT}",re=function(u){u=String(u&&u.url||u);if(/nutrokstore/.test(u))return B+"/nk/"+u.split("?")[0].split("/").pop();if(/tmdb.org.t.p|ytimg|googleusercontent/.test(u))return B+"/im"+u.replace(/^https?:..[^/]+/,"");return u};
if(window.fetch){var of=window.fetch;window.fetch=function(u,o){return of.call(window,re(u)===String(u&&u.url||u)?u:re(u),o)}}var op=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(a,u){arguments[1]=re(u);return op.apply(this,arguments)};
var d=Object.getOwnPropertyDescriptor(HTMLImageElement.prototype,"src");Object.defineProperty(HTMLImageElement.prototype,"src",{configurable:true,enumerable:true,get:d.get,set:function(u){d.set.call(this,re(u))}});var sa=Element.prototype.setAttribute;Element.prototype.setAttribute=function(k,v){return sa.call(this,k,this.tagName==="IMG"&&k==="src"?re(v):v)};` : ""}})();`;
fs.copyFileSync(new URL("./v1.json", import.meta.url), "v1.json"); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
const stat = (f) => { const t = fs.readFileSync(f, "utf8"), a = t.slice(t.lastIndexOf(")") + 2).split(" "); return (+a[11] + +a[12]) * 10; };
/** Главный поток вкладки и все процессы браузера, мс. */
const cpu = () => { let main = 0, all = 0; for (const p of fs.readdirSync("/proc")) if (/^\d+$/.test(p)) try { const c = fs.readFileSync(`/proc/${p}/cmdline`, "utf8"); if (!/chrome/.test(c) || !/^(\S*\/)?chrome\0|chrome-linux\/chrome|opt\/google/.test(c)) continue; all += stat(`/proc/${p}/stat`); if (/--type=renderer/.test(c)) main = Math.max(main, stat(`/proc/${p}/task/${p}/stat`)); } catch {} return { main, all }; };
let t0, c0; const PROF = process.env.PROF, TRACE = process.env.TRACE, tr = {}; 
// REAL=1: настоящие названия каналов из открытой базы iptv-org, перемешанные одинаково при каждом запуске.
let names = null; if (process.env.REAL) { const rows = fs.readFileSync("channels.csv", "utf8").split("\n").slice(1).map((l) => /^[^,]+,("(?:[^"]|"")*"|[^,]*)/.exec(l)?.[1]?.replace(/^"|"$/g, "").replace(/""/g, '"').replace(/,/g, " ")).filter(Boolean); let s = 7; for (let i = rows.length - 1; i > 0; i--) { s = (s * 16807) % 2147483647; const j = s % (i + 1); [rows[i], rows[j]] = [rows[j], rows[i]]; } names = rows; }
const L = await lab({ dist, N, G: Number(process.env.G || 1500), ...(names ? { nameOf: (i) => names[i % names.length] } : {}), guide: !V.includes("noguide"), port: PORT, boot: 0, first: RATE, early, set: { preview: false }, before: async (send) => { await send("Performance.enable"); if (PROF) { await send("Profiler.enable"); await send("Profiler.setSamplingInterval", { interval: 500 }); await send("Profiler.start"); } if (TRACE) await send("Tracing.start", { traceConfig: { includedCategories: ["devtools.timeline", "v8", "blink.animations"] }, transferMode: "ReportEvents" }); t0 = Date.now(); c0 = cpu(); } });
const q = L.ev, R = { tag, var: V.join(","), rate: RATE, N };
const used = async () => { if (RATE > 1) { const m = (await L.send("Performance.getMetrics")).metrics; return m.find((x) => x.name === "TaskDuration").value * 1000; } return cpu().main; };
const quiet = async (ms, most, floor = 0.12) => { const t = Date.now(); let last = await used(), still = Date.now(); while (Date.now() - t < most) { await sleep(250); const n = await used(); if (n - last > 250 * floor) still = Date.now(); last = n; if (Date.now() - still > ms) return still; } return Date.now(); };
const until = async (s, ms = 120000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await q(`!!document.querySelector(${JSON.stringify(s)})`)) return; } catch {} await sleep(100); } throw new Error("нет " + s); };
const seg = async (name, f) => { await quiet(1200, 30000); const a = cpu(); const x = await f() ?? {}; await quiet(700, 20000); const b = cpu(); R[name] = { main: b.main - a.main, all: b.all - a.all, ...x }; console.log(`== ${tag} ${name} ${JSON.stringify(R[name])}`); };
const hold = async (k, n, step = 100) => { for (let i = 0; i < n; i++) { void L.down(k, i > 0); await sleep(step); } await L.up(k); };
try {
  await until('[data-focus^="ch-"]'); R.list = Math.round(await q("__m.at"));
  const end = await quiet(9500, 150000); const c = cpu(); R.main = c.main - c0.main; R.all = c.all - c0.all; R.till = end - t0;
  if (PROF) { const { profile } = await L.send("Profiler.stop"); fs.writeFileSync(`${tag}.cpuprofile`, JSON.stringify(profile)); }
  if (TRACE) { await L.send("Tracing.end"); await sleep(4000); R.trace = Object.entries(L.trace).sort((a, b) => b[1][0] - a[1][0]).slice(0, 30).map(([k, v]) => [k, Math.round(v[0]), v[1]]); for (const x of R.trace) console.log(`==   ${tag} ТРАССА ${String(x[1]).padStart(6)} x${x[2]} ${x[0]}`); }
  const pm = await L.send("Performance.getMetrics"); if (pm.metrics) { const g = Object.fromEntries(pm.metrics.map((x) => [x.name, Math.round(x.value * 1000)])); Object.assign(R, { task: g.TaskDuration, script: g.ScriptDuration, style: g.RecalcStyleDuration, layout: g.LayoutDuration, nStyle: g.RecalcStyleCount / 1000 }); }
  const m = await q("({long:__m.long,ticks:__m.ticks,w:__m.w})"); R.long = m.long.length; R.longSum = m.long.reduce((a, x) => a + x[1], 0); R.longMax = Math.max(0, ...m.long.map((x) => x[1])); R.ticks = m.ticks; R.worker = m.w;
  R.guide = await q(`document.querySelectorAll('[data-focus^="ch-"]').length`); console.log(`== ${tag} ИТОГ ${JSON.stringify({ ...R, trace: undefined })}`); await L.shot(`${tag}-zapusk.jpg`);
  if (process.env.USE) {
    await L.slow(1); await q(`document.querySelector('[data-focus^="ch-"]').focus();0`);
    await seg("каналы, зажата вниз 40", () => hold("ArrowDown", 40));
    await seg("телегид, открыть", async () => { await q(`document.querySelector('[data-focus="nav-guide"]').click();0`); await until('[data-focus="guide-grid"]'); }); await L.shot(`${tag}-gid.jpg`);
    await q(`document.querySelector('[data-focus="guide-grid"]').focus();0`); await seg("телегид, зажата вниз 40", () => hold("ArrowDown", 40));
    await seg("медиатека, открыть", async () => { await q(`document.querySelector('[data-focus="nav-kino"]').click();0`); await until(".kn-card"); }); await L.shot(`${tag}-media.jpg`);
    await q(`document.querySelector(".kn-card").focus();0`); await seg("медиатека, зажата вниз 25", () => hold("ArrowDown", 25)); await seg("медиатека, зажата вниз ещё 10", () => hold("ArrowDown", 10)); await L.shot(`${tag}-media-niz.jpg`);
    R.where = await L.focus(); console.log(`== ${tag} пульт ${R.where}, ошибок ${L.errors.length} ${L.errors.slice(0, 3).join(" ~ ").slice(0, 500)}`);
  }
} catch (e) { console.log(tag, "ERR", e.stack, L.errors.slice(0, 3)); await L.shot(`${tag}-err.jpg`).catch(() => 0); process.exitCode = 1; } finally { fs.writeFileSync(out, JSON.stringify(R)); await L.close(); }
process.exit(process.exitCode ?? 0);
