import { msx, sleep } from "./lib.mjs"; const w = await msx();
const log = async (t, r = "") => console.log(t, r, r === "ВЫШЛИ" ? "" : await w.where());
await w.go(); await log("старт"); console.log("меню", await w.nav("nav-kino")); await w.until(`!!document.querySelector('.kn-t .kn-card')`); await log("медиатека"); await w.shot("n-kino.jpg"); await log("назад", await w.back());
await w.go(); await w.nav("nav-kino"); await w.until(`!!document.querySelector('.kn-t .kn-card')`); await sleep(500);
await w.ev(`document.querySelector('.kn-t .kn-card').focus()`); await w.key("Enter", 1, 100); await log("ОК на фильме"); await log("сразу назад", await w.back());
await w.ev(`document.querySelector('.kn-t .kn-card').focus()`); await w.key("Enter", 1, 2500); await log("фильм"); await w.shot("n-film.jpg"); await w.key("Enter", 1, 1500); await log("плеер"); await sleep(6000); await w.shot("n-pleer.jpg");
for (let i = 1; i <= 7; i++) { const r = await w.back(1200); await log("назад " + i, r); if (r === "ВЫШЛИ") break; }
w.done();
