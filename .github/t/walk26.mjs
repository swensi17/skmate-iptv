// node .github/t/walk26.mjs <builds dir> <tag> <part>
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [root, tag, part] = process.argv.slice(2); fs.mkdirSync("out", { recursive: true });
const P = 8791 + parseInt(process.env.PART || "0"), L = `http://127.0.0.1:${P}`;
const say = (n, v) => console.log("CHECK", tag, n, JSON.stringify(v));
const step = async (n, f) => { try { say(n, await f()); } catch (e) { say(n, "ERR " + String(e).slice(0, 300)); } };
const wait = async (a, js, ms = 20000) => { for (let t = 0; t < ms; t += 100) { if (await a.ev(js)) return true; await sleep(100); } return false; };
const ready = async (a) => { await wait(a, `!!document.querySelector(".lrow")`, 30000); await sleep(2500); if (!(await a.ev(`!!document.activeElement.closest(".lrow,.vrow")`))) await a.ev(`document.querySelector(".lrow,.vrow button")?.focus()`); };
const NAV = `JSON.stringify([...document.querySelectorAll('.tb-rail [data-focus^="nav-"]')].map(e=>e.dataset.focus.slice(4)))`;
const nav = async (a) => JSON.parse(await a.ev(NAV));
const STATE = `JSON.stringify((()=>{const el=document.activeElement;let b=el;while(b&&!(b.scrollHeight>b.clientHeight+4&&/auto|scroll/.test(getComputedStyle(b).overflowY)))b=b.parentElement;if(!b||!el.dataset.focus)return {id:el.dataset.focus||""};
const R=b.getBoundingClientRect(),rows=[...b.querySelectorAll('[data-focus],.caption,.set-editor-title')].map(e=>e.getBoundingClientRect()).filter(r=>r.height>0);const cut=rows.filter(r=>r.top<R.top-2&&r.bottom>R.top+2);const whole=rows.filter(r=>r.top>=R.top-2);
const m=el.getBoundingClientRect();return {id:el.dataset.focus,cut:cut.length,hole:whole.length?Math.round(Math.min(...whole.map(r=>r.top))-R.top):-1,inView:m.top>=R.top-2&&m.bottom<=R.bottom+2,st:Math.round(b.scrollTop)}})())`;
const openSettings = async (a) => { for (let i = 0; i < 6 && !(await a.ev(`!!document.querySelector('[data-focus="sheet-app"]')`)); i++) { await a.ev(`document.querySelector('.tb-rail [data-focus="nav-settings"]')?.click()`); await sleep(900); } };
const films = "#EXTM3U\n" + [["Первый канал", "Эфирные"], ["Дом Кино HD", "Кино"], ["Блиндаж (2024)", "Фильмы"], ["Иваново детство (1962)", "Фильмы"], ["Друзья 1 сезон 1 серия", "Сериалы"], ["Друзья 1 сезон 2 серия", "Сериалы"]].map(([n, g], i) => `#EXTINF:-1 group-title="${g}",${n}\n${L}/live/${i}`).join("\n");
const plain = "#EXTM3U\n" + Array.from({ length: 40 }, (_, i) => `#EXTINF:-1 group-title="Эфирные",Канал ${i}\n${L}/live/${i}`).join("\n");
const old = part === "old", dist = `${root}/${old ? "dist-old" : "dist"}`, ua = old ? "tizen24" : "webos7";
const kindSeed = (k) => `{const p=JSON.parse(localStorage.getItem("skmate.playlists.v1"));p.list[0].kind="${k}";localStorage.setItem("skmate.playlists.v1",JSON.stringify(p));}`;

