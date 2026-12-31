// Плитки под зажатой кнопкой и время до полной картинки после отпускания: node derzhat.mjs <dist> <метка> <порт>
import { lab, sleep, NET } from "./labn.mjs";
const [dist, tag, port] = process.argv.slice(2);
const L = await lab({ dist, N: 60, port: +port, boot: 8000, set: { theme: "dark" } }), q = L.ev;
await q(`window.__v=function(){var p=document.querySelector(".kn-page"),b=p.getBoundingClientRect(),o={cards:0,wait:0,img:0,done:0,named:0,badge:0,color:""};[].forEach.call(p.querySelectorAll(".kn-row .kn-card"),function(c){var x=c.querySelector(".kn-pic"),r=x.getBoundingClientRect();if(r.bottom<b.top+20||r.top>b.bottom-20||r.right<0||r.left>1920)return;o.cards++;var w=x.querySelector(".poster-img.wait"),i=x.querySelectorAll("img"),n=c.querySelector(".kn-name");if(w){o.wait++;o.color=getComputedStyle(w).backgroundColor}if(n&&n.textContent.trim())o.named++;if(x.querySelector(".badge"))o.badge++;if(i.length){o.img++;if([].every.call(i,function(y){return y.complete&&y.naturalWidth>0}))o.done++}});return o};0`);
try {
  await q(`document.querySelector('[data-focus="nav-kino"]').click();0`); await sleep(6000); await q(`document.querySelector(".kn-row .kn-card").focus();0`); await sleep(1500);
  for (const lap of [1, 2, 3, 4, 5, 6]) {
    for (let i = 0; i < 10; i++) { void L.down("ArrowDown", i > 0); await sleep(100); if (i === 6) { console.log(`== ${tag} круг ${lap} под кнопкой`, JSON.stringify(await q("__v()"))); await L.shot(`${tag}-pod-knopkoy-${lap}.jpg`); } }
    await L.up("ArrowDown"); const t = Date.now(); let first = null, half = null, all = null, last = null; const at0 = await q("__v()");
    while (Date.now() - t < 8000) { const v = await q("__v()"), ms = Date.now() - t; last = v; const full = v.done + v.badge; if (first === null && v.done > at0.done) first = ms; if (half === null && full * 2 >= v.cards) half = ms; if (full === v.cards) { all = ms; break; } await sleep(15); }
    console.log(`== ${tag} круг ${lap} отпущена: сразу ${JSON.stringify(at0)}; первая ${first} мс, половина ${half} мс, все ${all} мс; в конце ${JSON.stringify(last)}`); await L.shot(`${tag}-posle-${lap}.jpg`); const own = NET.filter((x) => x[1] >= t).map((x) => [x[0] - t, x[1] - x[0]]); console.log(`== ${tag} круг ${lap} сеть после отпускания [начало, длилась]: ${JSON.stringify(own)}`); await sleep(500);
  }
} catch (e) { console.log(tag, "ERR", e.stack); await L.shot(`${tag}-err.jpg`).catch(() => 0); } finally { await L.close(); }
process.exit(0);
