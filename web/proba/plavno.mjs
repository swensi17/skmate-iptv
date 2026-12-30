// web/proba/plavno.mjs   запуск: node proba/plavno.mjs <dist> <метка> <out.json>
// Прокрутка медиатеки: рывок числом и нагрузка с плавным ходом и без него. Четыре прохода, около минуты без загрузки.
// Текст из zadanie/plavno/8-skeptik.md, добавлены: длина шагов, сдвиг ряда на экране, задержка нажатия.
// OLD=1: как на старом телевизоре, без IntersectionObserver.
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [dist, tag, out] = process.argv.slice(2), T = 1000 / 60;
const early = `${process.env.OLD ? "delete window.IntersectionObserver;delete window.IntersectionObserverEntry;" : ""}(()=>{
let row=null,ids=new Map();const idOf=e=>{if(!e)return 0;if(!ids.has(e))ids.set(e,ids.size+1);return ids.get(e)};
document.addEventListener("keydown",e=>{m.keys.push(performance.now())},true);
const m=window.__s={way:[],keys:[],fr:[],foc:[],blank:0,wait:0,looks:0,run:0};
const page=()=>document.querySelector(".kn-page");
document.addEventListener("focusin",e=>{const c=e.target.closest&&e.target.closest(".kn-card");m.way.push((e.target.closest&&e.target.closest(".kn-row")?"р"+(1+Array.prototype.indexOf.call(document.querySelectorAll(".kn-row"),e.target.closest(".kn-row"))):"ВНЕ:"+(e.target.dataset&&e.target.dataset.focus||e.target.tagName)));m.foc.push(c?Array.prototype.indexOf.call(document.querySelectorAll(".kn-row"),c.closest(".kn-row")):-1)},true);
m.go=()=>{m.fr=[];m.foc=[];m.way=[];m.keys=[];m.blank=m.wait=m.looks=0;const id=++m.run;
 const f=t=>{if(id!==m.run)return;const p=page(),s=document.activeElement&&document.activeElement.closest(".kn-strip");row=document.activeElement&&document.activeElement.closest(".kn-row");m.fr.push([t,p?p.scrollTop:0,s?s.scrollLeft:0,idOf(document.activeElement),idOf(row),row?row.getBoundingClientRect().top:0]);requestAnimationFrame(f)};requestAnimationFrame(f);
 const l=()=>{if(id!==m.run)return;const p=page();if(p){const b=p.getBoundingClientRect(),on=x=>{const r=x.getBoundingClientRect();return r.bottom>b.top+20&&r.top<b.bottom-20&&r.left<b.right&&r.right>b.left};m.looks++;
  for(const r of p.querySelectorAll(".kn-row"))if(on(r)&&!r.querySelector(".kn-card"))m.blank++;
  for(const w of p.querySelectorAll(".poster-img.wait"))if(on(w))m.wait++}setTimeout(l,100)};l()};
m.stop=()=>{m.run++;return{way:m.way,keys:m.keys,at:Array.prototype.indexOf.call(document.querySelectorAll(".kn-row"),row)+1,of:document.querySelectorAll(".kn-row").length,fr:m.fr,foc:m.foc,blank:m.blank,wait:m.wait,looks:m.looks}};
document.addEventListener("DOMContentLoaded",()=>{const s=document.createElement("style");s.textContent="html[data-glide] .kn-page,html[data-glide] .kn-strip{scroll-behavior:smooth}";document.head.appendChild(s)})})();`;
fs.copyFileSync(new URL("./v1.json", import.meta.url), "v1.json"); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
const L = await lab({ dist, N: 300, port: 8951, boot: 100, first: 1, early, set: { preview: false } }), q = L.ev;
// Второе подключение к той же вкладке: lab.mjs не отдаёт моменты кадров.
const prof = fs.readdirSync(".").filter((x) => x.startsWith("prof-") && fs.existsSync(`${x}/DevToolsActivePort`)).sort((a, b) => fs.statSync(b).mtimeMs - fs.statSync(a).mtimeMs)[0];
const dp = fs.readFileSync(`${prof}/DevToolsActivePort`, "utf8").split("\n")[0], tab = (await (await fetch(`http://127.0.0.1:${dp}/json`)).json()).find((t) => t.type === "page");
const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; }); let n = 0, cc = { DrawFrame: 0, DroppedFrame: 0 }, ended;
ws.onmessage = (e) => { const d = JSON.parse(e.data); if (d.method === "Tracing.dataCollected") for (const x of d.params.value) { if (x.name in cc) cc[x.name]++; } else if (d.method === "Tracing.tracingComplete") ended?.(); };
const two = (method, params = {}) => ws.send(JSON.stringify({ id: ++n, method, params }));
const trace = async (on) => { if (on) { cc = { DrawFrame: 0, DroppedFrame: 0 }; two("Tracing.start", { transferMode: "ReportEvents", traceConfig: { includedCategories: ["devtools.timeline.frame", "disabled-by-default-devtools.timeline.frame"] } }); await sleep(150); } else { const p = new Promise((r) => { ended = r; }); two("Tracing.end"); await Promise.race([p, sleep(5000)]); } };
/** Процессор всех процессов Chrome, мс: главный поток, композитор, растеризация. */
const chrome = () => { let s = 0; for (const p of fs.readdirSync("/proc")) if (/^\d+$/.test(p)) try { const t = fs.readFileSync(`/proc/${p}/stat`, "utf8"); if (/\(chrome/.test(t)) { const a = t.slice(t.lastIndexOf(")") + 2).split(" "); s += (+a[11] + +a[12]) * 10; } } catch {} return s; };
const task = async () => Object.fromEntries((await L.send("Performance.getMetrics")).metrics.map((x) => [x.name, x.value]));
const until = async (s) => { for (let i = 0; i < 1200; i++) { try { if (await q(`!!document.querySelector(${JSON.stringify(s)})`)) return; } catch {} await sleep(50); } throw new Error("нет " + s); };
const at = async (t0, ms) => { const d = t0 + ms - Date.now(); if (d > 0) await sleep(d); };
/** Нажатия раз в 400 мс, как рукой: отложенная догрузка (180 мс после отпускания) попадает между ними. */
const taps = async (k, c, gap = 400) => { const t = Date.now(); for (let i = 0; i < c; i++) { await at(t, i * gap); void L.down(k); await sleep(60); void L.up(k); } await at(t, c * gap); };
const hold = async (k, c, gap = 100) => { const t = Date.now(); for (let i = 0; i < c; i++) { await at(t, i * gap); void L.down(k, i > 0); } await at(t, c * gap); await L.up(k); await sleep(500); };
const SEGS = [["шаги вниз", () => taps("ArrowDown", 8), 1, 1], ["зажата вниз", () => hold("ArrowDown", 16), 1, 1], ["шаги вверх", () => taps("ArrowUp", 8), 1, -1], ["зажата вверх", () => hold("ArrowUp", 14), 1, -1], ["зажата вправо", () => hold("ArrowRight", 10), 2, 1], ["покой", () => sleep(2000), 1, 1]];
/** Рывок числом. ax: 1 по вертикали, 2 вдоль ряда; way: куда должно ехать. */
function rough(fr, ax, way) {
  let lost = 0, gap = 0, jump = 0, back = 0, stops = 0; const bump = [], d = fr.slice(1).map((f, i) => ({ dt: f[0] - fr[i][0], d: f[ax] - fr[i][ax] }));
  d.forEach((x, i) => { lost += Math.max(0, Math.round(x.dt / T) - 1); gap = Math.max(gap, x.dt); jump = Math.max(jump, Math.abs(x.d)); if (x.d * way < -1) back++;
    const a = d[i - 1], b = d[i + 1]; if (!a || !b || !a.d || !b.d) return; if (!x.d) stops++;
    bump.push(Math.abs(x.d / x.dt - (a.d / a.dt + b.d / b.dt) / 2) * T); });
  bump.sort((x, y) => x - y); const moving = d.filter((x) => x.d).length;
  return { "кадров движения": moving, "скачок за кадр, px": Math.round(jump), "неровность p95, px": bump.length ? Math.round(bump[Math.floor(bump.length * .95)] * 10) / 10 : null, "стоянок": stops, "назад": back, "потеряно кадров": lost, "дыра, мс": Math.round(gap) };
}
/** Сами шаги: длина каждого, задержка от нажатия, и что сдвинулось без нажатия. */
function walk(s, ax, glide) {
  const fr = s.fr, step = []; let still = 9, self = 0, slid = 0, slidMax = 0; const late = [], ks = s.keys.slice();
  for (let i = 1; i < fr.length; i++) { const d = fr[i][ax] - fr[i - 1][ax], same = fr[i][3] === fr[i - 1][3];
    if (d) { if (!glide || still >= 3) step.push(d); else step[step.length - 1] += d; if (same && !glide) self++;
      if (still || !glide) { let k = null; while (ks.length && ks[0] <= fr[i][0]) k = ks.shift(); if (k !== null) late.push(fr[i][0] - k); } still = 0; } else still++;
    if (ax === 1 && fr[i][4] && fr[i][4] === fr[i - 1][4]) { const off = Math.abs(fr[i][5] - fr[i - 1][5] + d); if (off > 1) { slid++; slidMax = Math.max(slidMax, off); } } }
  late.sort((a, b) => a - b); const abs = step.map((x) => Math.round(Math.abs(x))).sort((a, b) => a - b);
  return { "шагов": step.length, "шаг медиана, px": abs[abs.length >> 1] ?? 0, "шаг наименьший, px": abs[0] ?? 0, "шаг наибольший, px": abs[abs.length - 1] ?? 0, "сдвиг без нажатия": glide ? null : self, "ряд съехал сам": slid, "съехал на, px": Math.round(slidMax), "от нажатия до сдвига, мс": late.length ? Math.round(late[late.length >> 1]) : null, "то же худшее, мс": late.length ? Math.round(late[late.length - 1]) : null, "ряд в конце": s.at, "рядов всего": s.of, list: step.map(Math.round), way: s.way };
}
const R = {};
async function pass(mode, kind) {
  await q(`document.documentElement.toggleAttribute("data-glide",${mode === "плавно"});document.querySelector(".kn-page").style.scrollBehavior="auto";document.querySelector(".kn-page").scrollTop=0;document.querySelector(".kn-page").style.scrollBehavior="";0`); await sleep(900);
  await q(`(document.querySelector('[data-focus^="kn-top-"]')||document.querySelector(".kn-card")).focus();0`);
  // Замедление Chrome крутит процессор вхолостую: нагрузку процессов мерить только без него.
  await L.slow(kind === "ход" ? 4 : 1); await sleep(600);
  for (const [name, act, ax, way] of SEGS) {
    const o = ((R[mode] ??= {})[name] ??= {});
    if (kind === "ход") {
      await trace(true); await q("__s.go();0"); await act(); const s = await q("__s.stop()"); await trace(false);
      const rows = s.foc.filter((x) => x >= 0), leap = rows.slice(1).filter((x, i) => Math.abs(x - rows[i]) > 1).length + s.foc.filter((x) => x < 0).length;
      Object.assign(o, rough(s.fr, ax, way), walk(s, ax, mode === "плавно"), { "кадров всего": s.fr.length, "время, мс": Math.round(s.fr[s.fr.length - 1][0] - s.fr[0][0]), "перепрыгнуто рядов": leap, "пустых рядов": s.blank, "пустых картинок": s.wait, "нарисовано": cc.DrawFrame, "сорвано композитором": cc.DrawFrame ? cc.DroppedFrame : null });
    } else {
      const a = await task(), c = chrome(); await act(); const b = await task(); const ms = (k) => Math.round((b[k] - a[k]) * 1000);
      Object.assign(o, { "главный поток, мс": ms("TaskDuration"), "стили и раскладка, мс": ms("RecalcStyleDuration") + ms("LayoutDuration"), "весь Chrome, мс": chrome() - c });
    }
  }
}
try {
  await until('[data-focus="nav-kino"]'); await L.send("Performance.enable"); await sleep(3000);
  await q(`document.querySelector('[data-focus="nav-kino"]').click()`); await until(".kn-card"); await sleep(1500);
  await q(`document.querySelector('[data-focus^="kn-top-"],.kn-card').focus()`); await sleep(1000);
  // Первый проход: ряды ещё не созданы, картинок нет. Дальше 2.9.31 держит всё созданное, поэтому её цена видна только здесь.
  const cold = async (name, act, way) => { const a = await task(), c = chrome(); await q("__s.go();0"); await act(); const s = await q("__s.stop()"), b = await task(), ms = (k) => Math.round((b[k] - a[k]) * 1000);
    const o = { ...rough(s.fr, 1, way), ...walk(s, 1, false), "пустых рядов": s.blank, "пустых картинок": s.wait, "главный поток, мс": ms("TaskDuration"), "стили и раскладка, мс": ms("RecalcStyleDuration") + ms("LayoutDuration"), "весь Chrome, мс": chrome() - c };
    (R["первый"] ??= {})[name] = o; for (const k in o) console.log(`== ${tag} ПЕРВЫЙ ${name} ${k} ${Array.isArray(o[k]) ? o[k].join(" ") : o[k]}`); };
  await cold("шаги вниз", () => taps("ArrowDown", 8), 1); await cold("зажата вниз", () => hold("ArrowDown", 16), 1); await cold("зажата вверх", () => hold("ArrowUp", 34), -1); await sleep(1500); // картинки уже в кеше
  const t = Date.now(), order = Number(process.env.TURN || 0) % 2 ? ["плавно", "сразу"] : ["сразу", "плавно"];
  for (const kind of ["ход", "нагрузка"]) for (const mode of order) await pass(mode, kind);
  console.log(`== ${tag} замер шёл ${Math.round((Date.now() - t) / 1000)} с, ошибок ${L.errors.length}`);
  for (const [name] of SEGS) for (const k of Object.keys(R["сразу"][name])) if (k === "way") console.log(`== ${tag} ${name} ФОКУС ${R["сразу"][name].way.join(" ")}`); else if (k === "list") console.log(`== ${tag} ${name} ШАГИ сразу ${R["сразу"][name].list.join(" ")} | плавно ${R["плавно"][name].list.join(" ")}`); else console.log(`== ${tag} ${name.padEnd(14)} ${k.padEnd(24)} сразу ${String(R["сразу"][name][k]).padStart(6)}   плавно ${String(R["плавно"][name][k]).padStart(6)}`);
  await L.shot(`${out.replace(".json", "")}-plavno.jpg`);
} catch (e) { console.log(tag, "ERR", e.stack); process.exitCode = 1; } finally { fs.writeFileSync(out, JSON.stringify(R)); ws.close(); await L.close(); }
process.exit(process.exitCode ?? 0);