if (part === "settings" || old) await step("settings-scroll", async () => {
  const a = await lab({ dist, ua, channels: 60, guideChannels: 5 }); const r = {}, bad = [];
  try { await ready(a); await openSettings(a);
    const ids = JSON.parse(await a.ev(`JSON.stringify([...document.querySelectorAll('[data-focus^="sheet-"]')].map(e=>e.dataset.focus))`)).filter((x) => !/exit|switch|about|terms|playlists/.test(x)); r.pages = ids.length;
    let steps = 0, cut = 0, out = 0; const holes = new Set();
    for (const id of old ? ids.slice(0, 5) : ids) {
      await a.ev(`document.querySelector('[data-focus="${id}"]')?.focus();document.querySelector('[data-focus="${id}"]')?.click()`); await sleep(700);
      let last = ""; for (const dir of ["ArrowDown", "ArrowUp"]) { for (let i = 0; i < 40; i++) { await a.key(dir); await sleep(90); const s = JSON.parse(await a.ev(STATE)); if (s.id === last) break; last = s.id; if (s.cut === undefined) continue; steps++; holes.add(s.hole); if (s.cut) { cut++; if (bad.length < 6) bad.push([id, dir, s]); } if (!s.inView) { out++; if (bad.length < 9) bad.push([id, dir, s]); } } if (dir === "ArrowDown") await a.shot(`out/${tag}-${part}-${id}.jpg`); }
      await a.press("Escape", 500);
    }
    return { ...r, steps, cut, outOfView: out, holes: [...holes].sort((x, y) => x - y), bad, errors: a.errors.slice(0, 2) };
  } finally { await a.close(); } });
