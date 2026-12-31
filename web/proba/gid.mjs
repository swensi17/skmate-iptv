// Телегид и список в плеере: node gid.mjs <dist> <метка> <каналов> <кругов>
import fs from "node:fs"; import { spawn } from "node:child_process"; import { lab, sleep } from "./lab.mjs";
const [dist, tag, NN, LAPS] = process.argv.slice(2), N = +NN, OLD = process.env.DPORT, RATE = 6, PROF = process.env.PROF;
const L = await lab({ dist, N, port: +(process.env.PORT || 8951), boot: 0, set: { preview: false } }), q = L.ev;
const R = { tag, N, laps: [] }, T0 = Date.now(), say = (...a) => console.log(`== ${tag}`, ...a);
const until = async (s, ms = 60000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await q(`!!document.querySelector(${JSON.stringify(s)})`)) return true; } catch {} await sleep(100); } throw new Error("нет " + s + " на " + await L.focus()); };
let py = null; const slow = async (on) => { if (!OLD) return L.slow(on ? RATE : 1); if (on) { py = spawn("python3", ["medl.py", process.env.PART, String(RATE)], { stdio: "ignore" }); await sleep(700); } else if (py) { const p = new Promise((r) => py.once("exit", r)); py.kill("SIGTERM"); await p; py = null; } };
const stat = (f) => { const t = fs.readFileSync(f, "utf8"), a = t.slice(t.lastIndexOf(")") + 2).split(" "); return (+a[11] + +a[12]) * 10; };
const cpu = () => { let m = 0; for (const p of fs.readdirSync("/proc")) if (/^\d+$/.test(p)) try { const c = fs.readFileSync(`/proc/${p}/cmdline`, "utf8"); if (/--type=renderer/.test(c)) m += stat(`/proc/${p}/task/${p}/stat`); } catch {} return m; };
const taps = (k, c, gap = 330) => async () => { for (let i = 0; i < c; i++) { void L.down(k); await sleep(40); void L.up(k); await sleep(gap - 40); } };
const hold = (k, c, gap = 80) => async () => { for (let i = 0; i < c; i++) { void L.down(k, i > 0); await sleep(gap); } await L.up(k); };
const place = () => q(`(function(){var e=document.activeElement,d=document.querySelector(".gd-day"),s=document.querySelector(".gd-label.sel .gd-name"),t=document.querySelector(".gd-cell.cur .gd-tt");return d?(d.textContent+"/"+(s?s.textContent:"")+"/"+(t?t.textContent.slice(0,30):"")):(e.getAttribute("data-focus")+" "+(e.textContent||"").slice(0,40))})()`);
const prof = {};
const addProf = (name, P) => { const by = new Map(P.nodes.map((n) => [n.id, n])), par = new Map(); for (const n of P.nodes) for (const c of n.children ?? []) par.set(c, n.id); const self = {}, all = {}; P.samples.forEach((id, i) => { const d = P.timeDeltas[i] / 1000, seen = new Set(); let n = by.get(id), top = true; while (n) { const f = n.callFrame, k = `${f.functionName || "?"}:${f.lineNumber + 1}`; if (top) { self[k] = (self[k] || 0) + d; top = false; } if (!seen.has(k)) { seen.add(k); all[k] = (all[k] || 0) + d; } n = by.get(par.get(n.id)); } }); prof[name] = { self, all }; };
let mode = "кадры", out = null;
const seg = async (name, f) => {
  if (mode === "кадры") { await q(`(function(){var a=window.__f=[];window.__go=true;var g=function(t){if(!window.__go)return;a.push(t);requestAnimationFrame(g)};requestAnimationFrame(g)})();0`); await f(); await q("0"); await sleep(300); const a = JSON.parse(await q(`window.__go=false;JSON.stringify(window.__f)`)); let long = 0, most = 0; for (let i = 1; i < a.length; i++) { const d = a[i] - a[i - 1]; if (d > 32) long++; if (d > most) most = d; } out[name] = { ...(out[name] ?? {}), "кадров": a.length - 1, "долгих": long, "%": Math.round(long / Math.max(1, a.length - 1) * 1000) / 10, "пауза": Math.round(most), "где": await place() }; }
  else if (mode === "цпу") { const a = cpu(); await f(); await q("0"); await sleep(300); out[name] = { ...(out[name] ?? {}), "цпу": cpu() - a }; }
  else { await L.send("Profiler.start"); await L.tracing(true); await f(); await sleep(300); await L.tracing(false); const P = (await L.send("Profiler.stop")).profile; addProf(name, P); const tr = {}; for (const k in L.trace) { const n = k.replace(/^\d+ /, ""); tr[n] = [Math.round((tr[n]?.[0] ?? 0) + L.trace[k][0]), (tr[n]?.[1] ?? 0) + L.trace[k][1]]; } prof[name].trace = tr; }
};
const run = async () => {
  await q(`document.querySelector('[data-focus="nav-live"]').click();0`); await sleep(1500);
  await seg("гид: открытие", async () => { await q(`document.querySelector('[data-focus="nav-guide"]').click();0`); await until(".gd-label"); await sleep(1500); });
  await until(".gd-cell", 240000); await sleep(1200);
  await seg("гид: покой", () => sleep(2500));
  await seg("гид: шаги вниз", taps("ArrowDown", 12)); await seg("гид: удержание вниз", hold("ArrowDown", 40)); await sleep(600);
  await seg("гид: шаги вверх", taps("ArrowUp", 12)); await seg("гид: удержание вверх", hold("ArrowUp", 30)); await sleep(600);
  await L.key("ArrowRight", 500);
  await seg("гид: шаги вправо", taps("ArrowRight", 10)); await seg("гид: удержание вправо, дни", hold("ArrowRight", 22)); await sleep(900);
  if (out && !R.shot) { R.shot = 1; await L.shot(`${tag}-gid.jpg`); }
  await seg("гид: удержание влево, дни", hold("ArrowLeft", 24)); await sleep(900); await seg("гид: шаги влево", taps("ArrowLeft", 6));
  await hold("ArrowRight", 30)(); await sleep(1200); await seg("гид: вниз в другом дне", taps("ArrowDown", 6)); await sleep(400);
  await L.key("Escape", 600); await q(`document.querySelector('[data-focus="nav-live"]').click();0`); await sleep(1800);
  for (let i = 0; i < 6 && !(await q(`!!document.querySelector(".player.pv")`)); i++) await L.key("Enter", 1800);
  await sleep(1500); for (let i = 0; i < 5 && (await q(`!!document.querySelector(".tb-hud:not(.out)")`)); i++) await L.key("Escape", 900);
  await seg("плеер: открытие списка", async () => { await L.key("ArrowLeft", 1500); if (!(await q(`!!document.querySelector(".tp")`))) await L.key("ArrowLeft", 1500); }); await until(".tp-row", 15000);
  await seg("плеер: шаги вниз", taps("ArrowDown", 12)); await seg("плеер: удержание вниз", hold("ArrowDown", 40)); await sleep(700);
  if (out && !R.shot2) { R.shot2 = 1; await L.shot(`${tag}-spisok.jpg`); }
  await seg("плеер: шаги вверх", taps("ArrowUp", 12)); await seg("плеер: удержание вверх", hold("ArrowUp", 20)); await sleep(700);
  await seg("передачи: открытие", () => L.key("ArrowRight", 1200)); await until(".gs-line, .gs-none", 15000);
  await seg("передачи: шаги вниз", taps("ArrowDown", 8)); await seg("передачи: удержание вниз", hold("ArrowDown", 16)); await sleep(500); await seg("передачи: удержание вверх", hold("ArrowUp", 16)); await sleep(500);
  await L.key("ArrowRight", 600); await seg("передачи: дни вниз и вверх", async () => { await taps("ArrowDown", 2, 700)(); await taps("ArrowUp", 2, 700)(); });
  if (out && !R.shot3) { R.shot3 = 1; await L.shot(`${tag}-peredachi.jpg`); }
  await L.key("ArrowLeft", 500); await L.key("ArrowLeft", 800);
  await seg("категории: открытие", () => L.key("ArrowLeft", 1200)); if (await q(`!!document.querySelector(".tp-cats")`)) { await seg("категории: шаги вниз", taps("ArrowDown", 6, 900)); await seg("категории: удержание вниз", hold("ArrowDown", 14)); await sleep(900); await L.key("ArrowRight", 600); } else say("НЕТ категорий", await L.focus());
  for (let i = 0; i < 6 && (await q(`!!document.querySelector(".player.pv")`)); i++) await L.key("Escape", 900);
};
const loop = () => q(`(function(){var t=performance.now(),x=0;for(var i=0;i<3e7;i++)x+=i%7;return performance.now()-t})()`);
try {
  await until('[data-focus^="ch-"]', 180000); say("каналы через", Date.now() - T0, "мс", await q("navigator.userAgent.slice(-60)"));
  await q(`document.querySelector('[data-focus="nav-guide"]').click();0`); await until(".gd-cell", 600000); say("гид через", Date.now() - T0, "мс"); await sleep(OLD ? 40000 : 25000);
  if (process.env.OTKR) { if (process.env.STIL) await q(`(function(){var s=document.createElement("style");s.textContent=${JSON.stringify(process.env.STIL)};document.head.appendChild(s)})();0`); const a = await loop(); await slow(true); const b = await loop(); out = { "замедление": Math.round(b / a * 10) / 10 }; await q(`document.querySelector('[data-focus="nav-live"]').click();0`); await sleep(1800); for (let i = 0; i < 6 && !(await q(`!!document.querySelector(".player.pv")`)); i++) await L.key("Enter", 1800); await sleep(1500); for (let i = 0; i < 5 && (await q(`!!document.querySelector(".tb-hud:not(.out)")`)); i++) await L.key("Escape", 900);
    for (const n of ["первое", "второе"]) { await seg("плеер: открытие списка, " + n, async () => { await L.key("ArrowLeft", 1500); if (!(await q(`!!document.querySelector(".tp")`))) await L.key("ArrowLeft", 1500); }); await until(".tp-row", 15000); for (let i = 0; i < 4 && (await q(`!!document.querySelector(".tp")`)); i++) await L.key("Escape", 900); }
    R.laps.push(out); say("ОТКР", JSON.stringify(out)); await slow(false); await Promise.race([L.close(), sleep(5000)]); process.exit(0); }
  if (PROF) { mode = "проф"; await L.send("Profiler.enable"); await L.send("Profiler.setSamplingInterval", { interval: 200 }); await run(); fs.writeFileSync(`p-${tag}.json`, JSON.stringify(prof)); 
    for (const n in prof) { const top = (o, k) => Object.entries(o).filter(([x]) => !/^\((root|program|idle)/.test(x)).sort((a, b) => b[1] - a[1]).slice(0, k).map(([x, v]) => `${x} ${Math.round(v * 10) / 10}`).join("; "); console.log(`## ${n}\n   всего: ${top(prof[n].all, 40)}\n   само: ${top(prof[n].self, 14)}\n   движок: ${Object.entries(prof[n].trace).sort((a, b) => b[1][0] - a[1][0]).slice(0, 16).map(([k, v]) => k + " " + v.join("/")).join("; ")}`); } }
  else for (let lap = 0; lap < +LAPS; lap++) { out = {}; await loop(); const a = await loop(); await slow(true); const b = await loop(); say(`круг ${lap + 1} цикл ${Math.round(a)} мс, с замедлением ${Math.round(b)} мс`); out["замедление"] = Math.round(b / a * 10) / 10; mode = "кадры"; await run(); await slow(false); mode = "цпу"; await run(); R.laps.push(out); fs.writeFileSync(`z-${tag}.json`, JSON.stringify(R)); say("круг", lap + 1, JSON.stringify(out)); }
  R.errors = L.errors.slice(0, 5); R.heap = OLD ? null : await L.heap(); say("ошибок", L.errors.length, L.errors.slice(0, 2).join(" ~ ").slice(0, 400), JSON.stringify(R.heap));
} catch (e) { console.log(tag, "ERR", e.stack, L.errors.slice(0, 6)); console.log(tag, "СТРАНИЦА", String(await q("location.href+' '+navigator.userAgent+' '+Object.keys(localStorage).length+' '+document.documentElement.outerHTML.slice(0,2500)").catch((x) => x))); await slow(false).catch(() => 0); await L.shot(`${tag}-err.jpg`).catch(() => 0); process.exitCode = 1; } finally { await slow(false).catch(() => 0); fs.writeFileSync(`z-${tag}.json`, JSON.stringify(R)); await Promise.race([L.close(), sleep(5000)]); }
process.exit(process.exitCode ?? 0);
