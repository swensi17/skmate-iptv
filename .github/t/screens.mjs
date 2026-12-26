import fs from "node:fs"; import http from "node:http"; import { open, sleep } from "./cdp.mjs";
const OUT = "out/"; fs.mkdirSync(OUT, { recursive: true });
const N = ["Первый канал", "Россия 1 HD", "Большой познавательный телеканал о путешествиях и природе Ultra HD", "ТНТ4 HD"];
const be = http.createServer((q, s) => { s.writeHead(q.url.startsWith("/pl") ? 200 : 404, { "Access-Control-Allow-Origin": "*" }); s.end(q.url.startsWith("/pl") ? "#EXTM3U\n" + Array.from({ length: 60 }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="${i < 40 ? "Общие" : "Спорт"}",${N[i % 4]} ${i}\nhttp://127.0.0.1:${be.address().port}/live/${i}.m3u8`).join("\n") : ""); });
await new Promise((r) => be.listen(0, "127.0.0.1", r));
const seedOf = (lang, extra = "") => `if(!localStorage.getItem("skmate.playlists.v1")){const S=(k,v)=>localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v));${extra}
S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"http://127.0.0.1:${be.address().port}/pl.m3u"}],activeId:"1"});S("skmate.settings.v1",{language:"${lang}",theme:"dark",epgShared:false,weatherOn:false,updateOnStart:false,metadataOn:false});S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});}`;
const CUT = `JSON.stringify([...document.querySelectorAll("button,span,div,b,p")].filter(e=>e.childElementCount===0&&e.innerText&&e.clientWidth>0&&(e.scrollWidth>e.clientWidth+1)&&getComputedStyle(e).overflowX!=="visible").map(e=>e.innerText.slice(0,60)))`;
let bad = 0; const dead = ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"];
async function run(name, dist, lang, extra, deep) {
  const a = await open({ dist, seed: seedOf(lang, extra), args: dead });
  try {
    await sleep(6000); await a.shot(OUT + name + "-live.jpg"); const text = (await a.ev("document.body.innerText")).replace(/\s+/g, " ");
    const ver = await a.ev(`(window.__SKMATE_EMBEDDED__||{}).version+" old="+((window.__skmateShell||{}).OLD)`);
    console.log("##", name, ver, text.length, text.slice(0, 120)); if (text.length < 80) bad++;
    for (let i = 0; i < 5 && !(await a.ev(`!!document.activeElement.closest(".tb-rail")`)); i++) { await a.key("ArrowLeft"); await sleep(500); }
    for (let i = 0; i < 16 && !/settings/.test(await a.ev(`document.activeElement.getAttribute("data-focus")||""`)); i++) { await a.key("ArrowDown"); await sleep(150); }
    console.log("  rail", await a.ev(`document.activeElement.getAttribute("data-focus")`)); await a.shot(OUT + name + "-rail.jpg");
    await a.key("Enter"); await sleep(1500); const all = new Set();
    for (let i = 0; i < (deep ? 18 : 2); i++) { for (const t of JSON.parse(await a.ev(CUT))) all.add(t); if (i % 5 === 0) await a.shot(OUT + name + "-set" + i + ".jpg"); await a.key("ArrowDown"); await sleep(400); }
    console.log("  cut", [...all].join(" | "), "errors", a.errors.length, a.errors.slice(0, 2)); if (a.errors.length) bad++;
  } finally { await a.close(); }
}
await run("tizen", "pk/wgt", "ru", "", 0); await run("webos", "web/release/webos", "ru", "", 0); await run("old", "pk/wgt", "ru", `S("skmate.shell.old","1");`, 0);
for (const l of ["ru", "de", "ar", "eu", "ml", "nl"]) await run(l, "pk/wgt", l, "", 1);
be.close(); console.log("bad", bad); process.exit(bad ? 1 : 0);
