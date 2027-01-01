// node vybor.mjs <сборка> <метка> <папка>: обход экранов пультом по темам. У каждой выбранной кнопки: рамка, её контраст с фоном. Плюс окно обновления и длинные названия.
import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [dist, tag, dir] = process.argv.slice(2), P = Number(process.env.PORT || 8951), B = `http://127.0.0.1:${P}`; fs.mkdirSync(dir, { recursive: true });
const LONG = "Очень длинное название передачи о путешествиях по далёким северным островам, выпуск двадцать третий, часть вторая";
const NOTES = "- плеер [быстрее](https://x.y/z) открывает канал\n- **новое меню** поверх списка\n" + Array.from({ length: 24 }, (_, i) => `- пункт ${i + 1}: каналы и программа видны сразу, картинка остаётся на месте`).join("\n") + "\n- всё: https://github.com/swensi17/skmate-tv\n\n## Файлы\n\n- SkMate.wgt " + "ab".repeat(32);
const THEMES = process.env.STARYI ? [["тёмная", { theme: "dark" }], ["светлая", { theme: "light" }]] : [
  ["светлая", { theme: "light", look: "full" }], ["тёмная", { theme: "dark", look: "full" }], ["светлая лёгкая", { theme: "light", look: "lite" }], ["тёмная лёгкая", { theme: "dark", look: "lite" }],
  ["чёрная", { theme: "black", look: "full" }], ["midnight", { theme: "midnight", look: "full" }], ["coffee", { theme: "coffee", look: "lite" }], ["светлая, жёлтый", { theme: "light", look: "full", accentHex: "#FFD400" }], ["тёмная, синий", { theme: "dark", look: "full", accentHex: "#1030A0" }]];
