// Чем двигать ряд медиатеки: node dvizh.mjs <dist> <метка> <out.json>. Нажатия из node, кадры из трассы композитора (одни часы).
import fs from "node:fs"; import { lab, sleep, RAW } from "./lab.mjs";
const [dist, tag, out] = process.argv.slice(2), PORT = 8951, TURN = Number(process.env.TURN || 0), RATE = Number(process.env.RATE || 6);
const WAYS = (process.env.WAYS || "сразу,слои рядов,прокрутка,короткий,короткий и слой,рамка,сразу2").split(",");
const early = `(function(){
${process.env.DPORT ? `var B="http://127.0.0.1:${PORT}",re=function(u){u=String(u&&u.url||u);if(/nutrokstore/.test(u))return B+"/nk/"+u.split("?")[0].split("/").pop();if(/tmdb.org.t.p|ytimg|googleusercontent/.test(u))return B+"/im"+u.replace(/^https?:..[^/]+/,"");return u};
if(window.fetch){var of=window.fetch;window.fetch=function(u,o){return of.call(window,re(u)===String(u&&u.url||u)?u:re(u),o)}}var op=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(a,u){arguments[1]=re(u);return op.apply(this,arguments)};
var d=Object.getOwnPropertyDescriptor(HTMLImageElement.prototype,"src");Object.defineProperty(HTMLImageElement.prototype,"src",{configurable:true,enumerable:true,get:d.get,set:function(u){d.set.call(this,re(u))}});var sa=Element.prototype.setAttribute;Element.prototype.setAttribute=function(k,v){return sa.call(this,k,this.tagName==="IMG"&&k==="src"?re(v):v)};` : ""}
var w=window.__w={way:"",held:false,ran:0},top0=0,live=[],to=null,E="cubic-bezier(.2,.7,.3,1)";
var page=function(){return document.querySelector(".kn-page")};
document.addEventListener("keydown",function(e){w.held=!!e.repeat;live.forEach(function(a){a.cancel()});live=[];if(to!==null){var p=page();to=null;w.n++;if(p)p.scrollTop=w.to;}},true);
w.zero=function(){top0=page().scrollTop};
document.addEventListener("scroll",function(e){var p=page();if(!p||e.target!==p)return;if(to!==null)return;var d=p.scrollTop-top0,was=top0;top0=p.scrollTop;if(!d||w.held||!w.way)return;
 if(w.way==="слои рядов"){w.ran++;[].slice.call(document.querySelectorAll(".kn-row")).forEach(function(r){var b=r.getBoundingClientRect();if(b.bottom>-400&&b.top<1480)live.push(r.animate([{transform:"translateY("+d+"px)"},{transform:"none"}],{duration:150,easing:E}))})}
 else if(w.way.indexOf("короткий")===0){w.ran++;live.push(p.animate([{transform:"translateY("+(d>0?36:-36)+"px)"},{transform:"none"}],{duration:140,easing:E}))}
 else if(w.way==="прокрутка"){w.ran++;to=w.to=top0;var me=w.n=(w.n||0)+1,t0=performance.now();p.scrollTop=was;var f=function(t){if(me!==w.n)return;var k=Math.min(1,Math.max(0,(t-t0)/150));if(k===1){p.scrollTop=to;top0=to;setTimeout(function(){if(me===w.n)to=null},0);return}p.scrollTop=was+(to-was)*(1-(1-k)*(1-k));requestAnimationFrame(f)};requestAnimationFrame(f)}
},true);
document.addEventListener("DOMContentLoaded",function(){var s=document.createElement("style");s.textContent="@keyframes w-on{from{transform:scale(.96)}to{transform:none}}html[data-w='рамка'] .kn-card:focus .kn-pic{animation:w-on 110ms ease-out}html[data-w='короткий и слой'] .kn-page{will-change:transform}";document.head.appendChild(s)});
w.set=function(x){w.way=x;w.ran=0;document.documentElement.setAttribute("data-w",x)};
})();`;
fs.copyFileSync(new URL("./v1.json", import.meta.url), "v1.json"); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
const stat = (f) => { const t = fs.readFileSync(f, "utf8"), a = t.slice(t.lastIndexOf(")") + 2).split(" "); return (+a[11] + +a[12]) * 10; };
const cpu = () => { let main = 0, all = 0; for (const p of fs.readdirSync("/proc")) if (/^\d+$/.test(p)) try { const c = fs.readFileSync(`/proc/${p}/cmdline`, "utf8"); if (!/chrome/.test(c) || !/^(\S*\/)?chrome\0|chrome-linux\/chrome|opt\/google/.test(c)) continue; all += stat(`/proc/${p}/stat`); if (/--type=renderer/.test(c)) main = Math.max(main, stat(`/proc/${p}/task/${p}/stat`)); } catch {} return { main, all }; };
const L = await lab({ dist, N: 300, G: 300, port: PORT, boot: 0, first: 1, early, set: { preview: false, motion: "on" } }), q = L.ev, now = () => Number(process.hrtime.bigint() / 1000n) / 1000;
const until = async (s, ms = 120000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await q(`!!document.querySelector(${JSON.stringify(s)})`)) return; } catch {} await sleep(100); } throw new Error("нет " + s); };
const quiet = async (ms, most) => { const t = Date.now(); let last = cpu().main, still = Date.now(); while (Date.now() - t < most) { await sleep(200); const n = cpu().main; if (n - last > 30) still = Date.now(); last = n; if (Date.now() - still > ms) return; } };
const trace = async (on) => { if (on) { RAW.list = []; RAW.on = true; await L.send("Tracing.start", { traceConfig: { includedCategories: ["devtools.timeline", "devtools.timeline.frame", "disabled-by-default-devtools.timeline.frame"] }, transferMode: "ReportEvents" }); await sleep(150); } else { await L.tracing(false); RAW.on = false; } };
const med = (a) => { const s = [...a].sort((x, y) => x - y); return s.length ? Math.round(s[s.length >> 1] * 10) / 10 : null; }, max = (a) => (a.length ? Math.round(Math.max(...a)) : null);
/** [keys]: моменты нажатий. Первый кадр после нажатия, разрывы между кадрами на следующие 200 мс (движение), кадры дольше 32 и 100 мс. */
const read = (keys, span) => { const pid = {}; for (const e of RAW.list) if (e.name === "UpdateLayerTree" || e.name === "FireAnimationFrame") pid[e.pid] = (pid[e.pid] || 0) + 1; const mine = +Object.entries(pid).sort((a, b) => b[1] - a[1])[0]?.[0];
  const d = RAW.list.filter((e) => e.name === "DrawFrame" && e.pid === mine).map((e) => e.ts / 1000).sort((a, b) => a - b), first = [], gaps = [], per = [], tail = [];
  keys.forEach((t) => { const mineD = d.filter((x) => x > t && x < t + span); if (!mineD.length) { first.push(span); return; } first.push(mineD[0] - t); const on = mineD.filter((x) => x < mineD[0] + 170); per.push(on.length); tail.push(mineD[mineD.length - 1] - t); on.slice(1).forEach((x, i) => gaps.push(x - on[i])); });
  return { "первый кадр": med(first), "первый худший": max(first), "последний кадр": med(tail), "кадров на шаг": med(per), "разрыв": med(gaps), "разрыв худший": max(gaps), ">32 %": gaps.length ? Math.round(gaps.filter((x) => x > 33.5).length / gaps.length * 100) : 0, ">100": gaps.filter((x) => x > 100).length }; };
