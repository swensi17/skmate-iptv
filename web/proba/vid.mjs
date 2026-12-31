import { lab, sleep } from "./lab.mjs";
const [dist, tag, port, theme, look] = process.argv.slice(2), after = tag !== "do";
let bad = 0; const ok = (name, got, more = "") => { if (!after) return; if (!got) bad++; console.log(got ? "да " : "НЕТ", theme, look, name, more); };
const L = await lab({ dist, N: 300, port: +port, boot: 9000, set: { theme, ...(tag === "kolonki" ? { threeColumns: true } : tag === "krupno" ? { previewSize: 2 } : {}) }, seedExtra: `localStorage.setItem("skmate.look",${JSON.stringify(look)});` });
const q = L.ev, k = 1080 / 972, near = (a, b) => Math.abs(a - b) < 1.5;
const box = (s) => q(`(()=>{const e=document.querySelector(${JSON.stringify(s)});if(!e)return null;const r=e.getBoundingClientRect();return [r.left,r.top,r.width,r.height].map(x=>Math.round(x*10)/10)})()`);
const foc = () => q(`document.activeElement?.dataset?.focus??""`), has = (s) => q(`!!document.querySelector(${JSON.stringify(s)})`);
const place = async () => JSON.stringify([await box(".home-list"), await box(".hp-pane"), await box(".home-title"), await box(".hp-card")]);
const mouse = async (x, y, press) => { await L.send("Input.dispatchMouseEvent", { type: "mouseMoved", x, y }); await sleep(60); if (press) for (const type of ["mousePressed", "mouseReleased"]) await L.send("Input.dispatchMouseEvent", { type, x, y, button: "left", clickCount: 1 }); await sleep(500); };
const covered = () => q(`(()=>{for(const x of [100,300,500,700,900,944])for(let y=20;y<1080;y+=40){const e=document.elementsFromPoint(x,y),i=e.findIndex(n=>n.closest&&n.closest(".home-list,.home-title")),c=e.findIndex(n=>n.closest&&n.closest(".home-cats,.tb-rail"));if(c<0||(i>=0&&i<c))return false}return true})()`);
const video = () => q(`(()=>{const v=document.querySelector('.hp-card video');return v&&!v.paused&&v.currentTime>0?1:0})()`);
const shot = (n) => L.shot(`${tag}-${n}-${theme === "light" ? "svetlaya" : "temnaya"}.jpg`);
try {
  if (tag === "kolonki" || tag === "krupno") { await q(`document.querySelector('.home-rows [data-focus]').focus()`); await L.key("ArrowDown", 1500); await shot("spisok"); await L.key("ArrowLeft", 800); await shot("kategorii"); const w = await box(".home-cats"), l = await box(".home-list"); ok(tag + ": панель до правого края списка", w[2] >= l[0] + l[2] - .5 && w[2] < l[0] + l[2] + 3, JSON.stringify([w, l])); await L.key("ArrowLeft", 800); await shot("menu-i-kategorii"); await L.close(); process.exit(bad ? 1 : 0); }
  if (!(await foc()).startsWith("ch-")) await q(`document.querySelector('.home-rows [data-focus]').focus()`);
  for (let i = 0; i < 4; i++) await L.key("ArrowDown", 250); await L.key("Enter", 3500); for (let i = 0; i < 3 && await has(".player"); i++) await L.key("Escape", 1500); await sleep(1500);
  const row = await foc(), was = await place(); ok("курсор на канале", row.startsWith("ch-"), row); const live = await video(); ok("канал в окне играет", live, "");
  await shot("spisok");
  await L.key("ArrowLeft", 700); const cat = await foc(); ok("влево: категории, фокус в них", cat.startsWith("g:") && await has(".home-cats.open"), cat);
  await shot("kategorii"); ok("список и картинка на месте", await place() === was, was + " " + await place());
  let b = await box(".home-cats"); ok("категории закрывают колонку списка", near(b[0], 0) && near(b[2], 852 * k) && near(b[3], 1080), JSON.stringify(b)); ok("обрезков списка нет", await covered());
  await L.key("ArrowLeft", 700); ok("влево ещё: меню", (await foc()).startsWith("nav-"), await foc());
  await shot("menu-i-kategorii"); b = await box(".home-cats"); ok("категории не сдвинулись, названия правее меню", near(b[0], 0) && (await box(".home-cat"))[0] >= 84 * k - 1, JSON.stringify(b)); ok("обрезков списка нет, меню и категории", await covered()); ok("экран на месте и под меню", await place() === was);
  await L.key("Escape", 700); ok("назад: сначала меню", !(await has(".tb-rail.open")) && await has(".home-cats.open") && (await foc()).startsWith("g:"), await foc()); b = await box(".home-cats"); ok("категории снова у края", b && near(b[0], 0));
  await L.key("Escape", 700); ok("назад: категории, фокус на канале", !(await has(".home-cats.open")) && await foc() === row, await foc());
  if (after) {
    await L.key("ArrowLeft", 600); await mouse(1500, 900, true); ok("нажатие мимо категорий закрывает и ничего не включает", !(await has(".home-cats.open")) && !(await has(".player")) && await foc() === row, await foc());
    await L.key("ArrowLeft", 600); await L.key("ArrowRight", 600); ok("вправо из категорий: тот же канал", !(await has(".home-cats.open")) && await foc() === row, await foc());
  }
  await q(`document.querySelector('[data-focus="nav-live"]').focus()`); await sleep(700); await shot("menu"); b = await box(".tb-rail"); ok("меню 84 на всю высоту", near(b[0], 0) && near(b[2], 84 * k) && near(b[3], 1080), JSON.stringify(b)); ok("под одним меню экран на месте", await place() === was); ok("под одним меню обрезков нет", await covered());
  if (after) {
    await L.key("ArrowDown", 250); ok("вниз по меню", (await foc()).startsWith("nav-") && await foc() !== "nav-live", await foc()); await L.key("ArrowRight", 600); ok("вправо из меню: тот же канал", !(await has(".tb-rail.open")) && await foc() === row, await foc());
    await q(`document.querySelector('[data-focus="nav-live"]').focus()`); await sleep(500); await mouse(700, 600, true); ok("нажатие мимо меню закрывает и ничего не включает", !(await has(".tb-rail.open")) && !(await has(".player")) && await foc() === row, await foc());
    await mouse(8, 500); ok("мышь у края открывает меню", await has(".tb-rail.open")); await mouse(900, 500); ok("мышь правее меню: меню закрыто, категории можно нажать", !(await has(".tb-rail.open")) && await has(".home-cats.open")); await mouse(1500, 900); ok("мышь ушла: закрыто всё, фокус на канале", !(await has(".home-cats.open")) && await foc() === row, await foc()); await mouse(8, 500); await mouse(600, 700); await L.send("Input.dispatchMouseEvent", { type: "mouseMoved", x: 604, y: 704 }); await sleep(400); await shot("mysh-kategorii"); await sleep(1500); await mouse(1500, 900); ok("мышь задержалась на группе: список прежний", await foc() === row && await q(`document.querySelectorAll(".home-rows [data-focus^=ch-]").length`) > 10 - 3 && !(await has(".home-cats.open")), await foc()); await mouse(8, 500); await mouse(600, 692, true); ok("нажатие мышью выбирает группу", !(await has(".home-cats.open")) && await foc() !== row, await foc()); await mouse(8, 500); await mouse(600, 392, true); await sleep(600); ok("нажатие мышью: снова все каналы", !(await has(".home-cats.open")), await foc()); if (await foc() !== row) { await q(`document.querySelector('[data-focus="${row}"]').focus()`); } await sleep(300);
    await L.key("ArrowDown", 200); await L.key("ArrowUp", 200);
  }
  await q(`document.querySelector('[data-focus="nav-live"]').focus()`); await sleep(500); for (let i = 0; i < 8 && await foc() !== "nav-settings"; i++) await L.key("ArrowDown", 200); await L.key("Enter", 1500); await shot("eshche");
  if (after) {
    b = await box(".st-sheet"); ok("настройки на весь экран", near(b[0], 0) && near(b[2], 1920) && near(b[3], 1080), JSON.stringify(b)); b = await box(".st-sheet-body"); ok("колонка 1040 от 128", near(b[0], 128 * k) && near(b[2], 1040 * k), JSON.stringify(b));
    ok("меню закрыто, фокус на строке", !(await has(".tb-rail.open")) && (await foc()).startsWith("sheet-"), await foc()); ok("позади ничего не нарисовано", await q(`getComputedStyle(document.querySelector('main.content')).visibility`) === "hidden");
    ok(look === "light" ? "канал остановлен" : "канал звучит дальше", !!(await video()) === (look !== "light"));
    ok("под пультом стрелки нет", await q(`getComputedStyle(document.querySelector('.st-sheet-back')).display`) === "none");
    await L.key("ArrowDown", 250); await L.key("ArrowDown", 250); const line = await foc(); await L.key("ArrowLeft", 600); ok("влево: меню поверх настроек", (await foc()) === "nav-settings" && await q(`!!document.elementFromPoint(20,540)?.closest('.tb-rail')`), await foc()); await shot("menu-nad-nastroykami");
    await L.key("Escape", 600); ok("назад из меню: та же строка", await foc() === line && await has(".st-sheet") && !(await has(".tb-rail.open")), await foc()); await L.key("ArrowLeft", 500); await L.key("ArrowRight", 500); ok("вправо из меню: та же строка", await foc() === line, await foc());
  }
  await q(`(()=>{const e=document.querySelector('[data-focus="sheet-appearance"]');e.focus();e.click()})()`); await sleep(1200); await shot("nastroyki");
  if (after) {
    ok("страница, фокус на строке", (await foc()).startsWith("row-"), await foc()); await L.key("Escape", 500); ok("назад: на ту же строку списка", await foc() === "sheet-appearance", await foc());
    await L.key("Enter", 800); await mouse(1000, 500); await mouse(1001, 502); b = await box(".st-sheet-back"); ok("стрелка 56 у мыши", near(b[0], 56 * k) && near(b[1], 28 * k) && near(b[2], 56 * k), JSON.stringify(b)); await shot("strelka");
    await mouse(1700, 600, true); ok("нажатие справа ничего не делает", await has(".st-sheet") && !(await has('[data-focus="sheet-appearance"]'))); await mouse(b[0] + 20, b[1] + 20, true); ok("стрелка: на список", await foc() === "sheet-appearance", await foc());
    await L.key("Escape", 700); ok("назад: каналы, тот же канал", !(await has(".st-sheet")) && !(await has(".tb-rail.open")) && await foc() === row && await place() === was, await foc()); await sleep(2500); ok("канал играет", await video());
    await L.key("ArrowDown", 300); ok("пульт живой", (await foc()).startsWith("ch-") && await foc() !== row, await foc());
    if (tag === "posle") for (const id of ["guide", "kino", "search", "sport"]) if (await has(`[data-focus="nav-${id}"]`)) { await q(`document.querySelector('[data-focus="nav-${id}"]').click()`); await sleep(3000); await q(`document.querySelector('[data-focus="nav-${id}"]').focus()`); await sleep(700); await shot("menu-nad-" + id); }
    ok("без ошибок страницы", L.errors.length === 0, JSON.stringify(L.errors.slice(0, 3)));
  }
} catch (e) { bad++; console.log("ERR", tag, e.stack); await L.shot(tag + "-err.jpg").catch(() => 0); } finally { await L.close(); }
process.exit(bad ? 1 : 0);
