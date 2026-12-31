import { lab, sleep } from "./lab.mjs";
const [dist, port] = process.argv.slice(2); let bad = 0, P = +port;
const AND = (m) => `Mozilla/5.0 (Linux; Android 14; Tab) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 ${m}Safari/537.36`;
const RUNS = [["tv-palec", 1920, 1080, false, null, "dark", 1], ["planshet", 1180, 820, true, AND(""), "light", 1], ["planshet-malyi", 1024, 600, true, AND(""), "dark", 1], ["planshet-stoya", 820, 1180, true, AND(""), "dark", 0], ["telefon", 390, 844, true, AND("Mobile "), "light", 0], ["telefon-uzkiy", 320, 640, true, AND("Mobile "), "dark", 0], ["telefon-lyozha", 844, 390, true, AND("Mobile "), "dark", 0]];
for (const [name, w, h, mobile, ua, theme, two] of RUNS) {
  const L = await lab({ dist, N: 60, port: P++, boot: 6000, w, h, mobile, ...(ua ? { ua } : {}), set: { theme }, seedExtra: `localStorage.setItem("skmate.look","full");` });
  const q = L.ev, ok = (what, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", name, what, more); };
  try {
    if (!mobile) await L.send("Emulation.setTouchEmulationEnabled", { enabled: true });
    const T = (type, x, y) => L.send("Input.dispatchTouchEvent", { type, touchPoints: type === "touchEnd" ? [] : [{ x, y }] });
    const tap = async (s, i = 0, dx = .4) => { const r = await q(`(()=>{const e=(${s.startsWith("=") ? s.slice(1) : `document.querySelectorAll(${JSON.stringify(s)})[${i}]`});if(!e)return null;e.scrollIntoView({block:"nearest"});const r=e.getBoundingClientRect();return [r.left+r.width*${dx},r.top+r.height/2]})()`); if (!r) { ok("есть " + s, false); return; } await T("touchStart", ...r); await sleep(40); await T("touchEnd"); await sleep(700); };
    const swipe = async (s, d) => { const r = await q(`(()=>{const r=document.querySelector(${JSON.stringify(s)}).getBoundingClientRect();return [r.left+r.width/2,Math.min(innerHeight,r.bottom)-Math.min(r.height*.2,90),Math.min(r.height*.6,innerHeight*.6)]})()`); await T("touchStart", r[0], r[1]); for (let i = 1; i <= 12; i++) { await T("touchMove", r[0], r[1] - d * r[2] * i / 12); await sleep(16); } await T("touchEnd"); await sleep(900); };
    const top = (s) => q(`(document.querySelector(${JSON.stringify(s)})||{}).scrollTop`), has = (s) => q(`!!document.querySelector(${JSON.stringify(s)})`), n = (s) => q(`document.querySelectorAll(${JSON.stringify(s)}).length`);
    const title = () => q(`(document.querySelector(${JSON.stringify(two ? ".set-beside .st-sheet-title" : ".st-sheet-title")})||{}).textContent||""`);
    const wide = () => q(`(()=>{const o=[];document.querySelectorAll(".st-sheet .st-line,.st-sheet .st-setting,.st-sheet .st-setting-end,.st-sheet .set-nav,.st-sheet .st-sheet-title").forEach(e=>{const r=e.getBoundingClientRect();if(r.width&&(r.right>innerWidth+1||r.left<-1))o.push(e.className+Math.round(r.left)+"-"+Math.round(r.right))});return o.slice(0,4).join("; ")})()`);
    const row = (k) => `=document.querySelector('[data-focus="row-${k}"]')`, on = (k) => q(`(()=>{const e=document.querySelector('[data-focus="row-${k}"] .st-switch');return e?e.classList.contains("on"):null})()`);
    const shot = (x) => L.shot(`palec-${name}-${x}.jpg`);
    if (!mobile) { await sleep(3000); await T("touchStart", 8, 500); await sleep(40); await T("touchEnd"); await sleep(800); console.log("   меню от нажатия у левого края:", await has(".tb-rail.open")); for (let i = 0; i < 6 && !(await has(".tb-rail.open")); i++) { await q(`document.querySelector('[data-focus="nav-live"]').focus()`); await sleep(800); } } else await tap(".tb-rail [data-focus]"); // the first touch tells the app a finger is used
    if (!(await has('[data-focus="nav-settings"]'))) console.log("   меню:", await q(`Array.from(document.querySelectorAll('[data-focus^="nav-"]')).map(e=>e.dataset.focus).join(" ")`));
    if (!mobile) { await q(`["touchstart","touchend","mousedown","focusin","focusout","mouseup","click"].forEach(n=>document.addEventListener(n,e=>{(window.__l=window.__l||[]).push(n+":"+((e.target.closest&&e.target.closest("[data-focus]")||e.target).dataset?.focus||e.target.className)+(document.querySelector(".tb-rail.open")?"+":"-"))},true))`); await shot("menu"); }
    await tap('[data-focus="nav-settings"]'); if (!mobile) { console.log("   след:", await q("(window.__l||[]).join(' ')"), await has(".st-sheet")); await sleep(900); } if (!(await has(".st-sheet"))) await tap('[data-focus="nav-settings"]'); await sleep(700);
    ok("настройки открыты", await has(".st-sheet"), await q("document.documentElement.dataset.layout+' '+document.documentElement.dataset.size+' '+document.documentElement.dataset.orient+' '+document.documentElement.dataset.input")); await shot("spisok");
    ok("колонок " + (two ? 2 : 1), await has(".st-sheet.cols") === !!two); ok("в ширину помещается", !(await wide()), await wide());
    const listBox = two ? ".set-sections > .st-sheet-body" : ".st-sheet-body";
    await swipe(listBox, 1); ok("разделы прокручиваются пальцем", await top(listBox) > 20 || await q(`(()=>{const e=document.querySelector(${JSON.stringify(listBox)});return e.scrollHeight<=e.clientHeight+1})()`), await top(listBox)); await swipe(listBox, -1); await swipe(listBox, -1);
    if (two) {
      ok("справа состояние у каждой строки", await n(".set-peek .st-setting") > 3 && await n(".set-peek .st-setting") === await n(".set-peek .st-setting-end, .set-peek .st-setting-body:last-child .st-setting-value"), await n(".set-peek .st-setting"));
      // Another page and back, so that a long section is in the peek, not opened.
      await tap('=document.querySelector(\'[data-focus="sheet-player"]\')||Array.from(document.querySelectorAll(".set-sections .st-line"))[9]'); ok("раздел открыт", await has(".st-line.open"), await title()); await shot("razdel");
      const b = ".set-beside .st-sheet-body", was = await top(listBox); await swipe(b, 1); ok("страница прокручивается, разделы стоят", await top(b) > 20 && await top(listBox) === was, await top(b)); await shot("razdel-nizhe");
      await tap('=Array.from(document.querySelectorAll(".set-sections .st-line")).filter(x=>!x.classList.contains("open"))[4]'); const t2 = await title(); ok("другой раздел одним нажатием", !!t2 && await top(b) === 0, t2);
      const at = await top(b); await swipe(listBox, 1); ok("разделы прокручиваются при открытой странице", await top(listBox) > was + 10 || was > 0, await top(listBox)); ok("страница стоит", await top(b) === at); await swipe(listBox, -1); await swipe(listBox, -1);
      if (mobile) { ok("крестик над разделами", await has(".set-sections .set-nav:not(.back)")); ok("на странице стрелки нет", !(await has(".set-beside .set-nav"))); }
    }
    // The first section: its switch by a finger; in one column its page first.
    if (!two) { await tap('[data-focus="sheet-quick"]'); ok("страница со стрелкой назад", await has(".set-nav.back"), await title()); await shot("bystrye"); ok("страница помещается", !(await wide()), await wide()); }
    else { await tap('=Array.from(document.querySelectorAll(".set-sections .st-line"))[1]'); await shot("bystrye"); }
    const a = await on("quick_hdr"); await tap(row("quick_hdr")); const c = await on("quick_hdr"); ok("переключатель с одного нажатия", a !== null && a !== c, a + " " + c); await tap(row("quick_hdr"));
    if (two) {
      await L.key("Escape", 700); ok("назад: просмотр", await has(".set-peek"), await title()); await tap(".set-sections .st-sheet-title"); await shot("prosmotr"); { const m = await q(`(()=>{const e=document.querySelector(".st-line[data-shown]"),o=Array.from(document.querySelectorAll(".set-sections .st-line")).filter(x=>x!==e)[4];return e?[e.textContent,getComputedStyle(e).backgroundColor!==getComputedStyle(o).backgroundColor,document.querySelectorAll(".st-line[data-shown]").length]:null})()`); ok("слева отмечен раздел просмотра", m && m[0] === await title() && m[1] && m[2] === 1, JSON.stringify(m)); }
      const r = await q(`(()=>{const e=Array.from(document.querySelectorAll(".set-peek .st-setting")).filter(x=>x.querySelector(".st-switch"))[1];window.__t=e.querySelector(".st-setting-title").textContent;return e.querySelector(".st-switch").classList.contains("on")})()`);
      await tap('=Array.from(document.querySelectorAll(".set-peek .st-setting")).filter(x=>x.querySelector(".st-switch"))[1]');
      const now = await q(`(()=>{const e=Array.from(document.querySelectorAll(".set-beside .set-row[data-focus]")).filter(x=>x.querySelector(".st-setting-title").textContent===window.__t)[0];return e?e.querySelector(".st-switch").classList.contains("on"):null})()`);
      ok("переключатель в просмотре: одно нажатие, раздел открыт на нём", now === !r, r + " " + now);
    }
    // A page inside a page and the way back by the finger.
    if (!two) { await tap(".set-nav.back"); ok("стрелка назад: список", await has('[data-focus="sheet-quick"]')); }
    await tap(two ? '=Array.from(document.querySelectorAll(".set-sections .st-line"))[4]' : '[data-focus="sheet-guide"]'); await shot("teleguid"); if (!two) await tap(".set-nav.back"); await tap(two ? '=Array.from(document.querySelectorAll(".set-sections .st-line"))[3]' : '[data-focus="sheet-sources"]');
    await tap(row("tab_EPG")); if (!(await has(".set-page-guide")) || true) { const inside = await has(two && !mobile ? ".st-sheet-back" : ".set-nav.back"); ok("внутри страницы есть стрелка", inside, await title()); await shot("vnutri"); await tap(two && !mobile ? ".st-sheet-back" : ".set-nav.back"); ok("стрелка: на шаг назад", await has('[data-focus="row-tab_EPG"]'), await title()); }
    if (!two) await tap(".set-nav.back");
    await tap(two && !mobile ? ".st-sheet-back" : ".set-nav:not(.back)"); if (two && !mobile) await tap(".st-sheet-back"); await sleep(500); ok("настройки закрыты пальцем", !(await has(".st-sheet:not(.out)")));
    ok("без ошибок страницы", L.errors.length === 0, JSON.stringify(L.errors.slice(0, 3)));
  } catch (e) { ok("сценарий дошёл до конца", false, String(e).slice(0, 300)); }
  await L.close();
}
process.exit(bad ? 1 : 0);