const R = { tag, res: {} };
const start = async (n) => { await q(`(function(){var r=document.querySelectorAll(".kn-row")[${n}],p=document.querySelector(".kn-page");var w=__w.way;__w.way="";p.scrollTop=Math.max(0,r.offsetTop-p.offsetTop-12);var c=r.querySelector(".kn-card");if(c)c.focus();__w.zero();return !!c})()`); await sleep(700); };
const taps = async (k, c) => { const keys = []; for (let i = 0; i < c; i++) { keys.push(now()); void L.down(k); await sleep(50); void L.up(k); await sleep(400); } return keys; };
const hold = async (k, c) => { const keys = []; for (let i = 0; i < c; i++) { keys.push(now()); void L.down(k, i > 0); await sleep(100); } await L.up(k); return keys; };
const seg = async (way, name, row, f, span) => { await start(row); await start(row); await quiet(600, 8000); await q(`__w.zero();__w.set(${JSON.stringify(way.replace(/2$/, ""))});0`); await trace(true); const a = cpu(), keys = await f(); await sleep(400); const b = cpu(); await trace(false); const ran = await q("__w.ran");
  const r = { ...read(keys, span), "главный": Math.round((b.main - a.main) / keys.length), "весь": Math.round((b.all - a.all) / keys.length), "движений": ran, "где": (await L.focus()).slice(0, 34) }; (R.res[way] ??= {})[name] = r; console.log(`== ${tag} | ${way} | ${name} | ${JSON.stringify(r)}`); };
