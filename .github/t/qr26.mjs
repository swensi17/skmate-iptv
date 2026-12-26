// node .github/t/qr26.mjs <dist dir> <tag> : the window "from a phone" with a silent, a failing-then-well and a well service
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [dist, tag] = process.argv.slice(2); fs.mkdirSync("out", { recursive: true });
const CORS = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "*", "Access-Control-Allow-Methods": "*", "Content-Type": "application/json" };
for (const [mode, language, set, size] of [["silent", "ru", {}, {}], ["later", "ru", {}, {}], ["well", "ru", {}, {}], ["silent", "de", { fontSize: 140 }, {}], ["silent", "ar", {}, { width: 1280, height: 720 }]]) {
  let news = 0;
  const pair = (q, s, p) => { if (q.method === "OPTIONS") { s.writeHead(204, CORS); return s.end(); } if (p.endsWith("/wait")) return; news++; if (mode === "silent") return; if (mode === "later" && news < 4) { s.writeHead(502, CORS); return s.end("{}"); } s.writeHead(200, CORS); s.end(JSON.stringify({ code: "123456", secret: "s", until: Date.now() / 1000 + 600 })); };
  const a = await lab({ dist, ua: /old/.test(dist) ? "tizen24" : "tizen4", channels: 30, set: { language, ...set }, pair, args: ["--host-resolver-rules=MAP nutrokstore.xyz 127.0.0.1:8791 , MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"], ...size });
  const id = async (x) => { for (let i = 0; i < 60; i++) { if (await a.ev(`(()=>{const e=document.querySelector('[data-focus="${x}"]');if(!e)return false;e.focus();return true})()`)) { await a.press("Enter", 700); return true; } await sleep(150); } throw new Error("no " + x); };
  const say = () => a.ev(`(()=>{const d=document.querySelector(".dialog.qr");if(!d)return "none";const w=d.querySelector(".code-qr"),m=d.querySelector(".code-qr svg:not(.ticks) path"),f=document.activeElement;return JSON.stringify({plate:w?getComputedStyle(w).backgroundColor:null,qr:m?m.getAttribute("d").length:0,spin:!!d.querySelector(".ticks"),text:d.innerText.replace(/\\s+/g," ").slice(0,150),buttons:[...d.querySelectorAll("button")].map(b=>b.dataset.focus),focus:f&&f.dataset.focus,off:[...d.querySelectorAll("*")].filter(e=>e.scrollWidth>e.clientWidth+1&&e.clientWidth>0&&getComputedStyle(e).overflow==="hidden").length,h:Math.round(d.getBoundingClientRect().height),win:innerHeight})})()`);
  try {
    for (let i = 0; i < 100 && !(await a.ev(`!!document.querySelector(".lrow")`)); i++) await sleep(200); await sleep(1500);
    for (let i = 0; i < 6 && !(await a.ev(`!!document.querySelector('[data-focus="sheet-app"]')`)); i++) { await a.ev(`document.querySelector('.tb-rail [data-focus="nav-settings"]')?.click()`); await sleep(900); }
    await id("sheet-sources"); await id("row-tab_SOURCES"); await id("pl-add-open"); await id("pl-ch-phone"); const t0 = Date.now();
    for (const at of mode === "well" ? [3] : [1, 8, 16]) { while (Date.now() - t0 < at * 1000) await sleep(100); console.log("CHECK qr", tag, mode, language, size.width ?? 1920, at + "s asked", news, await say()); await a.shot(`out/${tag}-${mode}-${language}-${at}.jpg`); }
    console.log("CHECK qr errors", tag, mode, JSON.stringify(a.errors.slice(0, 2)));
  } catch (e) { console.log("CHECK qr ERR", tag, mode, String(e).slice(0, 200)); await a.shot(`out/${tag}-${mode}-${language}-err.jpg`); } finally { await a.close(); }
}
process.exit(0);
