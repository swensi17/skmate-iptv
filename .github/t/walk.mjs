import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs";
fs.mkdirSync("out", { recursive: true });
const TV = await provider(120); let bad = 0;
const dead = ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"];
const UA = { tizen: "Mozilla/5.0 (SMART-TV; LINUX; Tizen 4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/4.0 TV Safari/538.1", webos: "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/53.0.2785.34 Safari/537.36 WebAppManager" };
const CODE = { red: 403, green: 404, yellow: 405, blue: 406, info: 457, guide: 458 };
async function walk(name, dist, ua, extra = "") {
  const a = await open({ dist, seed: seed(TV.url, {}, extra), args: dead, ua });
  const col = async (k) => { for (const type of ["rawKeyDown", "keyUp"]) await a.send("Input.dispatchKeyEvent", { type, key: "Unidentified", windowsVirtualKeyCode: CODE[k] }); };
  const text = (c) => a.ev(`[].slice.call(document.querySelectorAll(${JSON.stringify(c)})).filter(e=>e.offsetParent!==null&&getComputedStyle(e).visibility!=="hidden").map(e=>e.textContent).join("|")`);
  const until = async (what, f, ms = 15000) => { const t = Date.now(); let v; while (Date.now() - t < ms) { v = await f(); if (v) { console.log("  ok  ", what); return true; } await sleep(150); } bad++; console.log("  FAIL", what, "| title", await text(".d-title"), "| rows", (await text(".d-name")).slice(0, 200), "| body", (await a.ev("document.body.innerText")).slice(0, 200)); await a.shot(`out/${name}-FAIL${bad}.jpg`); return false; };
  const press = async (...k) => { for (const x of k) { if (CODE[x]) await col(x); else await a.key(x); await sleep(180); } };
  // Снимок и заодно: оболочка телевизора не накрыла экран своим «не запустился» (ждёт 20 секунд)
  const shot = async (n) => { if (/не запустился|did not start/.test(await a.ev("document.body.textContent")) || !(await a.ev(`!!document.getElementById("app").firstChild`))) { bad++; console.log("  FAIL оболочка считает приложение незапущенным на", n); } await a.shot(`out/${name}-${n}.jpg`); };
  const title = (re) => async () => re.test(await text(".d-title"));
  const design = () => a.ev(`JSON.parse(localStorage.getItem("skmate.settings.v1")).design||"skmate"`);
  const vid = () => a.ev(`(function(){var v=document.querySelector("video");return v?JSON.stringify([v.currentTime,v.videoWidth,v.paused]):""})()`);
  const plays = async () => { const x = await vid(); if (!x) return false; const [t, w, p] = JSON.parse(x); return w > 0 && !p && t > 0; };
  console.log("##", name);
  try {
    await until("обычный дизайн открылся", async () => /Канал 1/.test(await a.ev("document.body.innerText")), 25000);
    if ((await design()) !== "skmate") { bad++; console.log("  FAIL не skmate по умолчанию"); }
    const before = await a.ev(`performance.getEntriesByType("resource").map(e=>e.name).filter(n=>/Drm/i.test(n)).join()`); if (before) { bad++; console.log("  FAIL код drm загружен заранее", before); } else console.log("  ok   код drm не загружен");
    // Настройки: дизайн переключается той же кнопкой
    for (let i = 0; i < 6 && !(await a.ev(`!!document.activeElement.closest(".tb-rail")`)); i++) await press("ArrowLeft");
    for (let i = 0; i < 16 && !/settings/.test(await a.ev(`document.activeElement.getAttribute("data-focus")||""`)); i++) await press("ArrowDown");
    await press("Enter"); await sleep(1500);
    const foc = () => a.ev(`(document.activeElement.textContent||"").slice(0,80)`);
    for (let i = 0; i < 30 && !/^Дизайн/.test(await foc()); i++) await press("ArrowDown");
    await shot("0-setting"); console.log("  строка:", await foc());
    if (!/^Дизайн/.test(await foc())) { bad++; console.log("  FAIL нет строки Дизайн"); }
    await press("Enter"); await until("выбор версии", async () => /Обычная версия/.test(await foc()) && !/^Дизайн/.test(await foc()) && /Простой список каналов/.test(await a.ev("document.body.innerText"))); await shot("0b-choice");
    for (const k of ["ArrowDown", "ArrowRight"]) if (!/^Lite версия/.test(await foc())) await press(k); if (!/^Lite версия/.test(await foc())) { bad++; console.log("  FAIL под курсором не Lite", await foc()); } await press("Enter"); await sleep(1500);
    await until("дизайн drm включён", async () => (await design()) === "drm" && await a.ev(`!!document.querySelector(".drm")`));
    await shot("1-setting-drm");
    await until("настройки закрылись сами", async () => !(await a.ev(`!!document.querySelector(".st-sheet-body")`)));
    await until("список каналов", title(/^Все каналы · 120$/)); await sleep(700); await shot("2-list");
    await press("ArrowDown", "ArrowDown", "ArrowDown", "Enter");
    await until("канал играет", plays, 25000); await until("полоса с названием", async () => /Канал 4/.test(await text(".d-b-name"))); await shot("3-info");
    await press("Enter"); await until("список поверх видео", title(/ · \d+$/)); await sleep(500);
    if (!(await plays())) { bad++; console.log("  FAIL видео не играет под списком"); } await shot("4-list-over");
    await press("info"); await until("описание", () => a.ev(`!!document.querySelector(".d-side.big")`)); await shot("4b-about"); await press("Escape"); await sleep(300);
    await press("PageDown", "PageDown"); await until("страницы листаются", async () => /Канал 36/.test(await text(".pick"))); await shot("5-page");
    await press("PageUp", "PageUp"); await a.key("Enter", 900); await until("меню канала", title(/Канал 4/)); await shot("5b-channel-menu"); if (!/^Смотреть/.test((await text(".d-name")))) { bad++; console.log("  FAIL меню начинается не со Смотреть"); } await press("ArrowDown", "Enter"); await until("избранное добавлено", async () => /избранн/i.test(await text(".d-note")));
    await press("ArrowLeft"); await until("категории", title(/Категории/)); await shot("6-categories");
    await press("ArrowUp", "ArrowUp", "ArrowUp", "ArrowUp", "ArrowUp"); for (let i = 0; i < 9 && !/Избранн/.test(await text(".pick")); i++) await press("ArrowDown");
    await press("Enter"); await until("в избранном канал", async () => /Канал 4/.test(await text(".d-row"))); await press("Escape");
    await press("red"); await until("программа", title(/Программа/)); await until("передачи", async () => (await text(".d-row")).length > 100); await shot("7-programme");
    await press("ArrowUp", "ArrowUp", "Enter"); await until("архив играет", async () => /utc=/.test(TV.seen[TV.seen.length - 1]) && await plays(), 20000); await sleep(400); await shot("8-archive");
    const n = TV.seen.length; await press("ArrowUp", "ArrowUp"); await shot("9-seek"); await until("перемотка архива", async () => TV.seen.length > n && /utc=/.test(TV.seen[TV.seen.length - 1]), 8000);
    await press("green"); await until("записи", title(/запис|архив/i)); await shot("10-records"); await press("Escape");
    // Место в архиве не теряется при переходе в SkMate и обратно
    const at = Number(/utc=(\d+)/.exec(TV.seen[TV.seen.length - 1])?.[1]);
    const pick = async (re) => { for (let i = 0; i < 30 && !re.test(await text(".pick")); i++) await press("ArrowDown"); };
    await press("yellow"); await until("меню", title(/Меню/)); await shot("11-menu");
    const row = () => text(".pick"), mini = /^\s*Мини-экран/; await pick(mini); const was = await row(); await shot("11a-mini");
    await press("Enter"); await until("мини-экран из меню", async () => /Мини-экран/.test(await text(".d-note"))); await shot("11b-mini-on");
    await press("yellow"); await pick(mini); if ((await row()) === was) { bad++; console.log("  FAIL мини-экран не переключился", was); }
    await press("Enter"); await sleep(700); await press("yellow"); await pick(mini); if ((await row()) !== was) { bad++; console.log("  FAIL мини-экран не вернулся", await row()); }
    await press("Escape"); await sleep(300); await press("yellow"); await until("меню снова", title(/Меню/)); await pick(/^\s*Настройки\s*$/); 
    await press("Enter"); await until("настройки drm", title(/Настройки/)); await shot("12-settings");
    if (/•/.test(await a.ev(`document.querySelector(".drm").textContent`))) { bad++; console.log("  FAIL точка вместо значка"); }
    await pick(/^\s*Цвета/); await press("ArrowRight"); await until("тема AMOLED", async () => /AMOLED/.test(await text(".pick")) && await a.ev(`getComputedStyle(document.querySelector(".d-back")).backgroundColor==="rgb(0, 0, 0)"`)); await press("ArrowDown", "ArrowRight", "ArrowRight"); await shot("12a-amoled");
    if (!(await a.ev(`JSON.parse(localStorage.getItem("skmate.drm.v1")||"{}").palette===5`))) { bad++; console.log("  FAIL тема не записана"); }
    await pick(/Видео при списке/); await press("Enter"); await sleep(700); await shot("12b-window");
    await until("видео в окне рядом со списком", () => a.ev(`(function(){var v=document.querySelector("video");return v.getBoundingClientRect().width<innerWidth/2})()`)); await press("Enter"); await sleep(700); await until("видео на весь экран под списком", () => a.ev(`(function(){var v=document.querySelector("video");return v.getBoundingClientRect().width>innerWidth/2})()`)); await shot("13-full");
    await pick(/Кнопки пульта/); await press("Enter"); await until("кнопки пульта", title(/Настройки · Кнопки пульта/)); await until("под кнопкой её дело", async () => /^OK\s*Список каналов$/.test(await text(".pick"))); await shot("13-keys");
    for (let i = 0; i < 40; i++) { await press("ArrowDown"); if (/нажатие/.test(await text(".pick"))) { bad++; console.log("  FAIL курсор на заголовке"); break; } } await press("Escape"); await until("назад на ту же строку", async () => /Кнопки пульта/.test(await text(".pick")));
    await pick(/Обычная версия/); await press("Enter"); await until("обычный дизайн вернулся", async () => (await design()) === "skmate" && !(await a.ev(`!!document.querySelector(".drm")`))); await sleep(2500); await shot("14-skmate");
    const back = Number(/utc=(\d+)/.exec(TV.seen[TV.seen.length - 1])?.[1]); if (Math.abs(back - at) < 120) console.log("  ok   место в архиве", back - at, "с"); else { bad++; console.log("  FAIL место в архиве", at, back); }
    await until("после возврата играет", plays, 15000);
    // Снова DRM через хранилище и перезапуск
    await a.ev(`(function(){var s=JSON.parse(localStorage.getItem("skmate.settings.v1"));s.design="drm";localStorage.setItem("skmate.settings.v1",JSON.stringify(s))})()`); await a.reload(); await sleep(1500);
    await until("после перезапуска drm и последний канал", async () => await a.ev(`!!document.querySelector(".drm")`) && /Канал 4/.test(await text(".d-b-name")), 25000); await until("играет", plays, 20000); await shot("15-restart");
    await press("ArrowLeft"); await pick(/^\s*Настройки\s*$/); await press("Enter"); await until("все настройки первой строкой", async () => /Все настройки/.test(await text(".pick"))); await press("Enter"); await until("все настройки поверх", () => a.ev(`!!document.querySelector(".st-sheet-body")`)); await sleep(600); await shot("16-all-settings");
    await press("ArrowDown"); await press("Escape"); await sleep(700); if (/Настройки/.test(await text(".d-title"))) console.log("  ok   возврат из настроек"); else { bad++; console.log("  FAIL возврат из настроек", await text(".d-title")); }
    await press("Escape", "Escape"); await sleep(6500); await press("Escape"); await until("назад открыл список поверх видео", title(/ · \d+$/)); if (!(await plays())) { bad++; console.log("  FAIL видео встало"); } await sleep(500); await shot("17-back-list");
    await press("Escape"); await until("назад закрыл список и спросил", async () => !!(await text(".d-note")) && !(await a.ev(`(function(){var p=document.querySelector(".d-panel");return p.getClientRects().length>0&&getComputedStyle(p).visibility!=="hidden"})()`))); await shot("18-back-ask");
    await sleep(3000); await press("guide"); await until("телегид сеткой", title(/Телегид/)); await until("передачи в сетке", async () => (await text(".d-cell")).length > 60); await sleep(400); await shot("19-guide");
    await press("ArrowRight", "ArrowDown", "ArrowDown"); await sleep(500); await shot("20-guide-moved"); await press("Escape");
    await a.key("Escape", 1300); await until("удержание Назад открыло настройки", title(/Настройки/)); await press("Escape"); await sleep(400);
    await press("yellow"); await pick(/Поиск/); await press("Enter"); await until("поиск", title(/Поиск/)); await a.send("Input.insertText", { text: "нал 77" }); await until("нашёлся канал", async () => /^Канал 77$/.test(await text(".d-row .d-name"))); await shot("21-search");
    await press("Enter", "Enter"); await until("найденный канал открыт", async () => /Канал 77/.test(await text(".d-b-name")));
    await press("blue"); await until("категории", title(/Категории/)); await pick(/Детские/); await a.key("Enter", 900); await sleep(300); await shot("22-category-menu");
    const cat = await text(".d-title"); await pick(/Переместить/); await press("Enter"); await until("перемещение", title(/Переместить/)); await press("ArrowUp"); await shot("23-move"); await press("Enter"); await until("категория на новом месте", async () => { const l = (await text(".d-row .d-name")).split("|"); return l.indexOf(cat) === l.length - 2; });
    console.log("  errors", a.errors.length, a.errors.slice(0, 3)); if (a.errors.length) bad++;
  } catch (e) { bad++; console.log("  FAIL", e.message); await shot("throw"); } finally { await a.close(); }
}
/** Экран не поднялся: приложение само возвращается к обычному. */
async function broken(name, dist, ua, extra) {
  const a = await open({ dist, seed: seed(TV.url, { design: "drm" }, extra + `;`) + `;var ce=document.createElement.bind(document);document.createElement=function(t){var e=ce(t);if(t==="div")Object.defineProperty(e,"className",{set:function(v){if(v==="drm")throw new Error("нет такого");e.setAttribute("class",v)},get:function(){return e.getAttribute("class")||""},configurable:true});return e};`, args: dead, ua });
  await sleep(6000); const d = await a.ev(`JSON.parse(localStorage.getItem("skmate.settings.v1")).design`), t = await a.ev("document.body.innerText"); const good = d === "skmate" && /Канал 1/.test(t); if (!good) bad++; console.log("##", name, "сбой дизайна:", good ? "ok, вернулся SkMate" : `FAIL ${d} ${t.slice(0, 100)}`); await a.shot(`out/${name}-broken.jpg`); await a.close();
}
const OLD = `S("skmate.shell.old","1");`, WHICH = process.argv[2];
const PARTS = {
  tizen: () => walk("tizen", "pk/wgt", UA.tizen), webos: () => walk("webos", "web/release/webos", UA.webos), old: () => walk("old", "pk/wgt", "", OLD), browser: () => walk("browser", "web/apps/tv/dist", ""),
  broken: async () => { await broken("browser", "web/apps/tv/dist", "", ""); await broken("old", "pk/wgt", "", OLD); },
};
for (const k of WHICH ? [WHICH] : Object.keys(PARTS)) await PARTS[k]();
TV.close(); console.log("bad", bad); process.exit(bad ? 1 : 0);