const AUDIT = `(function(){var e=document.activeElement;if(!e||e===document.body)return null;
var rgb=function(s){var m=/rgba?\\(([^)]+)\\)/.exec(s||"");if(!m)return null;var a=m[1].split(",").map(Number);return [a[0],a[1],a[2],a.length>3?a[3]:1]};
var over=function(t,b){return [0,1,2].map(function(i){return t[i]*t[3]+b[i]*(1-t[3])})};
var ground=function(x){var l=[];for(;x&&x.nodeType===1;x=x.parentElement){var c=rgb(getComputedStyle(x).backgroundColor);if(c&&c[3]>0){l.push(c);if(c[3]>=1)break}}var b=[255,255,255];for(var i=l.length-1;i>=0;i--)b=over(l[i],b);return b};
var lum=function(c){var f=function(v){v/=255;return v<=.03928?v/12.92:Math.pow((v+.055)/1.055,2.4)};return .2126*f(c[0])+.7152*f(c[1])+.0722*f(c[2])};
var con=function(a,b){var x=lum(a),y=lum(b);return Math.round((Math.max(x,y)+.05)/(Math.min(x,y)+.05)*10)/10};
var s=getComputedStyle(e),g=ground(e.parentElement),own=ground(e),r=e.getBoundingClientRect(),o={id:e.getAttribute("data-focus")||"",cls:String(e.className).replace(/\\s+/g," ").slice(0,60),tag:e.tagName,t:(e.innerText||"").replace(/\\s+/g," ").slice(0,40),w:Math.round(r.width),h:Math.round(r.height)};
if(s.outlineStyle!=="none"&&parseFloat(s.outlineWidth)>0){var c=rgb(s.outlineColor);o.kind="рамка "+s.outlineWidth;o.page=con(over(c,g),g);o.plate=con(over(c,own),own);return o}
var all=[e].concat(Array.prototype.slice.call(e.querySelectorAll("*")));for(var i=0;i<all.length&&i<60;i++){var b=getComputedStyle(all[i]).boxShadow,x=b&&b!=="none"?b.match(/rgba?\\([^)]+\\)[^r]*/g):null;if(x)for(var j=0;j<x.length;j++){var n=x[j].replace(/rgba?\\([^)]+\\)/,"").match(/-?[\\d.]+px/g)||[],q=rgb(x[j]);if(parseFloat(n[0])===0&&parseFloat(n[1])===0&&parseFloat(n[3])>=2&&q[3]>.6){var k=con(q,g);if(k>=3){o.kind="своя рамка";o.page=k;o.plate=k;return o}}}}
var z=getComputedStyle(e.parentElement);if(z.outlineStyle!=="none"){o.kind="рамка поля";o.page=con(rgb(z.outlineColor),g);o.plate=o.page;return o}
o.kind="НЕТ";o.fill=con(own,g);return o})()`;
const bad = {}, seen = {}; let total = 0;
for (const [name, set] of THEMES) {
  if (process.env.TEMY && !process.env.TEMY.split(/,(?! )/).includes(name)) continue;
  let L; const short = `${tag}-${name.replace(/[ ,]+/g, "-")}`;
  try {
    L = await lab({ dist, N: 400, G: 200, port: P, cpu: 1, boot: 0, guide: true, set: { preview: true, updateOnStart: false, multiview: true, sport: true, ...set },
      route: (q, s, p) => { if (p !== "/version.json") return false; s.writeHead(200, { "Content-Type": "application/json" }); s.end(JSON.stringify({ version: "2.9.99", build: 9e12, notes: NOTES })); return true; },
      early: `(function(){var B=${JSON.stringify(B)};window.__errs=[];window.addEventListener("error",function(e){__errs.push(String(e.message))})})();` });
    const q = L.ev, until = async (js, what, ms = 40000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await q(js)) return true; } catch {} await sleep(150); } console.log(`== ${short} НЕ ДОЖДАЛИСЬ: ${what}`); return false; };
    const has = (sel) => `!!document.querySelector(${JSON.stringify(sel)})`, pic = (n) => L.shot(`${dir}/${short}-${n}.jpg`);
    const look = async (scr) => { await sleep(260); const a = await q(AUDIT).catch((e) => ({ kind: "сбой " + e.message })); if (!a || a.tag === "BODY" || a.w > 1700 || a.tag === "INPUT" && a.kind === "НЕТ" && a.w === 0) return a; if (!a.cls && a.kind.startsWith("сбой")) { console.log(`== ${short} ${scr} ${a.kind}`); return a; } const k = `${scr} | ${a.cls.split(" ").filter((x) => !/^(on|off|next|now|past|active)$/.test(x)).join(" ")}`; if (!seen[short + k]) { seen[short + k] = 1; total++; }
      if (a.kind === "НЕТ" || a.kind?.startsWith("сбой") || Math.max(a.page, a.plate) < 3) ((bad[k] ??= { a, t: new Set() }).t).add(name); return a; };
    const walk = async (scr, keys) => { for (const k of keys.split("")) { await L.key({ d: "ArrowDown", u: "ArrowUp", l: "ArrowLeft", r: "ArrowRight", o: "Enter", b: "Escape" }[k], 150); await look(scr); } };
    const click = (sel) => q(`(function(){var e=document.querySelector(${JSON.stringify(sel)});if(!e)return false;e.focus();e.click();return true})()`), text = (re) => q(`(function(){var l=document.querySelectorAll("button"),r=${re};for(var i=0;i<l.length;i++)if(r.test(l[i].innerText)&&l[i].getBoundingClientRect().width>0){l[i].focus();l[i].click();return true}return false})()`);
    await until(has('[data-focus^="ch-"]'), "каналы"); await sleep(2500); await q(`document.querySelector('[data-focus^="ch-"]').focus();0`); await walk("каналы", "ddr"); await sleep(3600); await pic("каналы"); await sleep(1500); await pic("каналы-бег"); await walk("каналы", "rddl"); await walk("каналы", "ll"); await walk("меню", "lldd"); await pic("меню");
    for (const id of await q(`Array.prototype.slice.call(document.querySelectorAll('[data-focus^="nav-"]')).map(function(e){return e.getAttribute("data-focus")})`)) {
      if (/live|settings/.test(id)) continue; await click(`[data-focus="${id}"]`); await sleep(2500); await walk(id, "rddrrdullddrr"); await pic(id); await L.key("Escape"); await sleep(300);
    }
    await click('[data-focus="nav-guide"]'); await sleep(1500); await walk("гид", "ddrr"); await pic("гид-название"); await L.key("Enter", 900); await look("меню передачи"); await walk("меню передачи", "ddu"); await pic("передача"); for (let i = 0; i < 3 && !(await q(has(".tb-rail-item"))) || i < 1; i++) await L.key("Escape", 600);
    await click('[data-focus="nav-settings"]'); await sleep(1200); await walk("настройки", "ddud"); await pic("настройки"); await walk("настройки", "rddd"); await pic("строки"); await L.key("Enter", 600); await look("правка"); await walk("правка", "dd"); await pic("правка"); await L.key("Escape", 400);
    await q(`(function(){var e=document.querySelector('[data-focus="nav-settings"]');e&&e.click();return 0})()`); await sleep(600);
    await q(`(function(){var l=document.querySelectorAll("[data-focus^=sheet-]");for(var i=0;i<l.length;i++)if(/Общие настройки/.test(l[i].innerText))l[i].focus();return 0})()`); await sleep(300); await L.key("Enter", 900); await until(has('[data-focus="row-check_updates"]'), "строка обновления", 9000); await q(`(function(){var e=document.querySelector("[data-focus=row-check_updates]");e&&e.focus();return 0})()`); await L.key("Enter", 500);
    if (await until(has(".set-update-notes, .set-update-text"), "окно обновления", 15000)) { await sleep(500); await look("обновление"); await pic("обновление"); const sc = () => q(`(function(){var e=document.querySelector(".set-update-notes");return e?[e.scrollTop,e.scrollHeight,e.clientHeight,!!document.querySelector(".set-update-more:not(.end)"),!!document.querySelector(".set-update-bar"),/[\\[\\]\\x60<>]|http|github|sha/i.test(e.innerText)]:null})()`);
      const a = await sc(); await L.key("ArrowDown", 300); const b = await sc(); for (let i = 0; i < 12; i++) await L.key("ArrowDown", 90); const c = await sc(); await pic("обновление-низ"); await L.key("ArrowUp", 300); const d = await sc(); await walk("обновление", "lr"); console.log(`==ОБНОВЛЕНИЕ ${short} верх ${a} | вниз ${b} | конец ${c} | вверх ${d}`); await L.key("Escape", 400); }
    for (let i = 0; i < 5 && await q(has(".st-sheet-layer")); i++) await L.key("Escape", 400);
    await click('[data-focus="nav-live"]'); await sleep(900); await q(`document.querySelector('[data-focus^="ch-"]').focus();0`); await L.key("Enter", 2500); if (!(await q(has(".tb-tile")))) await L.key("Enter", 1200); await L.key("ArrowDown", 600); await look("плеер"); await walk("плеер", "drrdrrull"); await pic("плеер");
    const er = (await q("__errs")).concat(L.errors); if (er.length) console.log(`==ОШИБКИ ${short}`, [...new Set(er)].slice(0, 5));
  } catch (e) { console.log(`== ${short} ERR`, e.stack); } finally { await L?.close(); }
}
console.log(`==РАМКА ${tag}: проверено видов ${total}, без заметной рамки ${Object.keys(bad).length}`); for (const [k, v] of Object.entries(bad)) console.log(`==БЕЗ ${tag} | ${k} | ${v.a.id} "${v.a.t}" ${v.a.w}x${v.a.h} | ${v.a.kind} заливка ${v.a.fill} страница ${v.a.page} плашка ${v.a.plate} | ${[...v.t].join("; ")}`);
process.exit(0);
