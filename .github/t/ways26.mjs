// node .github/t/ways26.mjs <dist> <tag>: the code window over several servers, the phone's page and the sync, on the stand-in servers
import fs from "node:fs"; import path from "node:path"; import { lab, sleep } from "./lab.mjs"; import { open } from "./cdp.mjs"; import { codes, RULES } from "./codes.mjs";
const [dist, tag] = process.argv.slice(2), site = path.resolve(dist.replace(/dist-old$/, "dist")), ARGS = ["--ignore-certificate-errors", "--host-resolver-rules=" + RULES(9443)]; fs.mkdirSync("out", { recursive: true });
const DLG = `(()=>{const d=document.querySelector(".dialog.qr");if(!d)return "none";const w=d.getBoundingClientRect();return JSON.stringify({text:d.innerText.replace(/\\s+/g," ").slice(0,260),qr:!!d.querySelector(".code-qr svg:not(.ticks) path"),spin:!!d.querySelector(".ticks"),box:[Math.round(w.left),Math.round(w.top),Math.round(w.width),Math.round(w.height)],btn:[...d.querySelectorAll("button")].map(b=>{const r=b.getBoundingClientRect(),g=document.createRange();g.selectNodeContents(b);const t=g.getBoundingClientRect();return [b.innerText.trim(),Math.round(r.width),Math.round(r.height),t.left>=r.left-1&&t.right<=r.right+1&&t.top>=r.top-1&&t.bottom<=r.bottom+1&&r.left>=w.left&&r.right<=w.right&&r.bottom<=w.bottom]})})})()`;
async function tv(name, up, o, run) {
  const net = await codes(9443, site, up), a = await lab({ dist, ua: /old/.test(dist) ? "tizen24" : "tizen4", channels: 20, set: { language: "ru", ...o.set }, args: ARGS, ...o.size });
  const id = async (x) => { for (let i = 0; i < 60; i++) { if (await a.ev(`(()=>{const e=document.querySelector('[data-focus="${x}"]');if(!e)return false;e.focus();return true})()`)) { await a.press("Enter", 600); return; } await sleep(150); } throw new Error("no " + x); };
  try {
    for (let i = 0; i < 100 && !(await a.ev(`!!document.querySelector(".lrow")`)); i++) await sleep(200); await sleep(1200);
    for (let i = 0; i < 6 && !(await a.ev(`!!document.querySelector('[data-focus="sheet-app"]')`)); i++) { await a.ev(`document.querySelector('.tb-rail [data-focus="nav-settings"]')?.click()`); await sleep(900); }
    if (o.sync) { await id(o.sync); } else { await id("sheet-sources"); await id("row-tab_SOURCES"); await id("pl-add-open"); await id("pl-ch-phone"); }
    const t0 = Date.now(), at = async (s, label) => { while (Date.now() - t0 < s * 1000) await sleep(50); const say = await a.ev(o.sync ? `(document.querySelector(".ts-window")||document.body).innerText.replace(/\\s+/g," ").slice(0,300)` : DLG); console.log("CHECK way", tag, name, label ?? s + "s", say); await a.shot(`out/${tag}-${name}-${label ?? s}.jpg`); return say; };
    await run({ a, net, at, id, kept: async () => JSON.parse((await a.ev(`localStorage["skmate.pair.phone"]||"null"`)) ?? "null") });
    console.log("CHECK way", tag, name, "log", [...new Set(net.log)].join(" | "), "errors", JSON.stringify(a.errors.slice(0, 2)));
  } catch (e) { console.log("CHECK way ERR", tag, name, String(e).slice(0, 300), net.log.slice(-8).join(" | ")); await a.shot(`out/${tag}-${name}-err.jpg`); } finally { await a.close(); net.close(); await sleep(300); }
}
async function phone(link, fill, name) { const b = await open({ dist: site, width: 390, height: 844, mobile: true, args: ARGS }); try { await b.send("Page.navigate", { url: link }); await sleep(2500); await b.ev(`(()=>{const f=${JSON.stringify(fill)};for(const k in f){const e=document.getElementById(k);e.value=f[k];e.dispatchEvent(new Event("input"))}document.getElementById("go").click()})()`); let s = ""; for (let i = 0; i < 80; i++) { await sleep(250); s = await b.ev(`document.body.classList.contains("sent")?"SENT "+document.getElementById("after").textContent:document.getElementById("st").textContent`); if (s) break; } console.log("CHECK phone", tag, name, s); await b.shot(`out/${tag}-phone-${name}.jpg`); } finally { await b.close(); } }
const PL = { server: "http://srv.example:8080", user: "u", pass: "p", name: "Дом" };
await tv("second", { one: false, two: true, site: true }, {}, async ({ at, kept }) => { await at(0.4); await at(4); const c = await kept(); console.log("CHECK way kept", tag, JSON.stringify({ ...c, key: c.key?.length })); if (c.key) await phone(`https://skmate.uz/add/?c=${c.code}&s=9#k=${c.key}`, PL, "foreign-number"); await phone(`https://skmate.uz/add/?c=${c.code}&s=${c.way}${c.key ? "#k=" + c.key : ""}`, PL, "qr"); await at(0, "came"); });
const half = { one: false, two: true, site: true };
await tv("typed", half, {}, async ({ at, kept }) => { await at(3); half.one = true; const c = await kept(); await phone("https://skmate.uz/add/", { code: c.code, tk: c.typed ?? "", ...PL }, "typed"); await at(0, "came"); });
await tv("oldlink", { one: true, two: true, site: true }, {}, async ({ at, kept }) => { await at(3); const c = await kept(); await phone(`https://skmate.uz/add/?c=${c.code}${c.key ? "#k=" + c.key : ""}`, PL, "no-number"); await at(0, "came"); });
const all = { one: false, two: false, site: true };
await tv("closed", all, {}, async ({ at }) => { await at(8); all.two = true; await at(27, "back"); });
await tv("closed-de140", { one: false, two: false, site: true }, { set: { language: "de", fontSize: 140 } }, async ({ at }) => { await at(8); });
await tv("closed-ar720", { one: false, two: false, site: true }, { set: { language: "ar" }, size: { width: 1280, height: 720 } }, async ({ at }) => { await at(8); });
await tv("offline", { one: false, two: false, site: false }, {}, async ({ at }) => { await at(8); await at(15); });
await tv("sync", { one: false, two: true, site: true }, { sync: "sheet-sync" }, async ({ at, id }) => { await id("sync-mode"); await at(6); });
process.exit(0);
