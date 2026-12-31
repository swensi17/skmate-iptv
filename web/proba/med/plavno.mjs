// web/proba/plavno.mjs   запуск: node proba/plavno.mjs <dist> <метка> <out.json>
// Прокрутка медиатеки: как едет картинка на экране и чего это стоит. Каждый режим начинается с нового входа, без показанных картинок.
// Режимы: сразу (как есть), плавно (scroll-behavior), слой (сдвиг рядов через transform, 160 мс, проба).
// Место берётся по ряду на экране, не по scrollTop. Каждый отрезок начинается с известной карточки. OLD=1: без IntersectionObserver.
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [dist, tag, out] = process.argv.slice(2), T = 1000 / 60;
const early = `${process.env.WEAK ? "Object.defineProperty(navigator,'hardwareConcurrency',{get:function(){return 2}});" : ""}${process.env.OLD ? "delete window.IntersectionObserver;delete window.IntersectionObserverEntry;" : ""}(()=>{
const ids=new Map(),idOf=e=>{if(!e)return 0;if(!ids.has(e))ids.set(e,ids.size+1);return ids.get(e)};
const page=()=>document.querySelector(".kn-page"),all=()=>Array.prototype.slice.call(document.querySelectorAll(".kn-row")),rowOf=e=>e&&e.closest?e.closest(".kn-row"):null;
const m=window.__s={way:[],last:0,keys:[],fr:[],blank:0,wait:0,run:0,layer:false};
document.addEventListener("keydown",()=>{m.keys.push(performance.now())},true);document.addEventListener("keyup",()=>{m.up=performance.now()},true);
document.addEventListener("focusin",e=>{const r=rowOf(e.target);if(r){m.last=all().indexOf(r)+1;m.way.push("р"+m.last)}else m.way.push("ВНЕ:"+(e.target.dataset&&e.target.dataset.focus||e.target.tagName))},true);
m.begin=()=>{m.way=[];m.keys=[]};
let top0=0;const an=new Map();
document.addEventListener("scroll",e=>{const p=page();if(e.target!==p)return;const d=p.scrollTop-top0;top0=p.scrollTop;if(!m.layer||!d)return;
 const near=all().filter(r=>{const b=r.getBoundingClientRect();return b.bottom>-700&&b.top<1780});if(!near.length)return;
 const f=rowOf(document.activeElement)||near[0],was=an.has(f)?new DOMMatrix(getComputedStyle(f).transform).m42:0,from=was+d;an.forEach(a=>a.cancel());an.clear();
 near.forEach(r=>{const a=r.animate([{transform:"translateY("+from+"px)"},{transform:"translateY(0px)"}],{duration:160,easing:"cubic-bezier(.2,.7,.3,1)"});an.set(r,a);a.onfinish=()=>{if(an.get(r)===a)an.delete(r)}})},true);
m.go=()=>{m.fr=[];m.blank=m.wait=0;const id=++m.run;let row=null,ry=0,card=null,cx=0,vy=0,vx=0;
 const f=t=>{if(id!==m.run)return;const a=document.activeElement;
  if(row&&row.isConnected)vy-=row.getBoundingClientRect().top-ry;if(card&&card.isConnected)vx-=card.getBoundingClientRect().left-cx;
  const r=rowOf(a);if(r){row=r;if(card!==a)card=a}if(row)ry=row.getBoundingClientRect().top;if(card)cx=card.getBoundingClientRect().left;
  const p=page();m.fr.push([t,vy,vx,idOf(a),p?p.scrollTop:0]);requestAnimationFrame(f)};requestAnimationFrame(f);
 const l=()=>{if(id!==m.run)return;const p=page();if(p){const b=p.getBoundingClientRect(),on=x=>{const r=x.getBoundingClientRect();return r.bottom>b.top+20&&r.top<b.bottom-20&&r.left<b.right&&r.right>b.left};
  for(const r of p.querySelectorAll(".kn-row"))if(on(r)&&!r.querySelector(".kn-card"))m.blank++;
  for(const w of p.querySelectorAll(".poster-img.wait"))if(on(w))m.wait++}setTimeout(l,100)};l()};
m.stop=()=>{m.run++;return{up:m.up,keys:m.keys,fr:m.fr,blank:m.blank,wait:m.wait}};
document.addEventListener("DOMContentLoaded",()=>{const s=document.createElement("style");s.textContent="html[data-glide] .kn-page,html[data-glide] .kn-strip{scroll-behavior:smooth}";s.textContent+="${/рамка/.test(process.env.VID||"") || !process.env.VID ? "" : ".kn-page .kn-card:focus .kn-pic{animation:none!important}"}${/слой/.test(process.env.VID||"") ? ".kn-page{will-change:transform}" : ""}";document.head.appendChild(s)})})();`.replace("(()=>{", process.env.VID && !/сдвиг/.test(process.env.VID) ? "Element.prototype.animate=undefined;(()=>{" : "(()=>{");
fs.copyFileSync(new URL("./v1.json", import.meta.url), "v1.json"); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
const L = await lab({ ...(process.env.LOOK ? { seedExtra: `localStorage.setItem('skmate.look','${process.env.LOOK}');` } : {}), dist, N: 300, port: 8951, boot: 100, first: 1, early, set: { preview: false, ...(process.env.MOTION ? { motion: process.env.MOTION } : {}) } }), q = L.ev;
// Второе подключение к той же вкладке: lab.mjs не отдаёт моменты кадров.
const prof = fs.readdirSync(".").filter((x) => x.startsWith("prof-") && fs.existsSync(`${x}/DevToolsActivePort`)).sort((a, b) => fs.statSync(b).mtimeMs - fs.statSync(a).mtimeMs)[0];
const dp = fs.readFileSync(`${prof}/DevToolsActivePort`, "utf8").split("\n")[0], tab = (await (await fetch(`http://127.0.0.1:${dp}/json`)).json()).find((t) => t.type === "page");
const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; }); let evs = null; let n = 0, cc = { DrawFrame: 0, DroppedFrame: 0 }, ended;
ws.onmessage = (e) => { const d = JSON.parse(e.data); if (d.method === "Tracing.dataCollected") for (const x of d.params.value) { if (evs) evs.push(x); if (x.name in cc) cc[x.name]++; } else if (d.method === "Tracing.tracingComplete") ended?.(); };
const two = (method, params = {}) => ws.send(JSON.stringify({ id: ++n, method, params }));
const trace = async (on) => { if (on) { cc = { DrawFrame: 0, DroppedFrame: 0 }; two("Tracing.start", { transferMode: "ReportEvents", traceConfig: { includedCategories: ["devtools.timeline.frame", "disabled-by-default-devtools.timeline.frame"].concat(evs ? ["devtools.timeline", "disabled-by-default-devtools.timeline", "toplevel", "disabled-by-default-v8.gc"] : []) } }); await sleep(150); } else { const p = new Promise((r) => { ended = r; }); two("Tracing.end"); await Promise.race([p, sleep(5000)]); } };
/** Процессор всех процессов Chrome, мс: главный поток, композитор, растеризация. */
const chrome = () => { let s = 0; for (const p of fs.readdirSync("/proc")) if (/^\d+$/.test(p)) try { const t = fs.readFileSync(`/proc/${p}/stat`, "utf8"); if (/\(chrome/.test(t)) { const a = t.slice(t.lastIndexOf(")") + 2).split(" "); s += (+a[11] + +a[12]) * 10; } } catch {} return s; };
/** Самая долгая задача главного потока на отрезке и что в ней: имя, мс вместе с вложенным. */
const worst = (es) => {
  const run = es.filter((e) => e.ph === "X" && /RunTask$/.test(e.name) && e.dur > 20000), names = /^(FunctionCall|EventDispatch|TimerFire|FireAnimationFrame|RunMicrotasks|UpdateLayoutTree|Layout|PrePaint|Paint|Layerize|Commit|HitTest|MinorGC|MajorGC|V8\.GC\w*|BlinkGC\w*|IntersectionObserverController::computeIntersections|Decode Image|ImageDecodeTask|Decode LazyPixelRef|RasterTask|ParseHTML)$/;
  const mainT = es.filter((e) => e.name === "UpdateLayoutTree").map((e) => `${e.pid}:${e.tid}`).sort((a, b) => 0)[0];
  const best = run.filter((e) => `${e.pid}:${e.tid}` === mainT).sort((a, b) => b.dur - a.dur).slice(0, 2), sum = (a) => { const o = {}; for (const e of a) o[e.name] = (o[e.name] || 0) + e.dur / 1000; return Object.fromEntries(Object.entries(o).sort((x, y) => y[1] - x[1]).slice(0, 7).map(([k, v]) => [k, Math.round(v)])); };
  const other = sum(es.filter((e) => e.ph === "X" && /Decode|RasterTask|GC/.test(e.name)));
  return { "задачи": best.map((b) => ({ "мс": Math.round(b.dur / 1000), "в ней": sum(es.filter((e) => e.ph === "X" && e.pid === b.pid && e.tid === b.tid && names.test(e.name) && e.ts >= b.ts && e.ts + e.dur <= b.ts + b.dur)) })), "за отрезок": other };
};
const task = async () => Object.fromEntries((await L.send("Performance.getMetrics")).metrics.map((x) => [x.name, x.value]));
const until = async (s) => { for (let i = 0; i < 1200; i++) { try { if (await q(`!!document.querySelector(${JSON.stringify(s)})`)) return; } catch {} await sleep(50); } throw new Error("нет " + s); };
const at = async (t0, ms) => { const d = t0 + ms - Date.now(); if (d > 0) await sleep(d); };
/** Нажатия раз в 400 мс, как рукой. Сколько картинок запрошено, пока кнопка в деле, видно по [asked]. */
let asked = 0, from = 0;
const taps = async (k, c, gap = 400) => { const t = Date.now(); for (let i = 0; i < c; i++) { await at(t, i * gap); void L.down(k); await sleep(60); void L.up(k); } asked = L.n.img - from; await at(t, c * gap); };
const hold = async (k, c, gap = 100) => { const t = Date.now(); for (let i = 0; i < c; i++) { await at(t, i * gap); void L.down(k, i > 0); } await at(t, c * gap); asked = L.n.img - from; await L.up(k); await sleep(700); };
/** С какого ряда начинать (0: где стоит), что нажимать, ось, направление. */
const SEGS = [["холод, шаги вниз", 1, () => taps("ArrowDown", 8), 1, 1], ["холод, зажата вниз", 0, () => hold("ArrowDown", 16), 1, 1],
  ["шаги вниз", 2, () => taps("ArrowDown", 8), 1, 1], ["зажата вниз", 10, () => hold("ArrowDown", 16), 1, 1], ["шаги вверх", 24, () => taps("ArrowUp", 8), 1, -1], ["зажата вверх", 25, () => hold("ArrowUp", 16), 1, -1], ["зажата вправо", 10, () => hold("ArrowRight", 10), 2, 1]];
/** Рывок числом. ax: 1 по вертикали, 2 вдоль ряда; way: куда должно ехать. */
function rough(fr, ax, way) {
  let lost = 0, gap = 0, jump = 0, back = 0, stops = 0; const bump = [], d = fr.slice(1).map((f, i) => ({ dt: f[0] - fr[i][0], d: f[ax] - fr[i][ax] }));
  d.forEach((x, i) => { lost += Math.max(0, Math.round(x.dt / T) - 1); gap = Math.max(gap, x.dt); jump = Math.max(jump, Math.abs(x.d)); if (x.d * way < -1) back++;
    const a = d[i - 1], b = d[i + 1]; if (!a || !b || !a.d || !b.d) return; if (!x.d) stops++;
    bump.push(Math.abs(x.d / x.dt - (a.d / a.dt + b.d / b.dt) / 2) * T); });
  bump.sort((x, y) => x - y); const moving = d.filter((x) => x.d).length;
  return { "кадров движения": moving, "скачок за кадр, px": Math.round(jump), "неровность p95, px": bump.length ? Math.round(bump[Math.floor(bump.length * .95)] * 10) / 10 : null, "стоянок": stops, "назад": back, "потеряно кадров": lost, "дыра, мс": Math.round(gap) };
}
/** Сами шаги: длина каждого на экране, задержка от нажатия, сдвиг без нажатия. */
function walk(s, ax, glide) {
  const fr = s.fr, step = [], late = [], ks = s.keys.slice(); let still = 9, self = 0, key = -1e9;
  for (let i = 1; i < fr.length; i++) { const d = Math.round((fr[i][ax] - fr[i - 1][ax]) * 10) / 10; let k = null;
    while (ks.length && ks[0] <= fr[i][0]) { k = ks.shift(); key = k; }
    if (Math.abs(d) < .3) { still++; continue; }
    if (!glide || still >= 3) step.push(d); else step[step.length - 1] += d;
    if (k !== null) late.push(fr[i][0] - k); else if (!glide && fr[i][3] === fr[i - 1][3]) self++; still = 0; }
  const abs = step.map((x) => Math.round(Math.abs(x))).sort((a, b) => a - b);
  return { "шаг наименьший, px": abs[0] ?? 0, "шаг медиана, px": abs[abs.length >> 1] ?? 0, "шаг наибольший, px": abs[abs.length - 1] ?? 0, "сдвиг без нажатия": glide ? null : self, list: step.map(Math.round) };
}
/** Где встал главный поток: под кнопкой или после того, как её отпустили. */
function holes(s) { let held = 0, after = 0, when = null; for (let i = 1; i < s.fr.length; i++) { const d = s.fr[i][0] - s.fr[i - 1][0]; if (s.fr[i - 1][0] < s.up - 5) held = Math.max(held, d); else { if (d > after) when = Math.round(s.fr[i - 1][0] - s.up); after = Math.max(after, d); } } return { "пауза под кнопкой, мс": Math.round(held), "пауза после отпускания, мс": Math.round(after), "через, мс": when }; }
const R = {}, MODES = (process.env.MODES || "сразу,плавно,слой").split(",");
/** Пульт ставится на первую видимую карточку ряда и проверяется, что он там. */
async function place(r) {
  await q(`(()=>{document.documentElement.removeAttribute("data-glide");__s.layer=false;document.querySelectorAll(".kn-row")[${r - 1}].scrollIntoView();return 0})()`);
  for (let i = 0; i < 60; i++) { await sleep(50); if (await q(`!!document.querySelectorAll(".kn-row")[${r - 1}].querySelector(".kn-card")`)) break; }
  await q(`(()=>{const x=document.querySelectorAll(".kn-row")[${r - 1}];x.querySelector(".kn-strip").scrollLeft=0;x.querySelector(".kn-card").focus();return 0})()`); await sleep(1500);
}
async function pass(mode, kind) {
  await L.slow(1); await L.send("Page.navigate", { url: "about:blank" }); await sleep(400); await L.send("Network.clearBrowserCache"); await L.send("Page.navigate", { url: "http://127.0.0.1:8951/" }); await sleep(300);
  await until('[data-focus="nav-kino"]'); await sleep(2500); await q(`document.querySelector('[data-focus="nav-kino"]').click();0`); await until(".kn-card"); await sleep(1500);
  for (const [name, start, act, ax, way] of SEGS) {
    const o = ((R[mode] ??= {})[name] ??= {}); if (start) await place(start);
    // Замедление Chrome крутит процессор вхолостую: нагрузку мерить без него и без чтения раскладки по кадрам.
    await L.slow(kind !== "нагрузка" ? 4 : 1); await q(`document.documentElement.toggleAttribute("data-glide",${mode === "плавно"});__s.layer=${mode === "слой"};0`); await sleep(500);
    const a0 = await q(`(()=>{const r=document.activeElement&&document.activeElement.closest(".kn-row");return r?Array.prototype.indexOf.call(document.querySelectorAll(".kn-row"),r)+1:0})()`); if (!a0 || start && a0 !== start) throw new Error(`${name}: пульт на ряду ${a0}, ждали ${start}`);
    await q("__s.begin();0"); from = L.n.img;
    if (kind === "разбор") { evs = []; await trace(true); await act(); await trace(false); o["разбор"] = worst(evs); evs = null; console.log(`== ${tag} РАЗБОР ${name}: ${JSON.stringify(o["разбор"])}`); }
    else if (kind === "ход") {
      await trace(true); await q("__s.go();0"); await act(); const s = await q("__s.stop()"); await trace(false);
      Object.assign(o, rough(s.fr, ax, way), walk(s, ax, mode !== "сразу"), { "пустых рядов": s.blank, "пустых картинок": s.wait, "нарисовано": cc.DrawFrame, "сорвано композитором": cc.DrawFrame ? cc.DroppedFrame : null, ...holes(s) });
    } else {
      const a = await task(), c = chrome(); await act(); const b = await task(), all = chrome() - c, main = Math.round((b.TaskDuration - a.TaskDuration) * 1000), paint = Math.round((b.RecalcStyleDuration - a.RecalcStyleDuration + b.LayoutDuration - a.LayoutDuration) * 1000);
      const e = await q("({way:__s.way,last:__s.last})"), n = ax === 2 ? e.way.length : Math.abs(e.last - a0);
      Object.assign(o, { "пройдено": n, "главный поток, мс": main, "стили и раскладка, мс": paint, "весь Chrome, мс": all, "главный на шаг, мс": n ? Math.round(main / n * 10) / 10 : null, "Chrome на шаг, мс": n ? Math.round(all / n) : null, "ушёл из рядов": e.way.filter((x) => x.startsWith("ВНЕ")).length, "картинок под кнопкой": asked, way: e.way });
    }
    await L.slow(1);
  }
}
try {
  await until('[data-focus="nav-kino"]'); await L.send("Performance.enable"); await L.send("Network.enable"); await sleep(2000);
  const t = Date.now(), turn = Number(process.env.TURN || 0) % MODES.length, order = MODES.slice(turn).concat(MODES.slice(0, turn));
  for (const mode of order) for (const kind of ["ход", "нагрузка", "разбор"]) await pass(mode, kind);
  // Проверка самого замера: сдвиг ряда через transform на 10 px за кадр должен быть виден как 20 движений по 10, при неподвижном scrollTop.
  await place(10); const own = await q(`new Promise(done=>{__s.go();let i=0;const r=document.activeElement.closest(".kn-row");const f=()=>{if(++i>25){r.style.transform="";done(__s.stop().fr);return}if(i<=20)r.style.transform="translateY("+(-10*i)+"px)";requestAnimationFrame(f)};requestAnimationFrame(f)})`);
  console.log(`== ${tag} САМОПРОВЕРКА движения ${own.slice(1).map((x, i) => Math.round(x[1] - own[i][1])).join(" ")} | scrollTop изменился на ${own[own.length - 1][4] - own[0][4]}`);
  // Прыжок в поиск с других столбцов.
  for (const col of [2, 4]) { await place(24); await q(`document.activeElement.closest(".kn-row").querySelectorAll(".kn-card")[${col - 1}].focus();0`); await sleep(800); await q("__s.begin();0"); await taps("ArrowUp", 9); console.log(`== ${tag} ВВЕРХ со столбца ${col}: ${(await q("__s.way")).join(" ")}`); }
  console.log(`== ${tag} замер шёл ${Math.round((Date.now() - t) / 1000)} с, ошибок ${L.errors.length} ${L.errors[0] ?? ""}`);
  await L.shot(`${out.replace(".json", "")}-plavno.jpg`);
  // Память: шесть кругов по всем рядам, на каждом круге после покоя.
  await place(1); for (let k = 0; k < (process.env.TURN === "0" ? 8 : 0); k++) { await hold("ArrowDown", 45, 90); await sleep(2500); await hold("ArrowUp", 40, 90); await sleep(3500); const m = await L.heap(); console.log(`== ${tag} ПАМЯТЬ круг ${k + 1}: ${m.mb} МБ, узлов ${m.nodes}, собрано рядов ${await q(`Array.prototype.filter.call(document.querySelectorAll(".kn-row"),r=>r.querySelector(".kn-card")).length`)}, в документе ${await q(`document.getElementsByTagName("*").length`)}`); (R["память"] ??= []).push(m); await place(1); }
} catch (e) { console.log(tag, "ERR", e.stack); process.exitCode = 1; } finally { fs.writeFileSync(out, JSON.stringify(R)); ws.close(); await L.close(); }
process.exit(process.exitCode ?? 0);
