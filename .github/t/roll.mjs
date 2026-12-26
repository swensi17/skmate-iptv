// Шаг по списку при длинных описаниях: пока текст ждёт паузы (1,2 с) и пока он едет (7 с). Сборка для Tizen 2.4, процессор в 6 раз медленнее.
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs";
const TV = await provider(10000), turn = Number(process.argv[2]), out = {};
const PROBE = `window.__k=[];window.addEventListener("keydown",function(){var t=performance.now();requestAnimationFrame(function(){setTimeout(function(){__k.push(performance.now()-t)},0)})},true);`;
const q = (l, p) => { const s = [...l].sort((a, b) => a - b); return Math.round(s[Math.min(s.length - 1, Math.floor(s.length * p))] * 10) / 10; };
async function one(label, dist) {
  const a = await open({ dist, seed: PROBE + seed(TV.url, { design: "drm" }, `S("skmate.shell.old","1");`), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] });
  try {
    await sleep(9000); await a.send("Emulation.setCPUThrottlingRate", { rate: 6 }); await a.reload(); await sleep(14000);
    const moving = () => a.ev(`(function(){var n=0,e=document.querySelectorAll(".drm .d-read-in,.drm .roll .d-tick");for(var i=0;i<e.length;i++){var t=getComputedStyle(e[i]).transform;if(e[i].offsetHeight&&(t&&t!=="none"||parseFloat(e[i].style.top)<0))n++}return n})()`);
    const r = {};
    for (const [name, wait, n] of [["ждёт", 1200, 12], ["едет", 7000, 10]]) {
      let moved = 0; await a.key("ArrowDown"); await sleep(wait); await a.ev("__k.length=0");
      for (let i = 0; i < n; i++) { if (await moving()) moved++; await a.key("ArrowDown"); await sleep(wait); }
      const k = JSON.parse(await a.ev("JSON.stringify(__k)")); r[name] = { key: q(k, .5), key95: q(k, .95), moved: `${moved}/${n}`, all: k.map(Math.round) };
    }
    // кадры, пока текст едет, и удержание, начатое посреди движения
    const frames = async (run) => { await a.ev(`window.__f=[];window.__run=true;(function f(l){requestAnimationFrame(function(n){if(l)__f.push(n-l);if(__run)f(n)})})(0)`); await run(); await a.ev("__run=false"); const f = JSON.parse(await a.ev("JSON.stringify(__f)")); return { fps: Math.round(f.length / (f.reduce((x, y) => x + y, 0) / 1000)), worst: Math.round(Math.max(...f)), late: f.filter((x) => x > 25).length }; };
    r.moving = await moving(); r.frames = await frames(() => sleep(4000)); r.hold = await frames(() => a.key("ArrowDown", 4000));
    out[label] = r; console.log(label, JSON.stringify(r));
  } catch (e) { console.log(label, "FAIL", e.message); } finally { await a.close(); }
}
const R = [["новая", "pk/wgt"], ["2.9.20", "base/old"]]; if (turn % 2) R.reverse();
for (const [l, d] of R) await one(l, d);
TV.close(); const n = out["новая"], was = out["2.9.20"];
if (!n || !was) process.exit(1);
if (Number(n["едет"].moved.split("/")[0]) < 7) { console.log("текст не ехал, замер ничего не говорит"); process.exit(1); }
process.exit(0);
