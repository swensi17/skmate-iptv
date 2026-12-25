// Что происходит во всех потоках вокруг пропавшего кадра: node hold.mjs <вариант>
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs";
const CSS = { asis: "", noscroll: ".drm .d-scroll{display:none!important}", nologo: ".drm .d-logo{display:none!important}", nopick: ".drm .d-row.pick{background:none!important}" };
const v = process.argv[2]; const TV = await provider(10000);
const a = await open({ dist: "web/apps/tv/dist", seed: seed(TV.url, { design: "drm" }, ""), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] });
await sleep(9000); await a.send("Emulation.setCPUThrottlingRate", { rate: 6 }); await a.reload(); await sleep(14000);
await a.ev(`(function(){var s=document.createElement("style");s.textContent=${JSON.stringify(CSS[v])};document.head.appendChild(s)})()`); await sleep(500);
for (let i = 0; i < 3; i++) { await a.key("ArrowDown"); await sleep(300); }
const run = async () => { await a.ev(`window.__f=[];window.__run=true;(function f(l){requestAnimationFrame(function(n){if(l)__f.push(n-l);if(l&&n-l>25)performance.mark("GAP"+Math.round(n-l));if(__run)f(n)})})(0)`); await a.key("ArrowDown", 4000); await a.ev("__run=false");
  const fr = JSON.parse(await a.ev("JSON.stringify(__f)")); await sleep(500); console.log("##", v, "худший", Math.round(Math.max(...fr)), "дольше 25 мс", fr.filter((x) => x > 25).length, "из", fr.length, "где", fr.map((x, i) => (x > 25 ? `${i}:${Math.round(x)}` : 0)).filter(Boolean).join(" ")); };
await run(); await run();
await a.send("Tracing.start", { categories: "devtools.timeline,disabled-by-default-devtools.timeline,disabled-by-default-devtools.timeline.frame,blink.user_timing,cc,viz,v8,toplevel", transferMode: "ReportEvents" });
await run(); await a.send("Tracing.end"); for (let i = 0; i < 100 && !a.trace.done; i++) await sleep(100);
const names = {}; a.trace.forEach((e) => { if (e.name === "thread_name") names[e.pid + ":" + e.tid] = e.args.name; });
const gaps = a.trace.filter((e) => /^GAP/.test(e.name)).slice(1, 3); const X = a.trace.filter((e) => e.ph === "X" && e.dur > 1500);
for (const g of gaps) { console.log("## ", v, g.name); const from = g.ts - 75000; X.filter((e) => e.ts > from && e.ts < g.ts).sort((x, y) => x.ts - y.ts).slice(0, 60).forEach((e) => console.log("##    ", ((e.ts - g.ts) / 1000).toFixed(1), (e.dur / 1000).toFixed(1), names[e.pid + ":" + e.tid], e.name, JSON.stringify(e.args || {}).slice(0, 90))); }
await a.close(); TV.close(); process.exit(0);
