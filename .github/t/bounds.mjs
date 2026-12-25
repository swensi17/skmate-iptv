// Walks every screen at every size and reports text lines, rows and pictures cut by an edge. BOUNDS n
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs"; fs.mkdirSync("out", { recursive: true });
const DIST = process.env.DIST || "../new/dist", OLD = process.env.OLD || "../new/dist-old";
export const AUDIT = `(()=>{const st=document.createElement("style");st.textContent="*{pointer-events:auto!important}.edge-cut,.sr-only,[aria-hidden=true]{pointer-events:none!important}";document.head.appendChild(st);const k0=innerWidth>1000?innerWidth/1728:1,out=[],vw=innerWidth,vh=innerHeight,seen=new Set();
const cs=new Map(),S=(e)=>{let s=cs.get(e);if(!s){s=getComputedStyle(e);cs.set(e,s)}return s};
const vis=(e)=>{for(let x=e;x&&x!==document.documentElement;x=x.parentElement){const s=S(x);if(s.visibility==="hidden"&&x===e||s.display==="none"||+s.opacity<0.06)return false}return true};
const clip=(e)=>{let t=0,b=vh,l=0,r=vw,bb="screen",rb="screen",tb="screen",sx=false,ell=false;for(let x=e;x&&x!==document.body;x=x.parentElement){const s=S(x);const m=/inset\\(([-\\d.]+)px \\S+ ([-\\d.]+)px/.exec(s.clipPath||"");if(m){const q=x.getBoundingClientRect(),k=x.offsetHeight?q.height/x.offsetHeight:1;if(+m[1]>0)t=Math.max(t,q.top+m[1]*k);if(+m[2]>0)b=Math.min(b,q.bottom-m[2]*k)}if(s.position==="fixed")break;const oy=s.overflowY!=="visible",ox=s.overflowX!=="visible";if(!oy&&!ox)continue;const q=x.getBoundingClientRect(),k=x.offsetHeight?q.height/x.offsetHeight:1,kw=x.offsetWidth?q.width/x.offsetWidth:1;
 if(oy){const T=q.top+parseFloat(s.borderTopWidth)*k,B=q.bottom-parseFloat(s.borderBottomWidth)*k;if(T>t){t=T;tb=x.className||x.tagName}if(B<b){b=B;bb=x.className||x.tagName}}
 if(ox){if(s.textOverflow==="ellipsis")ell=true;if(/auto|scroll/.test(s.overflowX)&&x.scrollWidth>x.clientWidth+1)sx=true;const L=q.left,R=q.right;if(L>l)l=L;if(R<r){r=R;rb=x.className||x.tagName}}}return{t,b,l,r,bb,rb,tb,sx,ell}};
const name=(e)=>{const p=[];for(let x=e;x&&x!==document.body&&p.length<3;x=x.parentElement)if(typeof x.className==="string"&&x.className)p.push(x.className.split(" ").slice(0,2).join("."));return p.join("<")};
const add=(k,e,where,txt,by)=>{const key=k+"|"+name(e)+"|"+String(where).slice(0,40);if(seen.has(key))return;seen.add(key);out.push(key+"|"+by+"|"+txt.replace(/\\s+/g," ").trim().slice(0,40))};
const w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);let n;while(n=w.nextNode()){if(!n.data.trim())continue;const e=n.parentElement;if(e&&e.closest(".mq-run,.home-status-time,.hp-pick"))continue;if(!e||/SCRIPT|STYLE/.test(e.tagName)||!vis(e))continue;const r=document.createRange();r.selectNodeContents(n);const c=clip(e);
 for(const q of r.getClientRects()){if(q.width<2||q.height<4)continue;if(q.right<=c.l+1||q.left>=c.r-1)continue;const T=q.top+q.height*0.22,B=q.bottom-q.height*0.2,h=B-T;const v=Math.min(B,c.b)-Math.max(T,c.t);
  if(v>1&&v<h-1.2)add(B>c.b?"LOW":"TOP",e,B>c.b?c.bb:c.tb,n.data,Math.round(h-v)+"/"+Math.round(h));
  else if(v>1&&!c.ell&&!c.sx&&(q.right>c.r+2||q.left<c.l-2))add("SIDE",e,c.rb,n.data,Math.round(Math.max(q.right-c.r,c.l-q.left)));
  if(v>h-1.2&&q.left>=c.l-2&&q.right<=c.r+2){const x=q.left+q.width/2,y=(T+B)/2,o=document.elementFromPoint(x,y);if(o&&!o.closest(".vlist-top")&&!o.contains(e)&&!e.contains(o)&&!e.closest(".sr-only")){const m=o.closest("[data-modal],.st-menu-layer,.st-panel,.st-sheet,.st-dialog-layer,.player,.st-scrim");if(!m||m.contains(e))add("OVER",e,o.className||o.tagName,n.data,"")}}}}
for(const e of document.querySelectorAll("button,[data-focus],img,.logo-tile")){if(!vis(e))continue;const q=e.getBoundingClientRect();if(q.height<8||q.width<8)continue;const c=clip(e.parentElement);if(q.right<=c.l+1||q.left>=c.r-1||q.height>c.b-c.t)continue;const v=Math.min(q.bottom,c.b)-Math.max(q.top,c.t);if(v>3&&v<q.height-3)add(q.bottom>c.b?"BLOCK-LOW":"BLOCK-TOP",e,q.bottom>c.b?c.bb:c.tb,e.innerText||"",Math.round(q.height-v)+"/"+Math.round(q.height))}
for(const g of document.querySelectorAll("button svg,[data-focus] svg,.st-field svg")){if(!vis(g))continue;const b=g.closest("button,[data-focus],.st-field");const q=g.getBoundingClientRect();if(!b||q.width<10||q.width>70)continue;const B=b.getBoundingClientRect();if(q.left-B.left>B.width*0.3)continue;let t=1e9,l=-1e9,any=false;const w2=document.createTreeWalker(b,NodeFilter.SHOW_TEXT);let m;while(m=w2.nextNode()){if(!m.data.trim()||!vis(m.parentElement))continue;const r=document.createRange();r.selectNodeContents(m);const z=r.getBoundingClientRect();if(z.width<2||z.left<q.right-1||z.left>q.right+60)continue;any=true;t=Math.min(t,z.top);l=Math.max(l,z.bottom)}if(!any)continue;const off=Math.round(((q.top+q.bottom)/2-(t+l)/2)/k0*10)/10;if(Math.abs(off)>4)add("ICON",g.parentElement,"off",b.textContent,off)}
st.remove();return JSON.stringify(out)})()`;
const LONG = "Описание передачи, о чём она и кто в ней снимался: длинный рассказ на много строк, чтобы было видно, как он кончается внизу экрана. ".repeat(9);
const PORT = 8791 + parseInt(process.env.PART || "0");
const PL = `#EXTM3U url-tvg="http://127.0.0.1:${PORT}/g.xml"\n` + Array.from({ length: 300 }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 8}" catchup="shift" tvg-rec="3",Канал номер ${i} HD\nhttp://127.0.0.1:${PORT}/live/${i}`).join("\n") + "\n" + Array.from({ length: 60 }, (_, i) => `#EXTINF:-1 group-title="${i < 40 ? "Фильмы" : "Сериалы"}",${i < 40 ? `Очень длинное название фильма номер ${i} (2025)` : `Долгий сериал S0${1 + (i % 2)}E${10 + (i % 20)}`}\nhttp://127.0.0.1:${PORT}/${i < 40 ? "movie" : "series"}/${i}.mp4`).join("\n");
const SIZES = { fhd: [1920, 1080], hd: [1280, 720], low: [1024, 576], wide: [1280, 526], lie: [915, 412], up: [412, 915] };
const QUICK = process.env.QUICK;
const only = process.env.ONLY ? process.env.ONLY.split(",") : null;
const M = []; for (const s of Object.keys(SIZES)) M.push([s, "ru", 100, 100]);
for (const s of ["fhd", "wide", "lie", "up"]) { M.push([s, "de", 120, 100], [s, "ar", 140, 100], [s, "ml", 100, 100], [s, "ru", 140, 115]); }
M.push(["fhd", "ru", 100, 100, "old"], ["fhd", "ru", 140, 100, "old"], ["hd", "ml", 140, 100], ["low", "de", 140, 100]);
let total = 0; const all = new Map();
async function walk([size, lang, font, zoom, old], cols) {
  const [width, height] = SIZES[size], touch = size === "lie" || size === "up", tag = `${size}-${lang}-${font}-${zoom}${old ? "-old" : ""}${cols ? "-3col" : ""}`;
  if (only && !only.some((x) => tag.includes(x))) return;
  const a = await lab({ dist: old ? OLD : DIST, ua: touch || /^(wide|hd|low)$/.test(size) ? "browser" : old ? "tizen24" : "webos7", width, height, desc: LONG, playlist: PL, query: touch ? "?layout=compact" : "?layout=tv", set: { language: lang, fontSize: font, popupFontSize: font, uiScale: zoom, threeColumns: !!cols, preview: true, playerRecents: true, bigProgram: lang === "de" } });
  let found = 0;
  const look = async (where) => { await sleep(700); const f = await a.ev(`JSON.stringify([".lrow-name",".lrow-prog",".tp-row-name",".tp-row-prog"].map((q)=>{const e=document.querySelector(q);return e?q+" "+getComputedStyle(e).fontSize+"/"+getComputedStyle(e).fontWeight:""}).filter(Boolean))`); if (/^(live|p-tb-list)$/.test(where)) console.log("## FONT", tag, where, f); let r; try { r = JSON.parse(await a.ev(AUDIT)); } catch (e) { console.log("ERR", tag, where, String(e).slice(0, 200)); return; }
    if (r.length) { found += r.length; if (!fs.existsSync(`out/${tag}-${where}.jpg`)) await a.shot(`out/${tag}-${where}.jpg`); } else if (/^(fhd|wide|up)-ru/.test(tag)) await a.shot(`out/${tag}-${where}.jpg`);
    for (const x of r) { const p = x.split("|"), k = p.slice(0, 3).join("|"); const o = all.get(k) ?? { n: 0, at: new Set(), ex: p.slice(3).join("|") }; o.n++; o.at.add(`${tag}:${where}`); all.set(k, o); } };
  const tap = (f, box = "") => a.ev(`(()=>{const e=document.querySelector('${box} [data-focus="${f}"]');if(!e)return false;e.focus();e.click();return true})()`);
  const down = async (n, k = "ArrowDown") => { for (let i = 0; i < n; i++) { await a.key(k); await sleep(90); } };
  const back = async (n = 1) => { for (let i = 0; i < n; i++) { await a.key("Escape"); await sleep(600); } };
  const home = async () => { for (let i = 0; i < 5 && (await a.ev(`!!document.querySelector(".player,[data-modal],.st-sheet")`)); i++) await back(); };
  try {
    for (let t = 0; t < 200 && !(await a.ev(`!!document.querySelector(".st-row,.lrow")`)); t++) await sleep(150); await sleep(5000); if (old) await a.ev(`(()=>{const s=document.createElement("style");s.textContent="button{align-items:flex-start!important}";document.head.appendChild(s)})()`);
    if (!(await a.ev(`!!document.activeElement.closest(".lrow,.vrow")`))) await a.ev(`document.querySelector(".lrow,.vrow button")?.focus()`);
    if (!QUICK) {
    await look("live"); await down(3); await sleep(1500); await look("live3"); await down(9); await sleep(1500); await look("live12");
    if (!touch) { await a.press("ArrowRight", 1200); await look("side"); await down(3); await look("side3"); await a.press("ArrowRight", 700); await look("days"); await a.press("ArrowRight", 700); await look("card"); await down(3); await look("card3"); await back(); await a.press("ArrowLeft", 500); await a.press("ArrowLeft", 500); await a.press("ArrowLeft", 900); await look("cats"); await down(6); await look("cats6"); await home(); }
    await a.ev(`document.querySelector(".lrow,.vrow button")?.focus()`); await sleep(300);
    await a.key("Enter", 900); await sleep(900); await look("menu"); await down(7); await look("menu7"); await back(); await home();
    for (const s of ["guide", "search", "movies", "series", "sport"]) { if (!(await tap("nav-" + s, ".tb-rail"))) continue; await sleep(2500); await look(s); await down(4); await look(s + "4"); await home(); }
    if (await tap("nav-profile", ".tb-rail")) { await sleep(1200); await look("profile"); await back(); }
    await tap("nav-settings", ".tb-rail"); await sleep(1500); await look("set"); await down(8); await look("set8");
    const ids = JSON.parse(await a.ev(`JSON.stringify([...document.querySelectorAll('.st-sheet [data-focus],.set [data-focus],.set-list [data-focus]')].map(e=>e.dataset.focus).filter(x=>!/^set-(nav|search)/.test(x)))`));
    for (const id of ids) { if (!(await tap(id))) continue; await sleep(800); await look("s-" + id); let prev = ""; for (let i = 0; i < 9; i++) { await down(5); const f = await a.ev(`document.activeElement.dataset.focus||""`); if (f === prev) break; prev = f; await look(`s-${id}-${i}`); }
      await back(); if (!(await a.ev(`!!document.querySelector('[data-focus="${id}"]')`))) { await home(); await tap("nav-settings", ".tb-rail"); await sleep(1000); } }
    }
    await home(); await tap("nav-live", ".tb-rail"); await sleep(1500);
    await a.ev(`document.querySelector(".lrow,.vrow button")?.focus()`); for (let i = 0; i < 3 && !(await a.ev(`!!document.querySelector(".player")`)); i++) { await a.key("Enter"); await sleep(2500); }
    if (await a.ev(`!!document.querySelector(".player")`)) { await sleep(5000); await a.press("ArrowLeft", 1800); await look("p-tb-list"); await down(6); await look("p-tb-list6"); await a.press("ArrowRight", 1200); await look("p-panel-guide"); await down(5); await look("p-panel-guide5"); await a.press("ArrowRight", 900); await look("p-panel-card"); for (let i = 0; i < 4 && (await a.ev(`!!document.querySelector(".tp")`)); i++) await back(); await a.press("ArrowUp", 700); await look("player"); await a.press("Enter", 900); await look("player-ok"); for (let i = 0; i < 12; i++) { const id = await a.ev(`(()=>{const l=[...document.querySelectorAll('.player [data-focus^="tb-"]')];const e=l[${i}];if(!e||/exit|close|pip/.test(e.dataset.focus))return "";e.focus();e.click();return e.dataset.focus})()`); if (!id) continue; await sleep(1000); await look("p-" + id); await down(4); await look("p-" + id + "4"); await back(); if (!(await a.ev(`!!document.querySelector(".player")`))) break; await a.press("ArrowUp", 500); await a.press("Enter", 500); } 
      for (let i = 0; i < 6 && (await a.ev(`!!document.querySelector(".player")`)); i++) await back(); }
    await sleep(4000); await look("after"); if (!touch) { await a.press("ArrowRight", 1200); await look("after-side"); await a.press("ArrowRight", 700); await a.press("ArrowRight", 900); await look("after-card"); for (const i of [1, 2, 3, 4]) { await down(2); await look("after-card" + i); } }
  } catch (e) { console.log("ERR", tag, String(e).slice(0, 300)); }
  total += found; console.log("DONE", tag, "found", found, "errors", a.errors.length, a.errors[0]?.slice(0, 200) ?? ""); await a.close();
}
const runs = []; for (const m of M) { runs.push([m]); if (/^(fhd|wide)$/.test(m[0]) && m[1] !== "ml" && !m[4]) runs.push([m, true]); }
const [part, parts] = (process.env.PART || "0/1").split("/").map(Number);
for (const [i, r] of runs.entries()) if (i % parts === part) await walk(...r);
for (const [k, o] of [...all].sort((x, y) => y[1].n - x[1].n)) console.log("CUT", o.n, k, "|", o.ex, "|", [...o.at].slice(0, 4).join(" "));
console.log("BOUNDS", total); process.exit(total ? 1 : 0);
