// Одно и то же обоим дизайнам: 10 000 каналов, процессор в 6 раз медленнее, один повтор обоих дизайнов на одной машине; повторы идут отдельными заданиями, сводит sum.mjs.
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs";
const N = 10000, SLOW = 6; const TV = await provider(N); const dead = ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"];
const PROBE = `window.__k=[];window.__f=[];window.addEventListener("keydown",function(e){var t=performance.now();if(window.__onkey)window.__onkey(t);requestAnimationFrame(function(){setTimeout(function(){__k.push(performance.now()-t)},0)})},true);`;
const med = (l) => { const s = [...l].sort((a, b) => a - b); return s.length ? s[s.length >> 1] : NaN; }; const p95 = (l) => { const s = [...l].sort((a, b) => a - b); return s.length ? s[Math.min(s.length - 1, Math.floor(s.length * .95))] : NaN; };
const out = {};
async function one(label, dist, design, extra = "") {
  const drm = design === "drm";
  const a = await open({ dist, seed: PROBE + `window.__t0=performance.now();(function w(){var e=document.querySelector(${JSON.stringify(drm ? ".drm .d-row.pick .d-name" : ".lrow")});if(e&&e.textContent)window.__first=performance.now();else setTimeout(w,20)})();` + seed(TV.url, { design }, extra), args: dead });
  try {
    await sleep(9000); // первый раз список скачан и сохранён
    await a.send("Emulation.setCPUThrottlingRate", { rate: SLOW }); await a.ev("window.__first=0"); await a.reload(); for (let i = 0; i < 200 && !(await a.ev("window.__first||0")); i++) await sleep(200);
    const first = await a.ev("window.__first"); await sleep(12000);
    const cursor = () => a.ev(drm ? `Number((document.querySelector(".pick .d-num")||{}).textContent||0)` : `(function(){var s=((document.activeElement.textContent||"").match(/Канал (\\d+)/)||[])[1]||"0",h=s.slice(0,s.length/2);return Number(s.length%2===0&&s===h+h?h:s)})()`);
    if (!drm) for (let i = 0; i < 4 && !(await cursor()); i++) { await a.key("ArrowRight"); await sleep(600); }
    const c0 = await cursor();
    await a.ev("__k.length=0"); for (let i = 0; i < 12; i++) { await a.key("ArrowDown"); await sleep(250); } const key = JSON.parse(await a.ev("JSON.stringify(__k)")); const c1 = await cursor();
    // удержание: кадры и как далеко ушёл курсор
    await a.ev(`__f.length=0;window.__run=true;(function f(l){requestAnimationFrame(function(n){if(l)__f.push(n-l);if(__run)f(n)})})(0)`); await a.key("ArrowDown", 4000); await a.ev("__run=false"); const fr = JSON.parse(await a.ev("JSON.stringify(__f)")); await sleep(800); const c2 = await cursor();
    // открыть список поверх играющего канала
    await a.key("Enter"); await sleep(6000); const L = drm ? ".drm .d-row.pick" : ".tp"; let opens = [];
    const seen = `(function(){var e=document.querySelector(${JSON.stringify(L)});return !!e&&e.offsetHeight>0})()`;
    for (let i = 0; i < 4; i++) {
      if (await a.ev(seen)) { await a.key("Escape"); await sleep(1500); }
      await a.ev(`window.__o=0;window.__onkey=function(t){window.__onkey=null;(function w(){requestAnimationFrame(function(){setTimeout(function(){if(${seen})__o=performance.now()-t;else if(performance.now()-t<5000)w()},0)})})()};0`);
      await a.key(drm ? "Enter" : "ArrowRight"); await sleep(2000); const o = await a.ev("__o"); if (o) opens.push(o);
    }
    const nodes = await a.ev("document.getElementsByTagName('*').length");
    (out[label] = out[label] || []).push({ first, key: med(key), key95: p95(key), worst: Math.max(...fr), late: fr.filter((x) => x > 25).length, fps: fr.length / (fr.reduce((x, y) => x + y, 0) / 1000), steps: c2 - c1, open: med(opens), nodes, c: [c0, c1, c2], opens: opens.length });
  } catch (e) { console.log(label, "FAIL", e.message); } finally { await a.close(); }
}
// node speed.mjs <сборка> <повтор>: порядок дизайнов меняется от повтора к повтору
const [which, turn] = [process.argv[2], Number(process.argv[3])]; fs.mkdirSync("out", { recursive: true });
const [b, dist, extra] = which === "old" ? ["old", "pk/wgt", `S("skmate.shell.old","1");`] : ["обычная сборка", "web/apps/tv/dist", ""];
const was = which === "old" ? "base/old" : "base/dist", RUNS = [["drm", dist, "drm"], ["drm 2.9.20", was, "drm"], ["skmate", dist, "skmate"]];
for (let i = 0; i < 3; i++) { const [n, d, k] = RUNS[(i + turn) % 3]; await one(`${b}, ${n}`, d, k, extra); }
console.log(JSON.stringify(out)); fs.writeFileSync(`out/speed-${which}-${turn}.json`, JSON.stringify(out)); TV.close(); process.exit(Object.keys(out).length === 3 ? 0 : 1);
