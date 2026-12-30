// сервер каталога молчит; затем отвечает. Старый движок без наблюдателей.
import { msx, sleep } from "./lib.mjs"; const w = await msx(); let hold = true; const held = [];
w.on((e) => { if (e.method === "Fetch.requestPaused") { if (hold) held.push(e.params.requestId); else void w.send("Fetch.continueRequest", { requestId: e.params.requestId }); } });
await w.go(); await w.ev(`localStorage.removeItem('skmate.kino.v1')`); await w.send("Fetch.enable", { patterns: [{ urlPattern: "*nutrokstore.xyz/skmate/tv/kino/*" }] }); await w.go();
console.log("старт страницы, мс", await w.ev("Math.round(performance.now())")); await w.nav("nav-kino"); await sleep(500); console.log("сразу", await w.ev("Math.round(performance.now())"), await w.where(), await w.ev(`document.querySelector('.kn-page')?.textContent.slice(0,80)`));
await sleep(20000); console.log("через 21 с", await w.ev(`document.querySelector('.kn-page')?.textContent.slice(0,80)`)); await w.shot("m-net.jpg"); await w.key("ArrowDown", 3); console.log("вниз:", await w.at());
hold = false; for (const id of held) void w.send("Fetch.continueRequest", { requestId: id }); await w.key("Enter"); console.log("пришло", await w.until(`!!document.querySelector('.kn-card')`), await w.where());
await w.send("Fetch.disable");
const { identifier } = (await w.send("Page.addScriptToEvaluateOnNewDocument", { source: "delete window.IntersectionObserver; delete window.IntersectionObserverEntry; delete window.ResizeObserver;" })).result;
await w.go(); await w.nav("nav-kino"); await w.until(`!!document.querySelector('.kn-card')`); await sleep(800); const rows = () => w.ev(`(()=>{const r=[...document.querySelectorAll('.kn-row')];return r.filter(x=>x.querySelector('.kn-card')).length+' из '+r.length})()`); console.log("без наблюдателей, рядов с карточками", await rows());
await w.key("ArrowDown", 12, 400); console.log("после 12 вниз", await rows(), await w.at()); await w.shot("m-star.jpg"); await w.send("Page.removeScriptToEvaluateOnNewDocument", { identifier }); w.done();
