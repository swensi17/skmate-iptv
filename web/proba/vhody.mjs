import { lab, sleep } from "./lab.mjs";
const [dist, tag, port, old] = process.argv.slice(2);
const L = await lab({ dist, N: 60, guide: true, port: +port, boot: 7000, seedExtra: old === "1" ? "delete window.IntersectionObserver;" : "", set: { preview: false, liveKeys: { up: "sa_settings_live_key_action_pause" } } });
let bad = 0;
const ok = (name, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", tag, name, more); };
const q = L.ev, live = () => L.n.live[L.n.live.length - 1];
const has = (s) => q(`!!document.querySelector(${JSON.stringify(s)})`);
const until = async (s, ms = 6000) => { for (let i = 0; i < ms / 100; i++) { if (await has(s)) return true; await sleep(100); } return false; };
const click = async (f, ms = 1500) => { const got = await until(`[data-focus="${f}"]`); if (got) await q(`document.querySelector('[data-focus="${f}"]').click()`); await sleep(ms); return got; };
const press = async (f, ms = 1500) => { const got = await until(`[data-focus="${f}"]`); if (got) await q(`document.querySelector('[data-focus="${f}"]').focus()`); await sleep(100); await L.key("Enter", ms); return got; };
const mark = () => q(`(()=>{const m=document.querySelector('.pv-paused');return [!!document.querySelector('.tb-hud:not(.out)'),!!m,!!m&&getComputedStyle(m).display!=="none"].join()})()`);
const tiles = async () => { await L.key("Escape", 100); if (!(await has(".player"))) return; };
const showTiles = async () => { for (let i = 0; i < 4 && !(await has('[data-focus="tb-guide"]')); i++) await L.key(i ? "ArrowDown" : "Enter", 500); return has('[data-focus="tb-guide"]'); };
const name = () => q(`document.querySelector('.tb-title')?.textContent ?? ''`);
try {
  await until('[data-focus^="ch-"]'); await q(`document.querySelectorAll('[data-focus^="ch-"]')[5].focus()`); await L.key("Enter", 2500);
  ok("канал открыт", await has(".player")); const first = live();
  await sleep(6000);
  // pause mark
  await L.key("ArrowUp", 900); let m = await mark(); ok("пауза с панелью: значка не видно", m === "true,true,false", m); await L.shot(tag + "-panel.jpg");
  await L.key("Escape", 900); m = await mark(); ok("панель убрана: значок виден", m === "false,true,true", m); await L.shot(tag + "-znachok.jpg");
  await L.key("ArrowUp", 900);
  // the entries from the bottom row
  for (const [id, seen] of [["tb-guide", ".gd"], ["tb-search", ".sr"], ["tb-library", ".kn-page,.kn,.kino"]]) {
    await L.key("Escape", 700);
    ok(`снизу ${id}: ряд`, await showTiles()); await press(id, 2500);
    ok(`снизу ${id}: открыт`, !(await has(".player")) && (await has(seen)));
    let n = 0; while (n < 4 && !(await has(".player"))) { await L.key("Escape", 1200); n++; }
    await sleep(1500); ok(`снизу ${id}: назад в эфир`, (await has(".player")) && live() === first, `нажатий ${n}, канал ${live()}`);
  }
  // the same from the side
  for (const id of ["pr-guide", "pr-search"]) {
    await sleep(5500); await L.key("ArrowLeft", 900); await L.key("ArrowLeft", 600); await L.key("ArrowLeft", 600);
    ok(`сбоку ${id}: меню`, await click(id, 2500)); ok(`сбоку ${id}: открыт`, !(await has(".player")));
    let n = 0; while (n < 4 && !(await has(".player"))) { await L.key("Escape", 1200); n++; }
    await sleep(1500); ok(`сбоку ${id}: назад в эфир`, (await has(".player")) && live() === first, `нажатий ${n}, канал ${live()}`);
  }
  await showTiles(); await press("tb-settings", 1500); ok("снизу настройки поверх", (await has(".player")) && (await has("[data-modal]"))); await L.shot(tag + "-nastroiki.jpg"); await L.key("Escape", 1200); ok("настройки: назад в эфир", (await has(".player")) && !(await has("[data-modal]")));
  // out, and the search from the menu
  for (let i = 0; i < 4 && await has(".player"); i++) await L.key("Escape", 1000);
  await click("nav-search", 1200); await click("sr-field", 600);
  await q(`(()=>{const i=document.querySelector('.sr-field input');const set=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;set.call(i,'номер 1');i.dispatchEvent(new Event('input',{bubbles:true}))})()`); await sleep(1500);
  const rows = await q(`Array.from(document.querySelectorAll('[data-focus^="sr-c"]')).map(e=>e.dataset.focus)`);
  await q(`document.querySelectorAll('[data-focus^="sr-c"]')[2].focus()`); const was = L.n.live.length; await sleep(2500);
  ok("поиск: канал под курсором не включается", L.n.live.length === was && !(await has(".sr video")), `строк ${rows.length}`); await L.shot(tag + "-poisk.jpg");
  await L.key("Enter", 2500); ok("поиск: OK включает", (await has(".player")) && L.n.live.length > was, `канал ${live()}`);
  await sleep(5500); await L.key("ArrowLeft", 1500);
  const at = await q(`document.activeElement.innerText.replace(/\\s+/g,' ')`), panel = await q(`Array.from(document.querySelectorAll('[data-focus^="pc-"]')).map(e=>(/номер (\\d+)/.exec(e.innerText)||[])[1]).join()`), title = await q(`document.querySelector('.tp')?.getAttribute('aria-label')`);
  ok("список после поиска: на играющем", new RegExp(`номер ${live()} `).test(at), `${title}: ${at.slice(0, 40)}`); ok("список после поиска: категория канала", panel.split(",").every((x) => +x % 30 === live() % 30) || panel.split(",").length > rows.length, panel); await L.shot(tag + "-spisok.jpg");
  await L.key("Escape", 900); await L.key("ArrowDown", 3000); const now = live(); await sleep(5500);
  for (let i = 0; i < 4 && await has(".player"); i++) await L.key("Escape", 1200);
  ok("назад из канала: поиск", await has(".sr")); console.log(tag, "играл", now, "| строка", await L.focus());
  // the search from under the picture, another channel by OK, and the channels screen after it (#6506)
  await L.key("Enter", 2500); const from = live(); await sleep(5500); await showTiles(); await press("tb-search", 2000); await click("sr-field", 600);
  await q(`(()=>{const i=document.querySelector('.sr-field input');Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(i,'номер 2');i.dispatchEvent(new Event('input',{bubbles:true}))})()`); await sleep(1500);
  await q(`document.querySelectorAll('[data-focus^="sr-c"]')[3].focus()`); await L.key("Enter", 2500); const found = live(); ok("нижний поиск: другой канал", found !== from, `${from} -> ${found}`);
  await sleep(5500); await L.key("ArrowLeft", 1500); const p2 = await L.focus(); ok("нижний поиск: список в плеере на играющем", new RegExp(`номер ${found} `).test(p2), p2);
  for (let i = 0; i < 5 && await has(".player"); i++) await L.key("Escape", 1500);
  await sleep(800); const s2 = await L.focus(); ok("нижний поиск: из канала назад в поиск, на канал", /^sr-c/.test(s2) && new RegExp(`номер ${found} `).test(s2), s2);
  for (let i = 0; i < 4 && await has(".sr"); i++) await L.key("Escape", 1500);
  ok("нижний поиск: дальше назад не в плеер", !(await has(".player"))); await sleep(800); const l2 = await L.focus(); ok("нижний поиск: список каналов на играющем", /^ch-/.test(l2) && new RegExp(`номер ${found} `).test(l2), l2); await L.shot(tag + "-kanaly.jpg");
  ok("без ошибок страницы", L.errors.length === 0, JSON.stringify(L.errors.slice(0, 3)));
} catch (e) { bad++; console.log(tag, "ERR", e.stack, await L.focus().catch(() => "")); await L.shot(tag + "-err.jpg").catch(() => 0); } finally { await L.close(); }
process.exit(bad ? 1 : 0);
