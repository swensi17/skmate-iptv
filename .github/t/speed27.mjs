// node speed27.mjs <new dir> <base dir> <old|reg>: start, categories, held list and memory, both builds in turn on one machine
import { lab, sleep } from "./lab.mjs";
const [N, B, kind] = process.argv.slice(2), ua = kind === "old" ? "tizen24" : "tizen4";
const M = 6000, big = "#EXTM3U\n" + Array.from({ length: M }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 60}",Канал номер ${i} HD\nhttp://127.0.0.1:8791/live/${i}`).join("\n");
const wait = async (a, js, ms = 60000) => { for (let t = 0; t < ms; t += 50) { if (await a.ev(js)) return true; await sleep(50); } return false; };
const T = `window.__t={};const go=()=>{const e=document.querySelector(".lrow");if(e&&!__t.row)__t.row=Math.round(performance.now());if(!__t.row)requestAnimationFrame(go)};requestAnimationFrame(go);`;
const GAPS = (keys) => `(async()=>{let last=performance.now(),g=[],on=true;const f=(t)=>{g.push(performance.now()-last);last=performance.now();if(on)requestAnimationFrame(f)};requestAnimationFrame(f);window.__stop=()=>{on=false;g=g.slice(1).sort((a,b)=>a-b);return{n:g.length,p95:Math.round(g[Math.floor(g.length*.95)]),max:Math.round(g[g.length-1]),over50:g.filter(x=>x>50).length}};return 1})()`;
const all = { new: [], base: [] };
for (let i = 0; i < 5; i++) for (const v of i % 2 ? ["base", "new"] : ["new", "base"]) {
  const a = await lab({ dist: v === "new" ? N : B, ua, playlist: big, guide: false, cpu: 6, delay: 50, seed: T });
  try { await wait(a, `!!document.querySelector(".lrow")`); await sleep(9000); await a.reload(); await sleep(300); await wait(a, `window.__t&&!!__t.row`); const r = { row: await a.ev(`__t.row`) }; await sleep(8000);
    if (!(await a.ev(`!!document.activeElement.closest(".lrow,.vrow")`))) await a.ev(`document.querySelector('[data-focus^="ch-"]')?.focus()`);
    await a.ev(GAPS()); await a.key("ArrowDown", 3000); r.list = await a.ev(`__stop()`); await sleep(500);
    await a.ev(GAPS()); await a.press("ArrowLeft", 900); await a.key("ArrowDown", 2500); await sleep(800); await a.press("ArrowRight", 900); r.cats = await a.ev(`__stop()`);
    await a.send("HeapProfiler.collectGarbage"); await sleep(300); r.heap = Math.round((await a.send("Runtime.getHeapUsage")).usedSize / 1e4) / 100; r.nodes = await a.ev(`document.querySelectorAll("*").length`);
    all[v].push(r); console.log("CHECK", kind, v, i, JSON.stringify(r)); } catch (e) { console.log("CHECK", kind, v, i, "ERR", String(e).slice(0, 200)); } finally { await a.close(); } }
const med = (l, f) => l.map(f).sort((x, y) => x - y)[Math.floor(l.length / 2)];
for (const v of ["base", "new"]) console.log("CHECK", kind, "median", v, JSON.stringify({ row: med(all[v], (r) => r.row), list95: med(all[v], (r) => r.list.p95), listMax: med(all[v], (r) => r.list.max), cats95: med(all[v], (r) => r.cats.p95), catsMax: med(all[v], (r) => r.cats.max), heapMB: med(all[v], (r) => r.heap), nodes: med(all[v], (r) => r.nodes) }));
process.exit(0);
