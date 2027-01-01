// node temy.mjs <сборка> <метка> <папка>: все темы по экранам; цвет каждого слова против его фона, сводка цветов для сравнения движков.
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [dist, tag, dir] = process.argv.slice(2); fs.mkdirSync(dir, { recursive: true });
const AUDIT = `(function(){var P=function(c){var m=/rgba?\\(([^)]*)\\)/.exec(c);if(!m)return null;var a=m[1].split(",").map(parseFloat);return [a[0],a[1],a[2],a.length>3?a[3]:1]};
var over=function(a,b){var k=a[3];return [a[0]*k+b[0]*(1-k),a[1]*k+b[1]*(1-k),a[2]*k+b[2]*(1-k),1]};var lum=function(c){var f=function(v){v/=255;return v<=.03928?v/12.92:Math.pow((v+.055)/1.055,2.4)};return .2126*f(c[0])+.7152*f(c[1])+.0722*f(c[2])};
var bad=[],map={},seen=0,all=document.querySelectorAll("#app *");for(var i=0;i<all.length;i++){var e=all[i],t="";for(var c=e.firstChild;c;c=c.nextSibling)if(c.nodeType===3)t+=c.nodeValue;t=t.replace(/\\s+/g," ").trim();if(!t||/^(STYLE|SCRIPT|OPTION)$/.test(e.tagName))continue;var r=e.getBoundingClientRect();if(!r.width||!r.height||r.left<0||r.top<0||r.right>innerWidth||r.bottom>innerHeight)continue;
var top=document.elementFromPoint((r.left+r.right)/2,(r.top+r.bottom)/2);if(!top||!(e.contains(top)||top.contains(e)))continue;
var layers=[],pic=false,o=1;for(var p=e;p&&p.nodeType===1;p=p.parentNode){var s=getComputedStyle(p),b=P(s.backgroundColor);o*=+s.opacity;if(s.backgroundImage!=="none")pic=true;if(b&&b[3]>0){layers.push(b);if(b[3]>=1)break}}if(o<.3)continue;var ink=P(getComputedStyle(e).color);if(!ink)continue;
var g=[0,0,0,1];for(var k=layers.length-1;k>=0;k--)g=over(layers[k],g);var w=over(ink,g),x=lum(w),y=lum(g),q=(Math.max(x,y)+.05)/(Math.min(x,y)+.05);seen++;var n=(typeof e.className==="string"&&e.className||e.tagName).split(" ").slice(0,2).join(".")+(e.parentNode&&typeof e.parentNode.className==="string"&&e.parentNode.className?"<"+e.parentNode.className.split(" ")[0]:"");var hex=function(c){return c.slice(0,3).map(function(v){return Math.round(v)}).join(",")};
map[n]=hex(w)+"|"+hex(g);if(q<2.2&&!pic)bad.push(n+" "+q.toFixed(1)+" "+t.slice(0,24))}
return JSON.stringify({seen:seen,bad:bad.filter(function(v,i){return bad.indexOf(v)===i}).slice(0,12),map:map})})()`;
let L, name = ""; const maps = {};
const until = async (js, ms = 30000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await L.ev(js)) return true; } catch {} await sleep(150); } return false; };
const has = (s) => `!!document.querySelector(${JSON.stringify(s)})`;
const look = async (what) => { await L.shot(`${dir}/${tag}-${name}-${what}.jpg`); try { const r = JSON.parse(await L.ev(AUDIT)); maps[`${name}-${what}`] = r.map; console.log(`==${r.bad.length ? "БЛЕДНО" : "ДА"} ${tag} ${name} ${what}: слов ${r.seen}${r.bad.length ? " " + JSON.stringify(r.bad) : ""}`); } catch (e) { console.log(`==СБОЙ ${tag} ${name} ${what}`, e.message.slice(0, 200)); } };
const focus = (s) => L.ev(`(function(){var e=document.querySelector(${JSON.stringify(s)});if(e)e.focus();return !!e})()`), click = (s) => L.ev(`(function(){var e=document.querySelector(${JSON.stringify(s)});if(e)e.click();return !!e})()`);
const ALL = [["тёмная", { theme: "dark" }], ["светлая", { theme: "light" }], ["чёрная", { theme: "black" }], ["полночь", { theme: "midnight" }], ["лиловая", { theme: "violet" }], ["лес", { theme: "forest" }], ["кофе", { theme: "coffee" }], ["светлая-зелёный", { theme: "light", accentHex: "#00A862" }], ["светлая-крупно", { theme: "light", fontSize: 130 }]];
for (const [nm, set] of ALL) { name = nm; try {
  L = await lab({ dist, N: 400, G: 200, port: 8951, cpu: 1, boot: 0, set: { preview: true, multiview: false, ...set }, early: `(function(){window.__errs=[];window.addEventListener("error",function(e){__errs.push(String(e.message))})})();` });
  if (!await until(has('[data-focus^="ch-"]'), 60000)) console.log(`==НЕ ДОЖДАЛИСЬ ${tag} ${name}`); await sleep(3000); await focus('[data-focus^="ch-"]'); await L.key("ArrowDown"); await look("список");
  await click('[data-focus="look-tiles"]'); await sleep(1200); await focus('.home-rows [data-focus^="ch-"]'); await sleep(400); await look("плитки");
  await click('[data-focus="look-columns"]'); await sleep(1500); await focus('.home-rows [data-focus^="ch-"]'); await L.key("ArrowRight", 800); await look("колонки");
  await click('[data-focus="look-grid"]'); await until(has(".gd-row")); await sleep(1200); await look("сетка");
  await click('[data-focus="look-list"]'); await sleep(900); await click('[data-focus="live-sort"]'); await sleep(700); await look("окно"); await L.key("Escape", 600);
  await focus('.home-rows [data-focus^="ch-"]'); await sleep(200); await L.key("ArrowLeft", 800); await look("категории"); await L.key("ArrowLeft", 800); await look("меню");
  const nav = await L.ev(`Array.prototype.map.call(document.querySelectorAll('[data-focus^="nav-"]'),function(e){return e.getAttribute("data-focus")}).join(",")`); if (nm === "тёмная") console.log("==МЕНЮ", nav);
  for (const id of nav.split(",").filter((x) => x && !/settings|live|home|profile|avatar/.test(x))) { await click(`[data-focus="${id}"]`); await sleep(2500); await look("раздел-" + id.slice(4)); }
  await click('[data-focus="nav-settings"]'); await sleep(1500); await look("настройки"); const sub = await L.ev(`Array.prototype.map.call(document.querySelectorAll('[data-focus^="sheet-"]'),function(e){return e.getAttribute("data-focus")}).join(",")`);
  for (const id of sub.split(",").filter(Boolean)) { await focus(`[data-focus="${id}"]`); await sleep(900); await look("настройки-" + id.slice(6)); }
  await focus('[data-focus="sheet-screen"]') || await focus('[data-focus^="sheet-"]'); await L.key("Enter", 900); await L.key("Enter", 900); await look("настройки-выбор");
  for (let i = 0; i < 7 && await L.ev(has(".st-sheet-layer")); i++) await L.key("Escape", 500);
  if (await L.ev(`!${has('.home-rows [data-focus^="ch-"]')}`)) { await click('[data-focus^="nav-live"],[data-focus^="nav-home"]'); await sleep(1500); }
  await focus('.home-rows [data-focus^="ch-"]'); await L.key("Enter", 2500); await L.key("Enter", 3000); await L.key("ArrowDown", 900); await look("плеер"); await L.key("Escape", 700); await L.key("ArrowLeft", 1500); await look("плеер-список"); await L.key("ArrowLeft", 900); await look("плеер-категории");
  await L.key("ArrowRight", 500); await L.key("ArrowRight", 900); await look("плеер-программа");
  const er = (await L.ev("__errs")).concat(L.errors); if (er.length) console.log(`==ОШИБКИ ${tag} ${name}`, [...new Set(er)].slice(0, 5)); await L.close();
} catch (e) { console.log(`==СБОЙ ${tag} ${name}`, e.stack); try { await L.close(); } catch {} } }
fs.writeFileSync(`${dir}/${tag}-cveta.json`, JSON.stringify(maps, null, 1)); process.exit(0);
