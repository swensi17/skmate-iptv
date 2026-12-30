import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
/* node pamyat.mjs <dist> <tag> : ten minutes of going around, the memory after each two */
const [dist, tag] = process.argv.slice(2);
fs.copyFileSync(new URL("./v1.json", import.meta.url), "v1.json"); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
const L = await lab({ dist, N: 20000, G: 1500, port: 8951, boot: 100, cpu: 1, set: { preview: false } }), q = L.ev;
const until = async (s, ms = 30000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await q(`!!document.querySelector(${JSON.stringify(s)})`)) return true; } catch {} await sleep(50); } throw new Error("нет " + s); };
const hold = async (k, n) => { for (let i = 0; i < n; i++) { await L.down(k, i > 0); await sleep(70); } await L.up(k); };
const go = async (nav, sel) => { await q(`document.querySelector('[data-focus="nav-${nav}"]').click()`); await until(sel); await q(`document.querySelector(${JSON.stringify(sel)}).focus()`); };
try {
  await until('[data-focus^="ch-"]', 90000); await sleep(6000);
  const said = async (n) => console.log(`== ${tag} ${n} мин`, JSON.stringify(await L.heap()));
  await go("live", '[data-focus^="ch-"]'); await sleep(1500); await said(0); const t0 = Date.now(); let next = 2, rounds = 0;
  while (Date.now() - t0 < 600000) {
    await go("live", '[data-focus^="ch-"]'); await hold("ArrowDown", 40); await go("kino", '.kino [data-focus^="kn-"]:not([data-focus^="kn-f-"]):not([data-focus="kn-search"])'); await hold("ArrowRight", 8); await hold("ArrowDown", 30); await sleep(500); await hold("ArrowRight", 5);
    await L.key("Enter", 1500); await L.key("Escape", 900); await hold("ArrowUp", 10); await go("guide", '[data-focus="guide-grid"]'); await hold("ArrowDown", 15); await hold("ArrowRight", 15); rounds++;
    if ((Date.now() - t0) / 60000 >= next) { await go("live", '[data-focus^="ch-"]'); await sleep(1500); await said(next); next += 2; }
  }
  await go("live", '[data-focus^="ch-"]'); await sleep(1500); await said("конец"); console.log(`== ${tag} кругов ${rounds}, ошибок ${L.errors.length}`, JSON.stringify(L.errors.slice(0, 3)));
} catch (e) { console.log("==", tag, "ERR", e.stack); await L.shot(`${tag}-err.jpg`).catch(() => 0); process.exitCode = 1; } finally { await L.close(); }
process.exit(process.exitCode ?? 0);
