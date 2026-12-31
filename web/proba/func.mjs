// Функции гида: node func.mjs <dist> <tv|ar|tel>
import { lab, sleep } from "./lab.mjs";
const [dist, how, was0 = ""] = process.argv.slice(2), tel = how === "tel";
const L = await lab({ dist, N: 300, boot: 0, port: 8960, set: { preview: false, ...(how === "ar" ? { language: "ar" } : {}) }, ...(tel ? { w: 412, h: 915, mobile: true, ua: "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36" } : {}) }), q = L.ev;
let bad = 0; const say = (ok, t) => { if (!ok) bad++; console.log(`== ${was0}${how} ${ok ? "ДА " : "НЕТ"} ${t}`); };
const until = async (s, ms = 60000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await q(`!!(${s})`)) return true; } catch {} await sleep(150); } return false; };
const at = (s) => q(`(function(){var e=${s};if(!e)return null;var r=e.getBoundingClientRect();return [Math.max(2,r.left)+Math.min(30,r.width/2),r.top+r.height/2]})()`);
const mouse = async (p, button = "left") => { await L.send("Input.dispatchMouseEvent", { type: "mouseMoved", x: p[0], y: p[1] }); for (const type of ["mousePressed", "mouseReleased"]) await L.send("Input.dispatchMouseEvent", { type, x: p[0], y: p[1], button, clickCount: 1 }); await sleep(900); };
const wheel = async (p, dx, dy) => { await L.send("Input.dispatchMouseEvent", { type: "mouseWheel", x: p[0], y: p[1], deltaX: dx, deltaY: dy }); await sleep(700); };
const swipe = async (a, b) => { await L.send("Input.dispatchTouchEvent", { type: "touchStart", touchPoints: [{ x: a[0], y: a[1] }] }); for (let i = 1; i <= 10; i++) { await L.send("Input.dispatchTouchEvent", { type: "touchMove", touchPoints: [{ x: a[0] + (b[0] - a[0]) * i / 10, y: a[1] + (b[1] - a[1]) * i / 10 }] }); await sleep(16); } await L.send("Input.dispatchTouchEvent", { type: "touchEnd", touchPoints: [] }); await sleep(900); };
const tap = async (p) => { await L.send("Input.dispatchTouchEvent", { type: "touchStart", touchPoints: [{ x: p[0], y: p[1] }] }); await sleep(40); await L.send("Input.dispatchTouchEvent", { type: "touchEnd", touchPoints: [] }); await sleep(1500); };
const txt = (s) => q(`(function(){var e=document.querySelector(${JSON.stringify(s)});return e?e.innerText.replace(/\\s+/g," ").slice(0,160):""})()`);
const cell = (re, chan) => `[].filter.call(document.querySelectorAll(".gd-cell"),function(e){return ${re}.test(e.textContent)})[0]`;
try {
  say(await until(`document.querySelector('[data-focus^="ch-"]')`, 90000), "каналы есть");
  await sleep(9000);
  await q(`document.querySelector('[data-focus="nav-guide"]').click();0`); await sleep(3500);
  if (tel) {
    await L.shot("f-tel-gid.jpg"); const before = await q("document.body.innerText"); say(/Передача \d+ о разном/.test(before), "передачи видны");
    await swipe([200, 700], [200, 300]); const after = await q("document.body.innerText"); say(before !== after || await q(`[].some.call(document.querySelectorAll("*"),function(e){return e.scrollTop>50})`), "палец листает вниз"); await L.shot("f-tel-nizhe.jpg");
    await swipe([350, 500], [60, 500]); await L.shot("f-tel-vbok.jpg"); say(/Передача \d+ о разном/.test(await q("document.body.innerText")), "после сдвига вбок передачи на месте");
  } else {
    say(await until(`document.querySelector(".gd-cell")`), "сетка есть"); await L.shot(`f-${was0}${how}-gid.jpg`);
    // завтра и обратно, данные не теряются
    const first = await txt(".gd-day"); const fwd = how === "ar" ? "ArrowLeft" : "ArrowRight"; await L.key("ArrowRight", 300);
    for (let i = 0; i < 12; i++) await L.key("ArrowRight", 180); await sleep(1500); const far = await txt(".gd-day"); say(await q(`document.querySelectorAll(".gd-cell").length`) >= 7, `вправо 13 шагов: ${first} > ${far}, ячеек ${await q(`document.querySelectorAll(".gd-cell").length`)}`); await L.shot(`f-${was0}${how}-dalshe.jpg`);
    // напоминание: меню по кнопке меню на будущей передаче
    await q(`document.activeElement.dispatchEvent(new KeyboardEvent("keydown",{key:"ContextMenu",code:"ContextMenu",keyCode:93,which:93,bubbles:true,cancelable:true}));0`); await sleep(900);
    say(await until(`document.querySelector('[data-focus="gm-remind"]')`, 5000), "меню передачи открылось"); await L.shot(`f-${was0}${how}-menu.jpg`);
    await L.key("Enter", 1200); say(/Передача|\d{10}/.test(await q(`localStorage.getItem("skmate.reminders.v1")||""`)), `напоминание записано: ${(await q(`localStorage.getItem("skmate.reminders.v1")||""`)).slice(0, 120)}`);
    for (let i = 0; i < 2 && await q(`!!document.querySelector('[data-focus^="gm-"]')`); i++) await L.key("Escape", 700);
    // мышь
    const p = await at(`document.querySelectorAll(".gd-label")[4]`), names = await txt(".gd-label"); await wheel([p[0] + 600, p[1]], 0, 600); say(names !== await txt(".gd-label"), `колесо: ${names} > ${await txt(".gd-label")}`); await wheel([p[0] + 600, p[1]], 0, -900);
    await mouse(await at(`document.querySelectorAll(".gd-cell")[2]`), "right"); say(await until(`document.querySelector('[data-focus^="gm-"]')`, 4000), "правая кнопка: меню"); await L.key("Escape", 900);
    // архив: влево, к прошедшей передаче канала с архивом
    await q(`document.querySelector('[data-focus="nav-live"]').click();0`); await sleep(1500); await q(`document.querySelector('[data-focus="nav-guide"]').click();0`); await sleep(3000); if (!(await q(`!!document.querySelector(".gd-cell")`))) { await q(`document.querySelector('[data-focus="nav-guide"]').click();0`); await sleep(2500); }
    const past = `[].filter.call(document.querySelectorAll(".gd-cell.past"),function(e){return /Передача \\d*[13579] /.test(e.textContent)&&e.getBoundingClientRect().width>100})[0]`;
    for (let i = 0; i < 8 && !(await q(`!!(${past})`)); i++) await L.key("ArrowLeft", 400);
    const a = await at(past), title = await q(`(${past}||{}).textContent||""`); say(!!a, `прошедшая передача: ${title}`); if (a) { const was = L.n.live.length; await mouse(a); await sleep(4000); const pl = await q(`!!document.querySelector(".player.pv")`); say(pl && L.n.live.length > was, "архив открылся из гида"); await L.key("ArrowUp", 900); say(/выпуск [123](\D|$)/.test(await q("document.body.innerText")), `в плеере прошедшая передача`); await L.shot(`f-${was0}${how}-arhiv.jpg`); for (let i = 0; i < 5 && await q(`!!document.querySelector(".player.pv")`); i++) await L.key("Escape", 900); }
    // список и передачи в плеере
    await q(`document.querySelector('[data-focus="nav-live"]').click();0`); await sleep(2000); for (let i = 0; i < 5 && !(await q(`!!document.querySelector(".player.pv")`)); i++) await L.key("Enter", 1800);
    await sleep(1500); for (let i = 0; i < 5 && await q(`!!document.querySelector(".tb-hud:not(.out)")`); i++) await L.key("Escape", 900);
    for (let i = 0; i < 2 && !(await q(`!!document.querySelector(".tp")`)); i++) await L.key(i ? "ArrowRight" : "ArrowLeft", 1300);
    say(await until(`document.querySelector(".tp-row")`, 5000), "список в плеере"); say(await q(`getComputedStyle(document.querySelector(".tp-list")).animationName`) === "none", "список стоит сразу");  await L.shot(`f-${was0}${how}-spisok.jpg`);
    await L.key("ArrowRight", 1500); say(await until(`document.querySelector(".gs-line")`, 6000), "передачи в плеере"); await L.shot(`f-${was0}${how}-peredachi.jpg`);
  }
  say(L.errors.length === 0, `ошибок ${L.errors.length} ${L.errors.slice(0, 2).join(" ~ ").slice(0, 300)}`);
} catch (e) { say(false, e.stack); await L.shot(`f-${was0}${how}-err.jpg`).catch(() => 0); }
console.log(`== ${was0}${how} ИТОГ плохо ${bad}`); await Promise.race([L.close(), sleep(5000)]); process.exit(0);
