// flick.mjs <dist> <tag> <ua> <cpu> <engine>: what each drawn frame shows while the picture goes list <-> full screen <-> panel
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [D, tag, ua, cpu, engine] = process.argv.slice(2); const av = engine === "avplay";
const OUT = `out/${tag}-${ua}-${engine}`; fs.mkdirSync(OUT, { recursive: true });
const stub = av ? `(()=>{let st="NONE",t0=0,L={};const A={log:[],rect:null};window.__av=A;const say=(s)=>A.log.push([Math.round(performance.now()),s]);
window.webapis={avplay:{open(u){say("open "+u.slice(-8));st="IDLE"},close(){if(st!=="NONE")say("close");st="NONE";A.rect=null},stop(){},play(){st="PLAYING";t0=performance.now()},pause(){st="PAUSED"},getCurrentTime(){return st==="PLAYING"?performance.now()-t0:0},getDuration(){return 0},prepareAsync(ok){setTimeout(()=>{st="READY";ok()},700)},setListener(l){L=l},setDisplayRect(x,y,w,h){A.rect=[x,y,w,h];say("rect "+[x,y,w,h])},setDisplayMethod(){},getTotalTrackInfo(){return[{type:"VIDEO",index:0,extra_info:"{}"},{type:"AUDIO",index:1,extra_info:"{}"}]},getCurrentStreamInfo(){return[{type:"VIDEO",index:0,extra_info:'{"Width":"1920","Height":"1080"}'},{type:"AUDIO",index:1,extra_info:"{}"}]},setSelectTrack(){},getState(){return st},setStreamingProperty(){},setBufferingParam(){}}}})();` : "";
const watch = `(()=>{const T=[];window.__T=T;window.__L=0;document.addEventListener("loadstart",()=>{window.__L++},true);const op=(e)=>{let o=1;for(;e&&e.nodeType===1;e=e.parentElement){const s=getComputedStyle(e);if(s.display==="none"||s.visibility==="hidden")return 0;o*=+s.opacity}return o};
const near=(a,b)=>a&&b&&a.every((x,i)=>Math.abs(x-b[i])<=3);
const hole=()=>{const S=[...document.body.children].filter(d=>d.getAttribute("aria-hidden")==="true"&&/z-index: -1/.test(d.getAttribute("style")||"")&&d.tagName==="DIV");if(S.length!==4)return null;S.reverse();const r=S.map(d=>d.getBoundingClientRect());return[Math.round(r[2].right),Math.round(r[0].bottom),Math.round(r[3].left-r[2].right),Math.round(r[1].top-r[0].bottom)]};
let lastT=-1;const look=()=>{requestAnimationFrame(look);if(!document.body)return;const h=document.documentElement,tz=h.dataset.platform==="tizen",on=h.classList.contains("video-on");
let pic=null;if(${av}){const a=window.__av;pic=a&&a.rect&&webapis.avplay.getState()==="PLAYING"?a.rect:null}else for(const v of document.querySelectorAll("video")){const r=v.getBoundingClientRect();if(r.width<2||v.readyState<2||v.paused||!v.videoWidth||op(v)<.5)continue;pic=[r.left,r.top,r.width,r.height].map(Math.round);break}
const ho=hole(),open=!tz||(on&&(ho?near(ho,pic):true));
const row=document.querySelector('[data-focus^="ch-"]'),pn=document.querySelector('.tp:not(.out) [data-focus^="pc-"]');const list=row?op(row)>.5:false,panel=pn?op(pn)>.5:false;
const cover=document.querySelector(".pv-cover:not(.off)");const full=pic&&pic[2]>1800;
const s=!pic?(list?"список, окно пусто":panel?"панель, окно пусто":"ЧЕРНО"):!open?(full?"ЧЕРНО (страница закрыта)":list||panel?"список, окно закрыто или сдвинуто":"ЧЕРНО (окно закрыто)"):full?(cover?"ЧЕРНО (крышка)":"полный экран"):list?"список и картинка":panel?"панель и картинка":"МАЛЕНЬКАЯ НА ЧЁРНОМ";
const l=T[T.length-1];if(l&&l.s===s){l.to=performance.now();l.n++}else T.push({s,at:performance.now(),to:performance.now(),n:1})};requestAnimationFrame(look)})();`;
const a = await lab({ dist: D, ua, cpu: +cpu, channels: 300, delay: 700, set: { panelDwell: false, preview: true, previewAudio: av, ...(av ? { engine: "avplay" } : {}) }, seed: stub + watch });
let bad = 0, shots = 0; const seen = [];

