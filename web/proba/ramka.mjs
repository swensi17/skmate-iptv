// Чем двигать ряд медиатеки: node dvizh.mjs <dist> <метка> <out.json>. Нажатия из node, кадры из трассы композитора (одни часы).
import fs from "node:fs"; import { lab, sleep, RAW } from "./lab.mjs";
const [dist, tag, out] = process.argv.slice(2), PORT = 8951, TURN = Number(process.env.TURN || 0), RATE = Number(process.env.RATE || 6);
const WAYS = (process.env.WAYS || "сразу,слой").split(",");
const early = `(function(){
${process.env.DPORT ? `var B="http://127.0.0.1:${PORT}",re=function(u){u=String(u&&u.url||u);if(/nutrokstore/.test(u))return B+"/nk/"+u.split("?")[0].split("/").pop();if(/tmdb.org.t.p|ytimg|googleusercontent/.test(u))return B+"/im"+u.replace(/^https?:..[^/]+/,"");return u};
if(window.fetch){var of=window.fetch;window.fetch=function(u,o){return of.call(window,re(u)===String(u&&u.url||u)?u:re(u),o)}}var op=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(a,u){arguments[1]=re(u);return op.apply(this,arguments)};
var d=Object.getOwnPropertyDescriptor(HTMLImageElement.prototype,"src");Object.defineProperty(HTMLImageElement.prototype,"src",{configurable:true,enumerable:true,get:d.get,set:function(u){d.set.call(this,re(u))}});var sa=Element.prototype.setAttribute;Element.prototype.setAttribute=function(k,v){return sa.call(this,k,this.tagName==="IMG"&&k==="src"?re(v):v)};` : ""}
var w=window.__w={way:"",held:false,ran:0,fr:null},box=null,sw=0,sh=0,E="cubic-bezier(.2,0,0,1)";
document.addEventListener("keydown",function(e){w.held=!!e.repeat},true);
w.put=function(card){var p=card&&card.querySelector(".kn-pic");if(!p){if(box)box.style.visibility="hidden";return}var r=p.getBoundingClientRect();
 if(!box){box=document.createElement("div");box.id="w-box";box.style.cssText="position:fixed;left:0;top:0;box-sizing:border-box;border:4px solid #e2e3e5;border-radius:8px;will-change:transform;pointer-events:none;z-index:9";document.body.appendChild(box)}
 if(sw!==r.width||sh!==r.height){sw=r.width;sh=r.height;box.style.width=(sw+14)+"px";box.style.height=(sh+14)+"px"}
 var tr=w.held?"none":"transform 120ms "+E;if(w.tr!==tr)box.style.transition=w.tr=tr;box.style.visibility="visible";box.style.transform="translate("+(r.left-7)+"px,"+(r.top-7)+"px)";w.ran++};
document.addEventListener("focusin",function(e){if(w.way==="слой")w.put(e.target.closest(".kn-card"))});
document.addEventListener("DOMContentLoaded",function(){var s=document.createElement("style");s.textContent="html[data-w='слой'] .kn-card:focus .kn-pic{box-shadow:none!important}";document.head.appendChild(s)});
w.set=function(x){w.way=x;w.ran=0;document.documentElement.setAttribute("data-w",x);if(box&&x!=="слой")box.style.visibility="hidden"};
w.go=function(){w.fr=[];var f=function(t){if(!w.fr)return;w.fr.push(t);requestAnimationFrame(f)};requestAnimationFrame(f)};w.stop=function(){var a=w.fr;w.fr=null;return a};
})();`;
fs.copyFileSync(new URL("./v1.json", import.meta.url), "v1.json"); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
const stat = (f) => { const t = fs.readFileSync(f, "utf8"), a = t.slice(t.lastIndexOf(")") + 2).split(" "); return (+a[11] + +a[12]) * 10; };
const cpu = () => { let main = 0, all = 0; for (const p of fs.readdirSync("/proc")) if (/^\d+$/.test(p)) try { const c = fs.readFileSync(`/proc/${p}/cmdline`, "utf8"); if (!/chrome/.test(c) || !/^(\S*\/)?chrome\0|chrome-linux\/chrome|opt\/google/.test(c)) continue; all += stat(`/proc/${p}/stat`); if (/--type=renderer/.test(c)) main = Math.max(main, stat(`/proc/${p}/task/${p}/stat`)); } catch {} return { main, all }; };
const L = await lab({ dist, N: 300, G: 300, port: PORT, boot: 0, first: 1, early, set: { preview: false, motion: "on" } }), q = L.ev, now = () => Number(process.hrtime.bigint() / 1000n) / 1000;
const until = async (s, ms = 120000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await q(`!!document.querySelector(${JSON.stringify(s)})`)) return; } catch {} await sleep(100); } throw new Error("нет " + s); };
const quiet = async (ms, most) => { const t = Date.now(); let last = cpu().main, still = Date.now(); while (Date.now() - t < most) { await sleep(200); const n = cpu().main; if (n - last > 30) still = Date.now(); last = n; if (Date.now() - still > ms) return; } };
const med = (a) => { const s = [...a].sort((x, y) => x - y); return s.length ? Math.round(s[s.length >> 1] * 10) / 10 : null; }, max = (a) => (a.length ? Math.round(Math.max(...a)) : null);
const R = { tag, res: {} };
const start = async (n) => { await q(`(function(){var r=document.querySelectorAll(".kn-row")[${n}],p=document.querySelector(".kn-page");p.scrollTop=Math.max(0,r.offsetTop-p.offsetTop-12);var c=r.querySelector(".kn-card");if(c)c.focus();return !!c})()`); await sleep(700); };
const taps = async (k, c) => { const keys = []; for (let i = 0; i < c; i++) { keys.push(now()); void L.down(k); await sleep(50); void L.up(k); await sleep(400); } return keys; };
const hold = async (k, c) => { const keys = []; for (let i = 0; i < c; i++) { keys.push(now()); void L.down(k, i > 0); await sleep(100); } await L.up(k); return keys; };
const lost = (a) => { let n = 0, g = 0; for (let i = 1; i < a.length; i++) { const d = a[i] - a[i - 1]; n += Math.max(0, Math.round(d / 16.67) - 1); g = Math.max(g, d); } return [n, Math.round(g)]; };
const seg = async (way, name, row, f) => {
  await q(`__w.set(${JSON.stringify(way)});0`); await start(row); await start(row); await quiet(600, 8000); await q("__w.ran=0;0"); const a = cpu(), keys = await f(); await sleep(400); const b = cpu(), ran = await q("__w.ran"), where = (await L.focus()).slice(0, 30);
  await start(row); await quiet(600, 8000); await L.slow(RATE); await sleep(300); await q("__w.go();0"); await f(); await sleep(200); const [n, g] = lost(await q("__w.stop()")); await L.slow(1);
  const r = { "главный": Math.round((b.main - a.main) / keys.length * 10) / 10, "весь": Math.round((b.all - a.all) / keys.length * 10) / 10, "потеряно": n, "пауза": g, "рамка": ran, "где": where }; (R.res[way] ??= {})[name] = r; console.log(`== ${tag} | ${way} | ${name} | ${JSON.stringify(r)}`); };
