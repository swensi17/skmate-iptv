// The arrow held in the channel list: how many rows pass and how smoothly. HOLD tag version rows/s, worst gap, work per row
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs"; fs.mkdirSync("out", { recursive: true });
const med = (a) => { const b = [...a].sort((x, y) => x - y); return Math.round(b[b.length >> 1] * 10) / 10; };
const metrics = async (a) => Object.fromEntries((await a.send("Performance.getMetrics")).metrics.map((m) => [m.name, m.value]));
const at = `(()=>{const m=/номер (\\d+)/.exec(document.activeElement.innerText||"");return m?+m[1]:-1})()`;
const res = {};
async function run(v, dist, tag, ua, cpu) {
  const a = await lab({ dist, ua, cpu, channels: 3000, guideChannels: 300 });
  try {
    for (let t = 0; t < 200 && !(await a.ev(`!!document.querySelector(".lrow")`)); t++) await sleep(150); await sleep(6000);
    if ((await a.ev(at)) < 0) await a.ev(`document.querySelector(".lrow,.vrow button")?.focus()`);
    const loop = `(()=>{const t=performance.now();let x=0;for(let i=0;i<3e7;i++)x+=i%7;return Math.round(performance.now()-t)})()`; const l0 = await a.ev(loop); await a.send("Emulation.setCPUThrottlingRate", { rate: 1 }); const l1 = await a.ev(loop); await a.send("Emulation.setCPUThrottlingRate", { rate: cpu }); await sleep(300); console.log("## HOLD throttle", tag, v, cpu, "loop", l0, l1, await a.ev(loop));
    await a.send("Performance.enable"); await a.ev(`window.__f=[];(()=>{let l=performance.now();const f=(t)=>{__f.push(t-l);l=t;requestAnimationFrame(f)};requestAnimationFrame(f)})()`);
    for (let i = 0; i < 5; i++) {
      const r0 = await a.ev(at), m0 = await metrics(a), t0 = Date.now(); await a.ev("__f.length=0"); await a.key("ArrowDown", 4000); const t1 = Date.now(), f = await a.ev("JSON.stringify(__f)").then(JSON.parse), m1 = await metrics(a); await sleep(1500); const rows = (await a.ev(at)) - r0; const s = [...f].sort((x, y) => y - x);
      const o = (res[`${tag} ${v}`] ??= { rows: [], p95: [], worst: [], work: [] }); if (i) { o.rows.push(rows / ((t1 - t0) / 1000)); o.p95.push(s[Math.floor(s.length * 0.05)] ?? 0); o.worst.push(s[0] ?? 0); o.work.push(((m1.TaskDuration - m0.TaskDuration) * 1000) / Math.max(1, rows)); }
    }
    await a.shot(`out/hold-${tag}-${v}.jpg`); if (a.errors.length) console.log("ERR", tag, v, a.errors[0].slice(0, 200));
  } finally { await a.close(); }
}
for (let round = 0; round < 3; round++) for (const cpu of [10, 25]) for (const v of ["v18", "v19", "new"]) { await run(v, `../${v}/dist`, `webos6x${cpu}`, "webos6", cpu); await run(v, `../${v}/dist-old`, `tizen24x${cpu}`, "tizen24", cpu); }
for (const [k, o] of Object.entries(res)) console.log("## HOLD", k, "rows/s", med(o.rows), "frame p95 ms", med(o.p95), "worst ms", med(o.worst), "work per row ms", med(o.work), "n", o.rows.length);
process.exit(0);
