// node start27.mjs <new dir> <base dir> <old|reg>: first row and opening the settings, 20 pairs in turn on one machine
import { lab, sleep } from "./lab.mjs";
const [N, B, kind] = process.argv.slice(2), ua = kind === "old" ? "tizen24" : "tizen4";
const big = "#EXTM3U\n" + Array.from({ length: 6000 }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 60}",Канал номер ${i} HD\nhttp://127.0.0.1:8791/live/${i}`).join("\n");
const wait = async (a, js, ms = 60000) => { for (let t = 0; t < ms; t += 50) { if (await a.ev(js)) return true; await sleep(50); } return false; };
const T = `window.__t={};const go=()=>{const e=document.querySelector(".lrow");if(e&&!__t.row)__t.row=performance.now();if(!__t.row)requestAnimationFrame(go)};requestAnimationFrame(go);`;
const OPEN = `new Promise(r=>{const t=performance.now();document.querySelector('.tb-rail [data-focus="nav-settings"]').click();const f=()=>{if(document.querySelector('[data-focus="sheet-app"]'))requestAnimationFrame(()=>r(performance.now()-t));else requestAnimationFrame(f)};f()})`;
const all = { new: { row: [], open: [], page: [] }, base: { row: [], open: [], page: [] } };
const PAGE = `new Promise(r=>{const t=performance.now(),e=document.querySelector('[data-focus="sheet-app"]');e.focus();e.click();const f=()=>{if(document.querySelector('[data-focus^="row-"]'))requestAnimationFrame(()=>r(performance.now()-t));else if(performance.now()-t>3000)r(-1);else requestAnimationFrame(f)};f()})`;
for (let i = 0; i < 6; i++) for (const v of i % 2 ? ["base", "new"] : ["new", "base"]) {
  const a = await lab({ dist: v === "new" ? N : B, ua, playlist: big, guide: false, cpu: 6, delay: 50, seed: T });
  try { await wait(a, `!!document.querySelector(".lrow")`); await sleep(9000);
    for (let k = 0; k < 5; k++) { await a.reload(); await sleep(300); await wait(a, `window.__t&&!!__t.row`); all[v].row.push(await a.ev(`__t.row`)); await sleep(3000);
      all[v].open.push(await a.ev(OPEN)); await sleep(700); all[v].page.push(await a.ev(PAGE)); } } catch (e) { console.log("CHECK", kind, v, i, "ERR", String(e).slice(0, 200)); } finally { await a.close(); } }
for (const v of ["base", "new"]) for (const m of ["row", "open", "page"]) { const l = all[v][m].map(Math.round).sort((x, y) => x - y); console.log("CHECK", kind, m, v, "median", l[l.length >> 1], "mean", Math.round(l.reduce((s, x) => s + x, 0) / l.length), l.join(" ")); }
process.exit(0);
