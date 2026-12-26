// Сколько просмотренного видео плеер держит позади: node buf.mjs <секунд>
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs"; fs.mkdirSync("out", { recursive: true });
const one = async (design) => { const TV = await provider(120);
  const extra = `S("skmate.hlsfirst","1");`, log = `window.__l=[];["log","debug","warn","info"].forEach(function(k){var o=console[k];console[k]=function(){var t=[].slice.call(arguments).join(" ");if(/flush|remov|back buffer|quota|trim|evict/i.test(t))window.__l.push(Math.round(performance.now()/1000)+" "+t.slice(0,220));o.apply(console,arguments)}});`;
  const a = await open({ dist: "web/apps/tv/dist", seed: log + seed(TV.url, { design }, extra), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] }); await sleep(8000);
  if (design !== "drm") for (let i = 0; i < 4 && !/Канал \d/.test(await a.ev("document.activeElement.textContent||''")); i++) { await a.key("ArrowRight"); await sleep(600); }
  await a.key("Enter"); await sleep(3000); if (design !== "drm") await a.key("Enter");
  for (let t = 0; t <= Number(process.argv[2]); t += 15) { console.log(design, t, await a.ev(`(function(){var v=document.querySelector("video");if(!v)return "нет видео";var b=v.buffered,o=[];for(var i=0;i<b.length;i++)o.push([+b.start(i).toFixed(1),+b.end(i).toFixed(1)]);return JSON.stringify({t:+v.currentTime.toFixed(1),src:v.currentSrc.slice(0,5),paused:v.paused,b:o,behind:b.length?Math.round(v.currentTime-b.start(0)):null})})()`)); await sleep(15000); }
  const l = await a.ev("JSON.stringify(window.__l)"); fs.writeFileSync(`out/${design}.log.json`, l); console.log(design, "ЖУРНАЛ", JSON.parse(l).length); JSON.parse(l).slice(0, 70).forEach((x) => console.log("   ", x)); console.log(design, "ошибки", a.errors.slice(0, 3)); await a.close(); TV.close(); };
await Promise.all(["drm", "skmate"].map(one)); process.exit(0);
