// Одно и то же обоим дизайнам: 10 000 каналов, процессор в 6 раз медленнее, по 5 повторов вперемежку.
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs";
const N = 10000, SLOW = 6, REPEATS = 5; const TV = await provider(N); const dead = ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"];
const PROBE = `window.__k=[];window.__f=[];window.addEventListener("keydown",function(e){var t=performance.now();requestAnimationFrame(function(){setTimeout(function(){__k.push(performance.now()-t)},0)})},true);`;
const med = (l) => { const s = [...l].sort((a, b) => a - b); return s.length ? s[s.length >> 1] : NaN; }; const p95 = (l) => { const s = [...l].sort((a, b) => a - b); return s.length ? s[Math.min(s.length - 1, Math.floor(s.length * .95))] : NaN; };
const out = {};
async function one(label, dist, design, extra = "") {
  const drm = design === "drm";
  const a = await open({ dist, seed: PROBE + `window.__t0=performance.now();(function w(){var e=document.querySelector(${JSON.stringify(drm ? ".drm .d-row.pick .d-name" : ".lrow")});if(e&&e.textContent)window.__first=performance.now();else setTimeout(w,20)})();` + seed(TV.url, { design }, extra), args: dead });
  try {
    await sleep(9000); // первый раз список скачан и сохранён
    await a.send("Emulation.setCPUThrottlingRate", { rate: SLOW }); await a.reload(); for (let i = 0; i < 200 && !(await a.ev("window.__first||0")); i++) await sleep(200);
    const first = await a.ev("window.__first"); await sleep(12000);
    const cursor = () => a.ev(drm ? `Number((document.querySelector(".pick .d-num")||{}).textContent||0)` : `Number(((document.activeElement.textContent||"").match(/Канал (\\d+)/)||[])[1]||0)`);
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
      await a.ev(`window.__o=0;window.addEventListener("keydown",function(){var t=performance.now();(function w(){requestAnimationFrame(function(){setTimeout(function(){if(${seen})__o=performance.now()-t;else if(performance.now()-t<5000)w()},0)})})()},{capture:true,once:true});0`);
      await a.key("Enter"); await sleep(2500); const o = await a.ev("__o"); if (o) opens.push(o);
      if (!drm && !o) { await a.key("Enter"); await sleep(1500); }
    }
    const nodes = await a.ev("document.getElementsByTagName('*').length");
    (out[label] = out[label] || []).push({ first, key: med(key), key95: p95(key), worst: Math.max(...fr), fps: fr.length / (fr.reduce((x, y) => x + y, 0) / 1000), steps: c2 - c1, open: med(opens), nodes, c: [c0, c1, c2], opens: opens.length });
  } catch (e) { console.log(label, "FAIL", e.message); } finally { await a.close(); }
}
for (let r = 0; r < REPEATS; r++) for (const [b, dist, extra] of [["обычная сборка", "web/apps/tv/dist", ""], ["old", "pk/wgt", `S("skmate.shell.old","1");`]]) for (const d of ["skmate", "drm"]) await one(`${b}, ${d}`, dist, d, extra);
let md = `| | запуск до списка, мс | кнопка, мс | кнопка p95 | удержание: худший кадр | кадров/с | строк за 4 с | открыть список | узлов |\n|---|---|---|---|---|---|---|---|---|\n`;
for (const [k, l] of Object.entries(out)) { const m = (f) => Math.round(med(l.map((x) => x[f]))); md += `| ${k} (${l.length}) | ${m("first")} | ${m("key")} | ${m("key95")} | ${m("worst")} | ${m("fps")} | ${m("steps")} | ${m("open")} | ${m("nodes")} |\n`; }
console.log(md); console.log(JSON.stringify(out)); fs.writeFileSync("out/speed.md", md); fs.writeFileSync("out/speed.json", JSON.stringify(out, null, 1)); TV.close(); process.exit(0);
