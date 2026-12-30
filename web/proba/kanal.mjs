import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
/* От нажатия до картинки при переключении канала. node kanal.mjs <dist> <tag> <out> */
const [dist, tag, out] = process.argv.slice(2); fs.writeFileSync("v1.json", '{"films":[]}'); fs.writeFileSync("version", '{"v":"1"}');
const early = `(()=>{const z=window.__z={k:0,src:0,play:0,osd:0,name:""};const d=Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype,"src");Object.defineProperty(HTMLMediaElement.prototype,"src",{configurable:true,get:d.get,set(v){if(!z.src&&v)z.src=performance.now();d.set.call(this,v)}});const s=Element.prototype.setAttribute;Element.prototype.setAttribute=function(a,v){if(a==="src"&&(this.tagName==="VIDEO"||this.tagName==="SOURCE")&&!z.src)z.src=performance.now();return s.call(this,a,v)};
document.addEventListener("playing",()=>{if(z.src&&!z.play)z.play=performance.now()},true);addEventListener("keydown",e=>{if(e.key==="ArrowUp"&&!e.repeat){z.k=performance.now();z.src=z.play=z.osd=0;requestAnimationFrame(()=>setTimeout(()=>{z.osd=performance.now()},0))}},true)})();`;
const L = await lab({ dist, N: 20000, G: 1500, port: 8951, boot: 9000, first: 1, cpu: 6, early }), q = L.ev; const med = (a) => a.slice().sort((x, y) => x - y)[Math.floor(a.length / 2)];
try {
  await sleep(25000); await L.slow(6); await q(`document.querySelector('[data-focus^="ch-"]').focus()`); for (let i = 0; i < 5 && !(await q(`!!document.querySelector(".player")`)); i++) await L.key("Enter", 3500);
  await L.send("Performance.enable"); const work = async () => (await L.send("Performance.getMetrics")).metrics.find((x) => x.name === "TaskDuration").value;
  const src = [], play = [], osd = [], w = []; for (let i = 0; i < 16; i++) { const a = await work(); await L.key("ArrowUp", 4000); const z = await q(`JSON.parse(JSON.stringify(__z))`); if (i > 1) { src.push(z.src - z.k); play.push(z.play - z.k); osd.push(z.osd - z.k); w.push((await work() - a) * 1000); } }
  const r = { osd: Math.round(med(osd)), src: Math.round(med(src)), play: Math.round(med(play)), max: Math.round(Math.max(...play)), work: Math.round(med(w)), none: play.filter((x) => x < 0).length };
  console.log("==", tag, JSON.stringify(r)); fs.appendFileSync(out, JSON.stringify({ tag, ...r }) + "\n"); await L.shot(`${tag}.jpg`);
} catch (e) { console.log(tag, "ERR", e.stack); process.exitCode = 1; } finally { await L.close(); } process.exit(process.exitCode ?? 0);
