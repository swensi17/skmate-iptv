// The first-run wizard in both builds: every step is shot and measured with the same rules as bounds.mjs
import fs from "node:fs"; import { open, sleep } from "./cdp.mjs"; import { UA } from "./lab.mjs";
fs.mkdirSync("out", { recursive: true });
const src = fs.readFileSync(".github/t/bounds.mjs", "utf8"), i = src.indexOf("export const AUDIT = `") + 21, AUDIT = eval(src.slice(i, src.indexOf("})()`;", i) + 5));
let port = 8720, bad = 0;
const one = async (dir, old, lang, font) => {
  const tag = `${dir}${old ? "-old" : ""}-${lang}-${font}`, a = await open({ dist: `../${dir}/dist${old ? "-old" : ""}`, ua: UA[old ? "tizen24" : "webos7"], query: "?layout=tv", width: 1920, height: 1080, port: port++, args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"],
    seed: `if(!localStorage.getItem("skmate.settings.v1"))localStorage.setItem("skmate.settings.v1",JSON.stringify({language:"${lang}",theme:"dark",fontSize:${font},updateOnStart:false,weatherOn:false}))` });
  try { await sleep(6000); if (old) await a.ev(`(()=>{const s=document.createElement("style");s.textContent="button{align-items:flex-start!important}";document.head.appendChild(s)})()`);
    let n = 0; const look = async (w) => { await sleep(900); const r = JSON.parse(await a.ev(AUDIT)); await a.shot(`out/wiz-${tag}-${n++}-${w}.jpg`); for (const x of r) { if (dir === "new") bad++; console.log("CUT", tag, w, x); } };
    const ids = async () => JSON.parse(await a.ev(`JSON.stringify([...document.querySelectorAll("[data-focus]")].map(e=>e.dataset.focus))`));
    const tap = (f) => a.ev(`(()=>{const e=document.querySelector('[data-focus="${f}"]');if(!e)return false;e.focus();e.click();return true})()`);
    if (await tap("terms-accept")) await sleep(1500); const seen = new Set(); let last = "";
    for (let k = 0; k < 9; k++) { const f = await ids(), key = f.join(); console.log("STEP", tag, k, key.slice(0, 230)); if (key === last) break; last = key; await look("s" + k);
      const rows = await a.ev(`document.querySelectorAll(".sw-row").length`);
      if (f.includes("sw-card-type")) { await tap("sw-card-type"); await look("type"); console.log("STEP", tag, "type", (await ids()).join().slice(0, 230));
        const row = await a.ev(`(()=>{const e=document.querySelector(".sw-row");return e?e.dataset.focus:""})()`); if (row) { await tap(row); await look("form"); } break; }
      if (!(await tap("sw-next"))) { if (f.includes("sw-card-profile")) await tap("sw-card-profile"); else break; } await sleep(1200); }
    console.log("DONE", tag, n);
  } catch (e) { bad++; console.log("ERR", tag, String(e).slice(0, 300)); } await a.close(); };
for (const d of ["new"]) for (const old of [true, false]) for (const [l, f] of [["ru", 100], ["de", 140]]) await one(d, old, l, f);
console.log("WIZARD", bad); process.exit(bad ? 1 : 0);