try {
  await until('[data-focus^="ch-"]'); await sleep(3000); await q(`document.querySelector('[data-focus="nav-kino"]').click();0`); await until(".kn-row .kn-card"); await quiet(1500, 60000);
  // Все ряды один раз пройдены без счёта: картинки уже есть.
  await q(`document.querySelector(".kn-row .kn-card").focus();0`); for (let i = 0; i < 9; i++) await L.key("ArrowDown", 900); await L.shot(`${tag}-ryady.jpg`);
  const s = await L.slow(RATE); console.log(`== ${tag} замедление ${RATE}: ${JSON.stringify(s)} UA ${await q("navigator.appVersion.slice(0,1)+(window.chrome?'':'')+!!Element.prototype.animate")}`);
  const order = WAYS.slice(TURN % WAYS.length).concat(WAYS.slice(0, TURN % WAYS.length));
  for (const w of order) { await seg(w, "шаг вниз", 0, () => taps("ArrowDown", 7), 420); await seg(w, "шаг вверх", 7, () => taps("ArrowUp", 7), 420); await seg(w, "зажата вниз", 0, () => hold("ArrowDown", 12), 400); }
  // Появления: те же действия с анимацией и без неё (data-motion).
  const come = async (name, open, shut, was) => { for (const m of (TURN % 4 ? ["on", "off"] : ["off", "on"])) { await quiet(600, 8000); await q(`document.documentElement.setAttribute("data-motion","${m}");0`); await trace(true); const keys = [], cost = []; for (let i = 0; i < 5; i++) { const a = cpu(); keys.push(now()); await open(); await sleep(1100); if (!(await was())) throw new Error("не открылось: " + name + " " + await L.focus()); cost.push(cpu().main - a.main); await shut(); await sleep(900); } await trace(false);
    const r = { ...read(keys, 1000), "главный": med(cost) }; (R.res[m === "on" ? "с анимацией" : "без анимации"] ??= {})[name] = r; console.log(`== ${tag} | ${m} | ${name} | ${JSON.stringify(r)}`); } };
  const has = (s) => q(`!!document.querySelector(${JSON.stringify(s)})`), press = (k) => L.key(k, 0);
  try {
    await q(`__w.set("");document.querySelector(".kn-page").scrollTop=0;document.querySelector(".kn-row .kn-card.kn-t,.kn-row .kn-card.kn-v").focus();0`); await sleep(800);
    await come("фильм", () => press("Enter"), () => press("Escape"), () => has(".film")); await L.shot(`${tag}-film.jpg`);
    await q(`document.querySelector('[data-focus="nav-live"]').click();0`); await sleep(5000); for (let i = 0; i < 5 && !(await has(".player.pv")); i++) await L.key("Enter", 3500);
    for (let i = 0; i < 4 && (await has(".tb-hud:not(.out)")); i++) await L.key("Escape", 1500); if (!(await has(".tp"))) await L.key("ArrowLeft", 3000); if (!(await has(".tp"))) await L.key("Enter", 3000); await L.shot(`${tag}-panel.jpg`);
    await come("категории плеера", () => press("ArrowLeft"), () => press("Escape"), () => has(".tp-cats"));
  } catch (e) { console.log(`== ${tag} ПОЯВЛЕНИЯ ${e.message}`); await L.shot(`${tag}-net.jpg`); }
  R.errors = L.errors.length; console.log(`== ${tag} ошибок ${L.errors.length} ${L.errors.slice(0, 2).join(" ~ ").slice(0, 300)}`);
} catch (e) { console.log(tag, "ERR", e.stack, L.errors.slice(0, 3)); await L.shot(`${tag}-err.jpg`).catch(() => 0); process.exitCode = 1; } finally { fs.writeFileSync(out, JSON.stringify(R)); await Promise.race([L.close(), sleep(5000)]); }
process.exit(process.exitCode ?? 0);
