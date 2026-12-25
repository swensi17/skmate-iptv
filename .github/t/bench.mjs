import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
fs.mkdirSync("out", { recursive: true });
const V = ["v18", "v19", "new"], med = (a) => { const b = [...a].sort((x, y) => x - y); return b.length ? Math.round(b[b.length >> 1]) : null; };
const metrics = async (a) => Object.fromEntries((await a.send("Performance.getMetrics")).metrics.map((m) => [m.name, m.value]));
const PICK = ["ScriptDuration", "RecalcStyleDuration", "LayoutDuration", "TaskDuration"];
const wait = async (a, js, ms = 15000) => { for (let t = 0; t < ms; t += 100) { if (await a.ev(js)) return true; await sleep(100); } return false; };
const PLAYER = `!!document.querySelector(".player")`;
async function toPlayer(a) { await wait(a, `!!document.querySelector('[data-focus^="ch-"],.st-row')`, 30000); await sleep(4000); for (let i = 0; i < 4; i++) await a.press("ArrowDown", 300); await sleep(1500);
  for (let i = 0; i < 4 && !(await a.ev(PLAYER)); i++) await a.press("Enter", 2500); const ok = await a.ev(PLAYER); await sleep(6000); return ok; }
const res = {};
async function panel(v, dist, tag, cpu) {
  const a = await lab({ dist, ua: "tizen4", cpu, channels: 3000 });
  try {
    await a.send("Performance.enable"); const ok = await toPlayer(a); if (!ok) console.log("no player", v, await a.focus());
    await a.ev(`window.__p=null;addEventListener("keydown",(e)=>{const t0=e.timeStamp;const f=()=>{document.querySelector(".tp .tp-row")?requestAnimationFrame(()=>setTimeout(()=>{window.__p=performance.now()-t0},0)):performance.now()-t0<8000&&requestAnimationFrame(f)};if(window.__arm){window.__arm=0;requestAnimationFrame(f)}},true)`);
    for (let i = 0; i < 6; i++) {
      await wait(a, `!document.querySelector(".tp")`, 5000); await sleep(1200); await a.ev(`window.__p=null;window.__arm=1`); const m0 = await metrics(a); await a.key("ArrowLeft"); await wait(a, `window.__p!==null`, 9000); await sleep(1500); const m1 = await metrics(a); const ms = await a.ev("window.__p");
      const s0 = await metrics(a); for (let k = 0; k < 4; k++) await a.press("ArrowDown", 700); const s1 = await metrics(a);
      const r = (res[`${tag} ${v}`] ??= { open: [], first: [], step: [], ...Object.fromEntries(PICK.map((k) => [k, []])) });
      (i ? r.open : r.first).push(ms ?? NaN); if (i) { for (const k of PICK) r[k].push((m1[k] - m0[k]) * 1000); r.step.push(((s1.TaskDuration - s0.TaskDuration) * 1000) / 4); }
      if (i === 5) await a.shot(`out/panel-${tag}-${v}.jpg`); await a.key("Escape"); await sleep(900);
    }
    if (a.errors.length) console.log("errors", v, a.errors.slice(0, 2));
  } finally { await a.close(); }
}
for (let r = 0; r < 3; r++) for (const v of V) { await panel(v, `../${v}/dist`, "main", 6); await panel(v, `../${v}/dist-old`, "old", 6); }
for (const [k, r] of Object.entries(res)) console.log("PANEL", k, Object.entries(r).map(([n, x]) => `${n}=${med(x)}`).join(" "), "all", r.open.map(Math.round).join(","));
// B. The mini window after the player.
for (const v of ["v19", "new"]) { const a = await lab({ dist: `../${v}/dist`, ua: "tizen4", cpu: 4 }); try { await toPlayer(a); const at = await a.ev(`(document.querySelector(".pv-name,.tb-name")||{}).innerText||""`);
  await a.press("Escape", 700); for (let i = 0; i < 4 && (await a.ev(PLAYER)); i++) await a.press("Escape", 700);
  for (const ms of [300, 1500, 2500, 3000]) { await sleep(ms); console.log("MINI", v, "+" + ms, at, await a.ev(`JSON.stringify((()=>{const c=document.querySelector(".hp-card"),l=document.querySelector(".hp-logo"),x=document.querySelector("video");const g=(e)=>e&&getComputedStyle(e);return {root:document.documentElement.className,plat:document.documentElement.dataset.platform,card:c&&c.className,bg:c&&g(c).backgroundColor,logo:l?g(l).visibility+"/"+g(l).opacity+"/"+g(l).display:null,video:x?x.readyState+":"+x.videoWidth:null,focus:(document.activeElement.innerText||"").slice(0,30)}})())`)); }
  await a.shot(`out/mini-${v}.jpg`); } finally { await a.close(); } }
