// Список после долгого перерыва: когда на месте текст и когда логотипы, и сколько памяти занято без списка. node logo.mjs <new|was> <повтор>
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs"; import { execSync } from "node:child_process"; fs.mkdirSync("out", { recursive: true });
const [B, R] = process.argv.slice(2); const TV = await provider(2500);
const a = await open({ dist: B === "was" ? "base/dist" : "web/apps/tv/dist", seed: seed(TV.url, { design: "drm" }), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] });
const pss = () => { const all = execSync("ps -eo pid=,ppid=,args=", { maxBuffer: 1e8 }).toString().split("\n").map((l) => /^\s*(\d+)\s+(\d+)\s+(.*)$/.exec(l)).filter(Boolean); const kids = new Set([a.pid()]); for (let i = 0; i < 4; i++) for (const m of all) if (kids.has(+m[2])) kids.add(+m[1]); return Math.max(...all.filter((m) => kids.has(+m[1]) && /type=renderer/.test(m[3])).map((m) => +/^Pss:\s+(\d+)/m.exec(fs.readFileSync(`/proc/${m[1]}/smaps_rollup`, "utf8"))[1])) / 1024; };
const open1 = async () => {
  // Кадры листа: стоит видео, сравнивается только место списка
  const f = []; await a.ev(`(function(){var v=document.querySelector("video");v&&v.pause()})()`); await sleep(400); const t = Date.now(); await a.key("Enter");
  while (Date.now() - t < 2500) { const at = Date.now() - t; const r = await a.send("Page.captureScreenshot", { format: "png", clip: { x: 0, y: 0, width: 700, height: 1000, scale: 0.5 } }); f.push([at, r.data]); }
  const last = f[f.length - 1][1]; const i = f.findIndex((x) => x[1] === last); const text = await a.ev(`document.querySelectorAll(".d-row").length`); return { settled: f[i][0], frames: f.length, rows: text };
};
await sleep(9000); await a.key("ArrowDown"); await a.key("Enter"); await sleep(6000); const out = { B, R, close: Math.round(pss()), opens: [], fast: [] };
for (let i = 0; i < 3; i++) { await sleep(40000); await a.send("HeapProfiler.collectGarbage"); await sleep(1500); const mem = Math.round(pss() * 10) / 10; const o = await open1(); out.opens.push({ mem, ...o }); if (i === 0) await a.shot(`out/list-${B}-${R}.jpg`); await a.key("Escape"); await sleep(1500); out.fast.push((await open1()).settled); await a.key("Escape"); await sleep(500); await a.ev(`(function(){var v=document.querySelector("video");v&&v.play()})()`); }
console.log(JSON.stringify(out)); fs.writeFileSync(`out/logo-${B}-${R}.json`, JSON.stringify(out)); await a.close(); TV.close(); process.exit(0);
