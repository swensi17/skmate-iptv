// node scroll27.mjs <builds dir> <tag>: settings under a held arrow, quick presses and a wheel; categories of five playlists
import fs from "node:fs"; import http from "node:http"; import { lab, sleep } from "./lab.mjs";
const [root, tag] = process.argv.slice(2); fs.mkdirSync("out", { recursive: true }); const old = /old/.test(root);
const say = (n, v) => console.log("CHECK", tag, n, JSON.stringify(v));
const wait = async (a, js, ms = 20000) => { for (let t = 0; t < ms; t += 100) { if (await a.ev(js)) return true; await sleep(100); } return false; };
const SAMPLER = `window.__s={n:0,holes:0,focusHidden:0,half:0,worst:[],gaps:[],last:0};window.__on=true;(function f(t){const S=window.__s;if(S.last)S.gaps.push(Math.round(t-S.last));S.last=t;const b=document.querySelector(".st-sheet-body");if(b){const R=b.getBoundingClientRect();let hole=[],half=0;for(const e of b.querySelectorAll("[data-focus]")){const r=e.getBoundingClientRect();if(r.bottom<R.top+3||r.top>R.bottom-3)continue;const hid=getComputedStyle(e).opacity==="0";const whole=r.top>=R.top-2&&r.bottom<=R.bottom+2;if(whole&&hid){hole.push(e.dataset.focus);if(e===document.activeElement)S.focusHidden++}if(!whole&&!hid)half++}S.n++;if(hole.length){S.holes++;if(S.worst.length<4)S.worst.push(hole.join())}if(half)S.half++}if(window.__on)requestAnimationFrame(f)})(performance.now())`;
const STOP = `(()=>{window.__on=false;const s=window.__s,g=s.gaps.sort((a,b)=>a-b);return JSON.stringify({frames:s.n,holes:s.holes,focusHidden:s.focusHidden,half:s.half,worst:s.worst,gapMed:g[g.length>>1],gap95:g[Math.floor(g.length*.95)],gapMax:g[g.length-1]})})()`;
const REST = `(()=>{const b=document.querySelector(".st-sheet-body"),R=b.getBoundingClientRect(),v=[...b.querySelectorAll("[data-focus],.st-section")].map(e=>({r:e.getBoundingClientRect(),h:getComputedStyle(e).opacity==="0"})).filter(x=>!x.h&&x.r.top>=R.top-2&&x.r.bottom<=R.bottom+2);return JSON.stringify({topGap:v.length?Math.round(v[0].r.top-R.top):-1,bottomGap:v.length?Math.round(R.bottom-v[v.length-1].r.bottom):-1,scroll:Math.round(b.scrollTop),focus:document.activeElement.dataset.focus})})()`;
const openPage = async (a, id) => { await wait(a, `!!document.querySelector(".lrow")`, 30000); await sleep(1500); for (let i = 0; i < 8 && !(await a.ev(`!!document.querySelector('[data-focus="sheet-app"]')`)); i++) { await a.ev(`document.querySelector('.tb-rail [data-focus="nav-settings"]')?.click()`); await sleep(1500); } await a.ev(`document.querySelector('[data-focus="${id}"]')?.click()`); await sleep(1500); };
for (const [name, set] of [["font100", {}], ["font140", { fontSize: 140 }]]) for (const pg of ["sheet-player", "sheet-app"]) {
  const a = await lab({ dist: root, ua: old ? "tizen24" : "webos25", channels: 30, guide: false, cpu: 6, set });
  try { await openPage(a, pg); const pageOk = await a.ev(`document.querySelectorAll('.st-sheet-body [data-focus]').length`);
    for (let k = 0; k < 3; k++) {
      await a.ev(SAMPLER); if (!k) { const h = a.key("ArrowDown", 1400); await sleep(900); await a.shot(`out/${tag}-${name}-${pg}-held.jpg`); await h; } else await a.key("ArrowDown", 1400); await a.ev(`new Promise(r=>setTimeout(r,60))`); const s = JSON.parse(await a.ev(STOP)); await sleep(500); say(`held-down ${name} ${pg} ${k}`, { rows: pageOk, ...s, rest: JSON.parse(await a.ev(REST)) });
      await a.ev(SAMPLER); await a.key("ArrowUp", 1400); await sleep(60); const u = JSON.parse(await a.ev(STOP)); await sleep(500); say(`held-up ${name} ${pg} ${k}`, u);
    }
    await a.ev(SAMPLER); for (let i = 0; i < 12; i++) { await a.key("ArrowDown"); await sleep(70); } const q = JSON.parse(await a.ev(STOP)); await sleep(500); say(`quick ${name} ${pg}`, { ...q, rest: JSON.parse(await a.ev(REST)) });
    if (!old && pg === "sheet-player") { await a.ev(`document.querySelector(".st-sheet-body").scrollTop=0`); await sleep(400); await a.ev(SAMPLER); const w = await a.ev(`(()=>{const r=document.querySelector(".st-sheet-body").getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()`); await a.send("Input.dispatchMouseEvent", { type: "mouseMoved", x: w[0], y: w[1] }); for (let i = 0; i < 6; i++) { await a.send("Input.dispatchMouseEvent", { type: "mouseWheel", x: w[0], y: w[1], deltaX: 0, deltaY: 70 }); await sleep(90); } const s = JSON.parse(await a.ev(STOP)); await sleep(1200); say(`wheel ${name}`, { ...s, rest: JSON.parse(await a.ev(REST)) }); await a.shot(`out/${tag}-${name}-wheel.jpg`); }
    if (a.errors.length) say("errors", a.errors.slice(0, 2));
  } catch (e) { say(`ERR ${name} ${pg}`, String(e).slice(0, 300)); } finally { await a.close(); }
}
// five playlists with the same groups; "slow" answers after 6 s
const G = { 1: ["Новости", "Кино", "Спорт"], 2: ["Спорт", "Новости", "Детские", "Музыка", "Кино"], 3: ["Иваново", "Россия", "Новости", "Познавательные", "Развлекательные"], 4: ["Кино", "Музыка"], 5: ["Познавательные", "Кино", "Новости", "Спорт"] };
const srv = http.createServer((q, s) => { const n = q.url[1]; const body = "#EXTM3U\n" + (G[n] ?? []).flatMap((g) => Array.from({ length: 5 }, (_, i) => `#EXTINF:-1 group-title="${g}",P${n} ${g} ${i}\nhttp://127.0.0.1:8792/live/${n}/${g}/${i}`)).join("\n"); setTimeout(() => { s.writeHead(200, { "Access-Control-Allow-Origin": "*" }); s.end(body); }, n === "4" ? 6000 : 150); }).listen(8792, "127.0.0.1");
const five = `if(!sessionStorage.f){sessionStorage.f=1;localStorage.setItem("skmate.playlists.v1",JSON.stringify({list:[1,2,3,4,5].map(i=>({id:String(i),name:"PL"+i,url:"http://127.0.0.1:8792/"+i+".m3u"})),activeId:"1"}))}`;
const PANEL = `JSON.stringify([...document.querySelectorAll(".home-cats-list > *")].map(e=>e.dataset.focus||(e.className.includes("head")?"HEAD":e.className)))`;
const NAMES = `JSON.stringify([...new Set([...document.querySelectorAll(".home-rows .lrow")].map(e=>(/P(\\d) /.exec(e.innerText)||[])[1]))])`;
{ const a = await lab({ dist: root, ua: old ? "tizen24" : "tizen4", seed: five, guide: false }); let bad = 0, foreign = 0, turns = 0; const ex = [];
  try { await wait(a, `!!document.querySelector(".lrow")`, 30000); await sleep(1500); await a.press("ArrowLeft", 700);
    let seed = 7; const r = (n) => { seed = (seed * 1103515245 + 12345) & 0x7fffffff; return (seed >> 8) % n; };
    for (let t = 0; t < 60; t++) { const to = t < 5 ? [3, 4, 2, 5, 3][t] : 1 + r(5); await a.ev(`document.querySelector('[data-focus="pl:${to}"]')?.click()`);
      for (const ms of [250, to === 4 && t < 5 ? 7000 : 500]) { await sleep(ms); turns++; const p = JSON.parse(await a.ev(PANEL)), heads = p.filter((x) => x.startsWith("pl:")); const at = await a.ev(`JSON.parse(localStorage.getItem("skmate.playlists.v1")).activeId`);
        // the lines of the playlists: "all", 1..5; everything else must stand right after the open one's line
        const first = p.findIndex((x) => x.startsWith("g:")), last = p.map((x) => x.startsWith("g:") || x === "HEAD").lastIndexOf(true); const inside = first >= 0 ? p.slice(first, last + 1).filter((x) => x.startsWith("pl:")) : []; const head = first > 0 ? p[first - 1] : null;
        const wrong = inside.length > 0 || heads.length !== 6 || (first >= 0 && head !== `pl:${at}`); if (wrong) { bad++; if (ex.length < 3) ex.push(p.join(" ")); if (bad === 1) await a.shot(`out/${tag}-panel-bad.jpg`); }
        const on = JSON.parse(await a.ev(NAMES)).filter(Boolean); if (on.some((x) => x !== at)) { foreign++; if (ex.length < 6) ex.push(`open ${at}, on screen ${on.join()}`); } } }
    say("playlists", { turns, groupsMixed: bad, foreignChannels: foreign, ex, errors: a.errors.slice(0, 2) }); await a.shot(`out/${tag}-panel.jpg`);
    // the player: CH+ from a channel of playlist 3 never leaves it
  } catch (e) { say("ERR playlists", String(e).slice(0, 300)); } finally { await a.close(); } }
srv.close(); process.exit(0);
