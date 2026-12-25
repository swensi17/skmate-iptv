import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
fs.mkdirSync("out", { recursive: true });
const V = ["v18", "v19", "new"], med = (a) => { const b = [...a].sort((x, y) => x - y); return b.length ? Math.round(b[b.length >> 1]) : null; };
const metrics = async (a) => Object.fromEntries((await a.send("Performance.getMetrics")).metrics.map((m) => [m.name, m.value]));
const PICK = ["ScriptDuration", "RecalcStyleDuration", "LayoutDuration", "TaskDuration"];
const wait = async (a, js, ms = 15000) => { for (let t = 0; t < ms; t += 100) { if (await a.ev(js)) return true; await sleep(100); } return false; };
const PLAYER = `!!document.querySelector(".player")`;
async function toPlayer(a) { await wait(a, `!!document.querySelector('[data-focus^="ch-"],.st-row')`, 30000); await sleep(4000); for (let i = 0; i < 4; i++) await a.press("ArrowDown", 300); await sleep(1500);
  for (let i = 0; i < 4 && !(await a.ev(PLAYER)); i++) await a.press("Enter", 2500); const ok = await a.ev(PLAYER); await sleep(6000); return ok; }
const res = {};
async function panel(v, dist, tag, cpu) {
  const a = await lab({ dist, ua: "tizen4", cpu, channels: 3000 });
  try {
    await a.send("Performance.enable"); const loop = `(()=>{const t=performance.now();let x=0;for(let i=0;i<3e7;i++)x+=i%7;return Math.round(performance.now()-t)})()`; const l0 = await a.ev(loop); await a.send("Emulation.setCPUThrottlingRate", { rate: 1 }); const l1 = await a.ev(loop); await a.send("Emulation.setCPUThrottlingRate", { rate: cpu }); if (!Object.keys(res).length) console.log("PANEL throttle", l0, "vs", l1); const ok = await toPlayer(a); if (cpu > 1) await a.send("Emulation.setCPUThrottlingRate", { rate: cpu }); if (!ok) console.log("no player", v, await a.focus());
    await a.ev(`window.__p=null;addEventListener("keydown",(e)=>{const t0=e.timeStamp;const f=()=>{document.querySelector(".tp .tp-row")?requestAnimationFrame(()=>setTimeout(()=>{window.__p=performance.now()-t0},0)):performance.now()-t0<8000&&requestAnimationFrame(f)};if(window.__arm){window.__arm=0;requestAnimationFrame(f)}},true)`);
    for (let i = 0; i < 6; i++) {
      await wait(a, `!document.querySelector(".tp")`, 5000); await sleep(1200); await a.ev(`window.__p=null;window.__arm=1`); const m0 = await metrics(a); await a.key("ArrowLeft"); await wait(a, `window.__p!==null`, 9000); await sleep(1500); const m1 = await metrics(a); const ms = await a.ev("window.__p");
      const s0 = await metrics(a); for (let k = 0; k < 4; k++) await a.press("ArrowDown", 700); const s1 = await metrics(a);
      const r = (res[`${tag} ${v}`] ??= { open: [], first: [], step: [], ...Object.fromEntries(PICK.map((k) => [k, []])) });
      (i ? r.open : r.first).push(ms ?? NaN); if (i) { for (const k of PICK) r[k].push((m1[k] - m0[k]) * 1000); r.step.push(((s1.TaskDuration - s0.TaskDuration) * 1000) / 4); }
      if (i === 5) await a.shot(`out/panel-${tag}-${v}.jpg`); await a.key("Escape"); await sleep(900);
    }
    if (a.errors.length) console.log("errors", v, a.errors.slice(0, 2));
  } finally { await a.close(); }
}
// D. What the app itself adds before the first frame (Tizen 2.4, the light build): OK or a zap to the request for the stream.
for (const rate of [6, 20]) for (const v of ["v18", "v19", "new"]) { const a = await lab({ dist: `../${v}/dist-old`, ua: "tizen24", cpu: 6, delay: 0 }); try { await wait(a, `!!document.querySelector(".st-row")`, 30000); await sleep(6000); await a.send("Emulation.setCPUThrottlingRate", { rate });
  await a.ev(`window.__s=[];for(const n of ["loadstart","loadedmetadata","loadeddata","playing"])document.addEventListener(n,(e)=>__s.push(n+"@"+Date.now()),true)`);
  const go = async (k, name) => { await a.ev("__s.length=0"); const n0 = a.n.live.length, t0 = Date.now(); await a.key(k); await sleep(5000); console.log("FIRST", rate, v, name, "requests", a.n.live.slice(n0).map((x) => x[0] - t0 + ":" + x[1].slice(-22)).join(" "), "|", (await a.ev("__s.join(' ')")).split(" ").filter(Boolean).map((x) => { const [n, t] = x.split("@"); return n + ":" + (t - t0); }).join(" ")); };
  for (let i = 0; i < 3; i++) await a.press("ArrowDown", 300); await go("Enter", "ok1"); if (!(await a.ev(PLAYER))) await go("Enter", "ok2"); for (let i = 0; i < 6; i++) await go("ArrowUp", "zap" + i); } finally { await a.close(); } }
process.exit(0);
