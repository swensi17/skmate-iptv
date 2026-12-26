// node .github/t/mem26.mjs <builds dir> <tag>: Tizen 2.4 build, 300 channels, a guide of 150 with descriptions; 3 runs
import { lab, sleep } from "./lab.mjs"; const [root, tag] = process.argv.slice(2);
const med = (l) => [...l].sort((x, y) => x - y)[l.length >> 1];
const heap = [], p95 = [], slow = [], desc = [];
for (let i = 0; i < 3; i++) { const a = await lab({ dist: `${root}/dist-old`, ua: "tizen24", channels: 300, guideChannels: 150, desc: "Подробное описание передачи: о чём она, кто снимался и чем всё закончится. ".repeat(4) });
  try { await a.send("Emulation.setCPUThrottlingRate", { rate: 6 }); await sleep(14000); await a.ev(`document.querySelector(".lrow,.vrow button")?.focus()`);
    await a.send("HeapProfiler.collectGarbage"); heap.push(+((await a.ev("performance.memory.usedJSHeapSize")) / 1048576).toFixed(1));
    await a.ev(`window.__f=[];(function n(l){requestAnimationFrame(t=>{if(l)window.__f.push(t-l);n(t)})})(0)`);
    for (let k = 0; k < 40; k++) { await a.key("ArrowDown"); await sleep(120); }
    const f = JSON.parse(await a.ev("JSON.stringify(window.__f)")).sort((x, y) => x - y); p95.push(Math.round(f[Math.floor(f.length * .95)])); slow.push(f.filter((x) => x > 50).length);
    await sleep(3000); desc.push(await a.ev(`document.body.innerText.includes("Подробное описание")`)); } finally { await a.close(); } }
console.log("CHECK", tag, "tizen2.4", JSON.stringify({ heapMB: heap, heapMed: med(heap), p95ms: p95, p95Med: med(p95), framesOver50: slow, slowMed: med(slow), descriptionShown: desc })); process.exit(0);