if (part === "lists" || old) {
  await step("films-auto", async () => { const a = await lab({ dist, ua, playlist: films, guide: false }); try { await ready(a); await sleep(1500); const r = { nav: await nav(a), all: await a.ev(`document.body.innerText.includes("Блиндаж")`) };
    await a.ev(`document.querySelector('[data-focus="nav-movies"]')?.click()`); await sleep(2500); r.movies = await a.ev(`["Блиндаж","Иваново детство","Дом Кино"].filter(x=>document.body.innerText.includes(x)).join()`); await a.shot(`out/${tag}-${part}-movies.jpg`);
    await a.ev(`document.querySelector('[data-focus="nav-series"]')?.click()`); await sleep(2500); r.series = await a.ev(`["Друзья"].filter(x=>document.body.innerText.includes(x)).join()`); r.errors = a.errors.slice(0, 2); return r; } finally { await a.close(); } });
  await step("kind-movies", async () => { const a = await lab({ dist, ua, playlist: plain, guide: false, seed: kindSeed("movies") }); try { await sleep(6000); const r = { nav: await nav(a) }; await a.ev(`document.querySelector('[data-focus="nav-movies"]')?.click()`); await sleep(2500); r.has = await a.ev(`document.body.innerText.includes("Канал 1")`); await a.shot(`out/${tag}-${part}-kind.jpg`); r.errors = a.errors.slice(0, 2); return r; } finally { await a.close(); } });
  await step("empty-sections", async () => { const r = {}; for (const always of [false, true]) { const a = await lab({ dist, ua, playlist: plain, guide: false, set: { emptySections: always } }); try { await ready(a); r[always] = await nav(a); await a.shot(`out/${tag}-${part}-nav-${always}.jpg`); } finally { await a.close(); } } return r; });
}
const PLAYER = `!!document.querySelector(".player")`, PANEL = `(()=>{const p=document.querySelector(".tp");return p?(p.innerText||"").replace(/\\s+/g," ").slice(0,90):""})()`;
const toPlayer = async (a) => { for (let i = 0; i < 4 && !(await a.ev(PLAYER)); i++) await a.press("Enter", 2500); await sleep(5500); return a.ev(PLAYER); };
if (part === "keys" || old) for (const act of ["sa_settings_live_key_action_history", "allChannels", "sa_settings_live_key_action_archive", "sa_settings_live_key_action_describe"].slice(0, old ? 2 : 4)) for (const k of ["ok", "right"]) await step(`key ${k}=${act}`, async () => { const a = await lab({ dist, ua, channels: 60, set: { liveKeys: { [k]: act } } }); try { await ready(a); const r = { player: await toPlayer(a) }; await a.press(k === "ok" ? "Enter" : "ArrowRight", 2000); r.panel = await a.ev(PANEL); r.text = r.panel ? undefined : (await a.ev(`document.querySelector(".player").innerText`)).replace(/\s+/g, " ").slice(0, 90); await a.shot(`out/${tag}-${part}-${k}-${act}.jpg`); r.errors = a.errors.slice(0, 2); return r; } finally { await a.close(); } });
if (part === "exit" || old) {
  const HIDE = (h) => `(()=>{Object.defineProperty(document,"hidden",{configurable:true,get:()=>${h}});Object.defineProperty(document,"visibilityState",{configurable:true,get:()=>${h ? '"hidden"' : '"visible"'}});document.dispatchEvent(new Event("visibilitychange"));const v=document.querySelector(".player video");return v?!!(v.getAttribute("src")||v.currentSrc&&v.networkState===2):null})()`;
  await step("home", async () => { const a = await lab({ dist, ua, channels: 20 }); try { await ready(a); const r = { player: await toPlayer(a) }; r.streamRightAfterHide = await a.ev(HIDE(true)); await sleep(600); r.after600ms = await a.ev(`!!document.querySelector(".player video")?.getAttribute("src")`); const n = a.n.live.length; await sleep(6000); r.newRequestsHidden = a.n.live.length - n; await a.ev(HIDE(false)); await sleep(4000); r.backPlays = await a.ev(`(()=>{const v=document.querySelector(".player video");return v?v.currentTime>0&&!v.paused:null})()`); r.errors = a.errors.slice(0, 2); return r; } finally { await a.close(); } });
  await step("exit-key", async () => { const seed = `window.__said=[];window.tizen={application:{getCurrentApplication:()=>({exit(){const v=document.querySelector(".player video");window.__said.push(v?!!v.getAttribute("src"):"none")}})},tvinputdevice:{registerKey(k){if(k==="Exit")window.__reg=1}}};`;
    const a = await lab({ dist, ua: old ? "tizen24" : "tizen4", channels: 20, seed }); const hit = () => a.ev(`(()=>{const e=new Event("keydown",{bubbles:true,cancelable:true});Object.defineProperty(e,"keyCode",{value:10182});document.activeElement.dispatchEvent(e)})()`);
    try { await ready(a); const r = { registered: await a.ev(`!!window.__reg`) }; await openSettings(a); await a.ev(`document.querySelector('[data-focus="sheet-app"]').click()`); await sleep(700); await hit(); await sleep(900); r.settingsOpen = await a.ev(`!!document.querySelector('[data-focus="sheet-app"],[data-focus="app_startup"]')`); r.exits = await a.ev(`window.__said.length`); await ready(a); r.player = await toPlayer(a); await hit(); await sleep(300); r.streamAtExit = await a.ev(`JSON.stringify(window.__said)`); return r; } finally { await a.close(); } });
}
if (part === "lists") await step("rollback", async () => { const a = await lab({ dist, ua, playlist: plain, guide: false, net: true, seed: `window.__skmateShell={OLD:false};window.__SKMATE_EMBEDDED__={build:1,version:"2.9.17"};` }); try { await ready(a); await openSettings(a); await a.ev(`document.querySelector('[data-focus="sheet-app"]').click()`); await sleep(700); const has = await a.ev(`(()=>{const e=document.querySelector('[data-focus="update_back"]');if(e){e.focus();e.click()}return !!e})()`); await sleep(5000); await a.shot(`out/${tag}-rollback.jpg`); return { has, text: (await a.ev(`document.querySelector(".set-editor")?.innerText??""`)).replace(/\s+/g, " ").slice(0, 200), errors: a.errors.slice(0, 2) }; } finally { await a.close(); } });
process.exit(0);