// C. Winding inside a recording: the last press to the picture there.
for (let r = 0; r < 3; r++) for (const v of ["v19", "new"]) { const a = await lab({ dist: `../${v}/dist`, ua: "webos7", cpu: 4, set: { liveKeys: { left: "sa_settings_live_key_action_rewind", right: "sa_settings_live_key_action_forward" } } });
  try { await toPlayer(a); for (let i = 0; i < 14; i++) await a.press("ArrowLeft", 120); await sleep(7000); await a.press("Escape", 800);
    const st = () => a.ev(`JSON.stringify([...document.querySelectorAll("video")].map(x=>[Math.round(x.currentTime),Math.round(x.duration),x.readyState,x.src.slice(-60)]))`); console.log("SEEK", v, "before", await st(), await a.ev(PLAYER));
    await a.ev(`window.__s=[];document.addEventListener("playing",()=>__s.push(["playing",performance.now()]),true);document.addEventListener("seeked",()=>__s.push(["seeked",performance.now()]),true)`);
    for (let k = 0; k < 3; k++) { await a.ev(`__s.length=0`); const n0 = a.n.live.length; await a.press("ArrowRight", 120); await a.press("ArrowRight", 0); const t0 = await a.ev("performance.now()"); await sleep(6000); const s = JSON.parse(await a.ev("JSON.stringify(__s)")); console.log("SEEK", v, r, k, "ms", s.length ? Math.round(s[0][1] - t0) : null, s.map((x) => x[0]).join(","), "requests", a.n.live.length - n0, await st()); await a.press("Escape", 700); }
    if (r === 0) await a.shot(`out/seek-${v}.jpg`); } finally { await a.close(); } }
// D. What the app itself adds before the first frame (Tizen 2.4, the light build): OK or a zap to the request for the stream.
for (const v of ["v19", "new"]) { const a = await lab({ dist: `../${v}/dist-old`, ua: "tizen24", cpu: 6, delay: 0 }); try { await wait(a, `!!document.querySelector(".st-row")`, 30000); await sleep(6000);
  await a.ev(`window.__s=[];for(const n of ["loadstart","loadedmetadata","loadeddata","playing"])document.addEventListener(n,(e)=>__s.push(n+"@"+Date.now()),true)`);
  const go = async (k, name) => { await a.ev("__s.length=0"); const n0 = a.n.live.length, t0 = Date.now(); await a.key(k); await sleep(5000); console.log("FIRST", v, name, "requests", a.n.live.slice(n0).map((x) => x[0] - t0 + ":" + x[1].slice(-22)).join(" "), "|", (await a.ev("__s.join(' ')")).split(" ").filter(Boolean).map((x) => { const [n, t] = x.split("@"); return n + ":" + (t - t0); }).join(" ")); };
  for (let i = 0; i < 3; i++) await a.press("ArrowDown", 300); await go("Enter", "ok1"); if (!(await a.ev(PLAYER))) await go("Enter", "ok2"); for (let i = 0; i < 4; i++) await go("ArrowUp", "zap" + i); } finally { await a.close(); } }
process.exit(0);
