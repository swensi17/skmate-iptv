import fs from "node:fs"; import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./prov.mjs";
const [dist, tag, kind = "webos", optsText = "{}"] = process.argv.slice(2), opts = JSON.parse(optsText); fs.mkdirSync("out", { recursive: true });
const TV = await provider(opts);
const ua = kind === "tizen" ? "Mozilla/5.0 (SMART-TV; LINUX; Tizen 6.0) AppleWebKit/537.36 (KHTML, like Gecko) 76.0.3809.146/6.0 TV Safari/537.36" : "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 WebAppManager";
const a = await open({ dist, ua, args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"], seed: seed(TV.url, { preview: true, previewAudio: true, previewAudioSet: true, openAtOnce: false, engine: opts.engine ?? "auto", ...(opts.settings ?? {}) }) });
const at = () => a.ev(`(document.activeElement&&document.activeElement.getAttribute("data-focus"))||""`);
const vid = () => a.ev(`[].slice.call(document.querySelectorAll("video")).map(function(v){return Math.round(v.getBoundingClientRect().width)+":"+(v.videoWidth&&!v.paused&&v.readyState>2?"plays":v.src||v.currentSrc?"opens":"empty")}).join(",")||"none"`);
const click = (s) => a.ev(`(function(){var e=document.querySelector(${JSON.stringify(s)});if(!e)return false;e.focus();e.click();return true})()`);
let mark = 0, total = 0, beside = 0;
const step = async (name, wait = 4000) => { await sleep(wait); const r = TV.report(mark); mark = TV.last(); total += r.views; beside += r.beside; console.log(`${tag} | ${name} | просмотров ${r.views} | рядом ${r.beside} | отказов ${r.refused} | ${r.list} | видео ${await vid()} | фокус ${await at()}`); await a.shot(`out/${tag}-${name}.jpg`); };
const part = opts.part ?? "walk";
try {
  for (let i = 0; i < 6 && !/^ch-/.test(await at()); i++) { await a.key("ArrowRight"); await sleep(400); }
  await step("start");
  if (part === "walk") {
    for (let i = 0; i < 4; i++) { await a.key("ArrowDown"); await sleep(1500); } await step("list-4");
    await a.key("Enter"); await step("ok"); if (!/^19\d\d:/.test(await vid())) { await a.key("Enter"); await step("ok2"); }
    for (let i = 0; i < 10; i++) { await a.key("PageUp"); await sleep(300); } await step("zap-10-fast");
    for (let i = 0; i < 4; i++) { await a.key("PageUp"); await sleep(5000); } await step("zap-4-slow", 1000);
    await a.key("ArrowLeft"); await step("panel"); for (let i = 0; i < 4; i++) { await a.key("ArrowDown"); await sleep(1300); } await step("panel-walk-4", 1500);
    await a.key("Escape"); await step("panel-back"); await a.key("Escape"); await step("leave");
    await click("[data-focus='nav-guide']"); await step("guide"); for (let i = 0; i < 3; i++) { await a.key("ArrowDown"); await sleep(2500); } await step("guide-3");
    await a.key("Enter"); await sleep(600); await a.key("ArrowLeft"); await sleep(500); await a.key("ArrowLeft"); await sleep(500); await a.key("Enter"); await step("archive", 6000); await a.key("Escape"); await sleep(800); await a.key("Escape"); await step("archive-left");
  } else if (part === "lite") {
    await a.key("Enter"); await sleep(2500); if (!/^19\d\d:/.test(await vid())) await a.key("Enter"); await step("full");
    for (let i = 0; i < 3; i++) for (const [v, n] of [["drm", "lite"], ["skmate", "back"]]) {
      // The setting itself, by the app's own row.
      const got = await a.ev(`(async function(){var w=function(ms){return new Promise(function(r){setTimeout(r,ms)})};var q=function(s){return document.querySelector(s)};if(window.__skset){window.__skset({design:"${v}"});return "hook"}return "none"})()`);
      if (got !== "hook") { console.log("no hook"); break; } await step(`${n}-${i + 1}`, 5000);
    }
  } else if (part === "view") {
    // The strips have to stand edge to edge with the picture, on every size of the interface.
    const edges = async (n) => { console.log(`${tag} | ${n} | ` + await a.ev(`(function(){var v=[].slice.call(document.querySelectorAll("video")).filter(function(x){return !x.paused&&x.videoWidth})[0];if(!v)return "no picture";var r=v.getBoundingClientRect();var z=[].slice.call(document.body.children).filter(function(d){return d.getAttribute("aria-hidden")&&d.style.zIndex==="-1"}).map(function(d){var q=d.getBoundingClientRect();return [q.left,q.top,q.right,q.bottom].map(Math.round).join(",")+" "+getComputedStyle(d).backgroundColor});return "video "+[r.left,r.top,r.right,r.bottom].map(Math.round).join(",")+" | strips "+(z.join(" ; ")||"none")+" | "+document.documentElement.className+" | hole "+(getComputedStyle(document.documentElement,"::before").display)})()`)); await a.shot(`out/${tag}-${n}.jpg`); };
    await a.key("Enter"); await sleep(4500); await edges("list"); await click("[data-focus='nav-guide']"); await sleep(4500); await edges("guide"); await a.key("ArrowDown"); await sleep(4000); await edges("guide-next");
    await a.key("Enter"); await sleep(3500); await edges("full"); await a.key("Escape"); await sleep(1500); await a.key("Escape"); await sleep(3000); await edges("back");
  } else if (part === "tiles") {
    await a.key("Enter"); await sleep(2500); if (!/^19\d\d:/.test(await vid())) await a.key("Enter"); await sleep(9000);
    const look = async (n) => console.log(`${tag} | tiles | ${n} | инфо ${await a.ev(`!!document.querySelector(".tb-hud:not(.out)")`)} | кнопок ${await a.ev(`document.querySelectorAll(".tb-tile").length`)} | недавних ${await a.ev(`document.querySelectorAll("[data-focus^='tr-']").length`)} | фокус ${await at()} | видео ${await vid()}`);
    for (const k of ["Enter", "ArrowRight", "ArrowDown", "Enter", "Enter", "ArrowUp", "ArrowDown", "Escape"]) { await a.key(k); await sleep(1100); await look(k); if (k === "Enter") await a.shot(`out/${tag}-tiles.jpg`); }
  } else if (part === "multi") {
    await a.key("Enter"); await sleep(2500); if (!/^19\d\d:/.test(await vid())) await a.key("Enter"); await sleep(4000);
    const has = () => a.ev(`!!document.querySelector("[data-focus='tb-mv'],[data-focus$='tb-mv']")`);
    for (const k of ["Enter", "ArrowDown", "ArrowDown", "Enter"]) { if (await has()) break; await a.key(k); await sleep(1300); }
    console.log(`${tag} | multi | кнопка ${await has()} | на ней ${await a.ev(`(function(){var e=document.querySelector("[data-focus$='tb-mv']");if(!e)return false;e.focus();return document.activeElement===e})()`)}`); await a.key("Enter"); await sleep(1200); await a.shot(`out/${tag}-multi.jpg`);
    console.log(`${tag} | multi | сетка ${await a.ev(`!!document.querySelector(".multiview")`)} | текст ${await a.ev(`(document.body.innerText.match(/.*(канал одновременно|ещё канал|ещё один канал|не тянет|декод)[^\\n]*/i)||["нет"])[0]`)} | видео ${await vid()}`);
    if (await a.ev(`!!document.querySelector(".multiview")`)) { await a.key("ArrowRight"); await sleep(500); await a.key("Enter"); await sleep(1500); await a.shot(`out/${tag}-multi-pick.jpg`); }
  } else if (part === "limit") {
    await a.key("Enter"); await sleep(2500); if (!/^19\d\d:/.test(await vid())) await a.key("Enter"); await step("full");
    TV.o.refuse = true; await step("refused-60s", 60000); TV.o.refuse = false; await step("allowed", 25000);
    await a.key("PageUp"); await step("next");
  }
  console.log(`${tag} | ИТОГО | просмотров ${total} | рядом ${beside} | ошибки ${JSON.stringify(a.errors.slice(0, 2))}`);
} finally { await a.close(); TV.close(); } process.exit(0);
