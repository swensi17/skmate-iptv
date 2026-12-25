// Из чего складываются длинные кадры при удержании стрелки: задачи главного потока дольше 20 мс и что внутри них.
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs";
const TV = await provider(10000);
for (const design of ["drm", "skmate"]) {
  const a = await open({ dist: "web/apps/tv/dist", seed: seed(TV.url, { design }, ""), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] });
  await sleep(9000); await a.send("Emulation.setCPUThrottlingRate", { rate: 6 }); await a.reload(); await sleep(16000);
  if (design === "skmate") { await a.key("ArrowRight"); await sleep(1500); }
  for (let i = 0; i < 3; i++) { await a.key("ArrowDown"); await sleep(300); }
  await a.send("Tracing.start", { categories: "devtools.timeline,disabled-by-default-devtools.timeline,v8", transferMode: "ReportEvents" });
  await a.key("ArrowDown", 4000); await a.send("Tracing.end"); for (let i = 0; i < 100 && !a.trace.done; i++) await sleep(100);
  const all = a.trace.filter((e) => e.ph === "X" && e.dur); const per = {}; all.forEach((e) => { if (e.name === "FunctionCall" || e.name === "Layout") per[e.pid + ":" + e.tid] = (per[e.pid + ":" + e.tid] || 0) + 1; });
  const main = Object.entries(per).sort((x, y) => y[1] - x[1])[0][0]; const mine = all.filter((e) => e.pid + ":" + e.tid === main);
  const t0 = Math.min(...mine.map((e) => e.ts)); const tasks = mine.filter((e) => /RunTask/.test(e.name)).sort((x, y) => x.ts - y.ts); const sum = {}; mine.forEach((e) => { if (!/RunTask/.test(e.name)) sum[e.name] = (sum[e.name] || 0) + e.dur / 1000; });
  console.log("##", design, "задач", tasks.length, "итого мс", Object.entries(sum).sort((x, y) => y[1] - x[1]).slice(0, 12).map(([k, v]) => `${k} ${v.toFixed(0)}`).join(", "));
  tasks.filter((t) => t.dur > 20000).slice(0, 40).forEach((t) => { const inn = {}; mine.forEach((e) => { if (e !== t && e.ts >= t.ts && e.ts + e.dur <= t.ts + t.dur) { const k = e.name + (e.args?.data?.functionName ? ":" + e.args.data.functionName : "") + (e.args?.data?.type ? ":" + e.args.data.type : ""); inn[k] = (inn[k] || 0) + e.dur / 1000; } }); console.log("  ", ((t.ts - t0) / 1000).toFixed(0), (t.dur / 1000).toFixed(0) + "мс", Object.entries(inn).sort((x, y) => y[1] - x[1]).slice(0, 7).map(([k, v]) => `${k} ${v.toFixed(0)}`).join(", ")); });
  await a.close();
}
TV.close(); process.exit(0);