try {
  await until('[data-focus^="ch-"]'); await sleep(3000); await q(`document.querySelector('[data-focus="nav-kino"]').click();0`); await until(".kn-row .kn-card"); await quiet(1500, 60000);
  // Все ряды один раз пройдены без счёта: картинки уже есть.
  await q(`document.querySelector(".kn-row .kn-card").focus();0`); for (let i = 0; i < 9; i++) await L.key("ArrowDown", 900); await L.shot(`${tag}-ryady.jpg`);
  const s = await L.slow(RATE); await L.slow(1); console.log(`== ${tag} замедление ${JSON.stringify(s)} ${await q("navigator.userAgent.slice(-30)")}`);
  for (const w of TURN % 2 ? WAYS.slice().reverse() : WAYS) { await seg(w, "шаги вниз", 0, () => taps("ArrowDown", 7)); await seg(w, "шаги вверх", 7, () => taps("ArrowUp", 7)); await seg(w, "шаги вправо", 3, () => taps("ArrowRight", 7)); await seg(w, "зажата вниз", 0, () => hold("ArrowDown", 12)); await seg(w, "зажата вправо", 3, () => hold("ArrowRight", 8)); }
  if (process.env.PAINT) for (const w of WAYS) for (const [k, row] of [["ArrowRight", 3], ["ArrowDown", 2]]) { await q(`__w.set("${w}");0`); await start(row); await start(row); await L.key(k, 900); await quiet(600, 6000); RAW.list = []; RAW.on = true; await L.send("Tracing.start", { traceConfig: { includedCategories: ["devtools.timeline", "disabled-by-default-devtools.timeline", "devtools.timeline.frame", "blink.user_timing"] }, transferMode: "ReportEvents" }); await sleep(300);
    await q(`performance.mark("nazh");0`); await L.key(k, 600); await Promise.race([L.tracing(false), sleep(8000)]); RAW.on = false; const at = RAW.list.find((e) => e.name === "nazh")?.ts ?? 0, o = {}; for (const e of RAW.list) if (e.ts > at && /^(Paint|RasterTask|Layout|UpdateLayoutTree|DrawFrame|Layerize|PrePaint)$/.test(e.name)) (o[e.name] ??= []).push(Math.round((e.ts - at) / 1000) + (e.name === "Paint" ? ":" + (e.args?.data?.nodeName ?? "") + " " + (e.args?.data?.clip ?? []).filter((_, i) => i % 3 === 2 || i === 5 || i === 0).join("x") : "")); console.log(`== ${tag} ПЕРЕРИСОВКА ${w} ${k}: ${JSON.stringify(o)}`); await L.shot(`${tag}-${w === "слой" ? "sloy" : "srazu"}-${k}.jpg`); }
  R.errors = L.errors.length; console.log(`== ${tag} ошибок ${L.errors.length} ${L.errors.slice(0, 2).join(" ~ ").slice(0, 300)}`);
} catch (e) { console.log(tag, "ERR", e.stack, L.errors.slice(0, 3)); await L.shot(`${tag}-err.jpg`).catch(() => 0); process.exitCode = 1; } finally { fs.writeFileSync(out, JSON.stringify(R)); await Promise.race([L.close(), sleep(5000)]); }
process.exit(process.exitCode ?? 0);
