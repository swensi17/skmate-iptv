// looks.mjs <dist> <tag> <old?> : the switch of the looks: the bubble's place, and the frames while it moves and while a look opens.
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "../t/tv.mjs"; import fs from "node:fs";
const [dist, tag, cpu = "4"] = process.argv.slice(2); fs.mkdirSync("out", { recursive: true }); let bad = 0;
const ok = (w, c, x = "") => { if (!c) bad++; console.log("CHECK", tag, c ? "PASS" : "FAIL", w, x); };
const TV = await provider(600);
for (const [theme, lang] of [["dark", "ru"], ["light", "ru"], ["dark", "ar"]]) {
  const a = await open({ dist, seed: seed(TV.url, { theme, language: lang, motion: "on" }, `localStorage.setItem("skmate.look","full");`), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] });
  try {
    await sleep(7000); await a.send("Emulation.setCPUThrottlingRate", { rate: Number(cpu) });
    await a.send("Emulation.setFocusEmulationEnabled", { enabled: true }); const has = await a.ev(`!!document.querySelector(".look-bubble")`);
    const at = () => a.ev(`(()=>{const b=(document.querySelector(".look-bubble")||document.body).getBoundingClientRect(),f=document.activeElement&&document.activeElement.dataset.focus,on=document.querySelector(".look-tool.on"),c=(f&&/^look-/.test(f)?document.activeElement:on||document.body).getBoundingClientRect();return{f,off:b&&c?Math.round(Math.abs(b.left-c.left)+Math.abs(b.width-c.width)):null,slab:Math.round(document.querySelector(".look-tools").getBoundingClientRect().width)}})()`);
    await a.ev(`window.__f=[];window.__go=true;(function w(t){window.__f.push(t);var b=document.querySelector(".look-bubble");if(b){window.__x=window.__x||[];var x=Math.round(b.getBoundingClientRect().left);if(window.__x.indexOf(x)<0)window.__x.push(x)}requestAnimationFrame(w)})(performance.now());1`);
    const frames = (from) => a.ev(`(()=>{const f=window.__f.filter(t=>t>=${from}),g=f.slice(1).map((t,i)=>t-f[i]).sort((x,y)=>x-y);return{n:g.length,mid:Math.round(g[g.length>>1]),p95:Math.round(g[Math.floor(g.length*.95)]),worst:Math.round(g[g.length-1]),slow:g.filter(x=>x>34).length}})()`);
    const now = () => a.ev("performance.now()");
    if (has) ok(`${theme} ${lang} at rest`, (await at()).off <= 1, JSON.stringify(await at()));
    const slab = (await at()).slab;
    await a.ev(`document.querySelector('[data-focus="look-tiles"]').focus()`); await sleep(500); let t = await now();
    for (let r = 0; r < 4; r++) for (const l of ["list", "columns", "grid", "columns", "list", "tiles"]) { await a.ev(`document.querySelector('[data-focus="look-${l}"]').focus()`); await sleep(90); }
    const seen = await a.ev(`window.__x?window.__x.length:0`);
    console.log("CHECK", tag, theme, lang, "moving", JSON.stringify(await frames(t))); await sleep(400);
    if (has) { console.log("CHECK", tag, theme, lang, "places the bubble was seen at", seen); ok(`${theme} ${lang} under the cursor`, (await at()).off <= 1, JSON.stringify(await at())); await a.shot(`out/${tag}-${theme}-${lang}-focus.jpg`); }
    for (const l of ["tiles", "columns", "grid", "list"]) {
      t = await now(); await a.ev(`document.querySelector('[data-focus="look-${l}"]').click()`); await sleep(2500);
      console.log("CHECK", tag, theme, lang, "open", l, JSON.stringify(await frames(t)));
      const p = await at(); if (has) ok(`${theme} ${lang} opened ${l}`, p.off <= 1 && p.slab === slab && await a.ev(`document.querySelector(".look-tool.on").dataset.focus`) === `look-${l}`, JSON.stringify(p));
      await a.shot(`out/${tag}-${theme}-${lang}-${l}.jpg`);
    }
  } catch (e) { bad++; console.log("CHECK", tag, "FAIL", theme, lang, String(e).slice(0, 300)); }
  await a.close();
}
// Two copies of one list: a search by the whole name finds the channel once; the base finds it twice.
try {
  const a = await open({ dist, seed: seed(TV.url, { liveOpensIn: "list" }) + `;if(!sessionStorage.z){sessionStorage.z=1;localStorage.setItem("skmate.playlists.v1",JSON.stringify({list:[{id:"1",name:"A",url:"${TV.url}"},{id:"2",name:"B",url:"${TV.url}?2"}],activeId:"*all"}))}` });
  await sleep(8000); await a.send("Emulation.setFocusEmulationEnabled", { enabled: true });
  const typed = await a.ev(`(()=>{const i=document.querySelector("input");if(!i)return document.activeElement.outerHTML.slice(0,200);i.focus();Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,"value").set.call(i,"Канал 577");i.dispatchEvent(new Event("input",{bubbles:true}));return "typed"})()`);
  await sleep(3000); const n = await a.ev(`(()=>{const o=[];document.querySelectorAll('[data-focus^="ch-"]').forEach((e)=>{if(/Канал 577/.test(e.textContent))o.push(1)});return o.length})()`);
  await a.shot(`out/${tag}-copies.jpg`); console.log("CHECK", tag, typed); ok("two copies of one list", tag === "base" ? n === 2 : n === 1, `Канал 577 found ${n}`); await a.close();
} catch (e) { bad++; console.log("CHECK", tag, "FAIL copies", String(e).slice(0, 200)); }
TV.close(); process.exit(bad ? 1 : 0);