const snap = async (n) => a.shot(`${OUT}/${n}.jpg`);
// The bar over the picture goes first: Back would only hide it.
const bare = async () => { for (let i = 0; i < 4 && await a.ev(`!!document.querySelector(".player .tb-hud:not(.out)")`); i++) { await a.key("Escape"); await sleep(900); } };
const step = async (name, act, wait, ok) => {
  await a.ev("__T.length=0;__L=0"); const at = Date.now(), live = a.n.live.length; const t0 = await a.ev("performance.now()"); await act(); await sleep(wait);
  const T = await a.ev("JSON.stringify(__T.map(x=>[x.s,Math.round(x.at),Math.round(x.to),x.n]))").then(JSON.parse);
  const opened = av ? await a.ev(`JSON.stringify(__av.log.filter(x=>x[0]>${t0}&&/open|close/.test(x[1])).map(x=>x[1]))`) : await a.ev("__L");
  const time = {}; T.forEach(([s, f, , ], i) => { time[s] = (time[s] ?? 0) + ((T[i + 1]?.[1] ?? f) - f); });
  const black = T.reduce((s, x, i) => s + (/ЧЕРНО|МАЛЕН|пусто|закрыто/.test(x[0]) ? (T[i + 1]?.[1] ?? x[2]) - x[1] : 0), 0);
  const again = av ? opened !== "[]" : opened > 0; const good = !ok || (black <= 40 && !again); if (!good) bad++;
  console.log("CHECK", ok ? (good ? "да " : "НЕТ") : "   ", tag, ua, engine, name, `плохих мс ${black}, открыто заново ${opened}`, "|", T.map(([s, f]) => `${f - Math.round(t0)}:${s}`).join(" > "));
  if (ok && !good) console.log("CHECK     окно", await a.ev(`JSON.stringify([document.documentElement.className,[...document.querySelectorAll("video,object")].map(v=>{const r=v.getBoundingClientRect();return[v.tagName,r.left,r.top,r.width,r.height,v.readyState,v.paused,v.getAttribute("data-plane")]})])`));
  await snap(`${++shots}-${name.replace(/\W+/g, "_") || shots}`);
};
await sleep(3000); await a.press("ArrowDown"); await a.press("ArrowDown");
await step("ok: канал в окно", () => a.key("Enter"), 5000, false);
await step("ok: из окна на весь экран", () => a.key("Enter"), 4000, true);
await bare(); await step("назад: в список", () => a.key("Escape"), 4000, true);
await step("ok: снова на весь экран", () => a.key("Enter"), 4000, true);
await bare(); await step("панель каналов", () => a.key("ArrowLeft"), 3000, true); console.log("CHECK focus", await a.focus());
await step("панель закрыта", () => a.key("Escape"), 3000, true);
await bare(); await step("назад: в список ещё раз", () => a.key("Escape"), 4000, true); console.log("CHECK focus", await a.focus());
await step("другой канал в окно", async () => { await a.press("ArrowDown"); await a.key("Enter"); }, 5000, false);
console.log("CHECK звук", await a.ev(`JSON.stringify([...document.querySelectorAll("video")].map(v=>[v.muted,v.paused,Math.round(v.currentTime)]))`), "ошибки", a.errors.slice(0, 3));
await a.close(); console.log("CHECK ИТОГ", tag, ua, engine, "плохо", bad); process.exit(bad ? 1 : 0);
