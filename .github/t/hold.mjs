// Удержание стрелки в DRM при разных слоях: node hold.mjs <вариант>. Три удержания по 4 секунды.
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs";
const CSS = { asis: "", rows: ".drm .d-row{will-change:transform}", rows3d: ".drm .d-row{-webkit-transform:translateZ(0);transform:translateZ(0)}", list: ".drm .d-list{will-change:transform}" };
const v = process.argv[2]; const design = v === "skmate" ? "skmate" : "drm"; const TV = await provider(10000);
const a = await open({ dist: "web/apps/tv/dist", seed: seed(TV.url, { design }, ""), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] });
await sleep(9000); await a.send("Emulation.setCPUThrottlingRate", { rate: 6 }); await a.reload(); await sleep(14000);
await a.ev(`(function(){var s=document.createElement("style");s.textContent=${JSON.stringify(CSS[v] || "")};document.head.appendChild(s)})()`); await sleep(500);
if (design === "skmate") { await a.key("ArrowRight"); await sleep(1500); }
for (let i = 0; i < 3; i++) { await a.key("ArrowDown"); await sleep(300); }
for (let t = 0; t < 3; t++) {
  await a.ev(`window.__f=[];window.__run=true;(function f(l){requestAnimationFrame(function(n){if(l)__f.push(n-l);if(__run)f(n)})})(0)`); await a.key("ArrowDown", 4000); await a.ev("__run=false");
  const fr = JSON.parse(await a.ev("JSON.stringify(__f)")); await sleep(500);
  console.log("##", v, "худший", Math.round(Math.max(...fr)), "дольше 25 мс", fr.filter((x) => x > 25).length, "из", fr.length, "где", fr.map((x, i) => (x > 25 ? `${i}:${Math.round(x)}` : 0)).filter(Boolean).join(" "));
}
await a.close(); TV.close(); process.exit(0);
