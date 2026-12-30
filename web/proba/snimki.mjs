import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [dist, tag, port] = process.argv.slice(2), now = tag !== "do";
const film = (i, o = {}) => ({ id: `m${i}`, k: "m", n: `Фильм с названием ${i}`, y: 1990 + i % 35, g: [["комедия", "драма", "боевик"][i % 3]], c: ["RU"], m: 90, r: 7 + (i % 20) / 10, v: 500 - i, p: `/p${i}.png`, b: `/b${i}.png`, d: "Герой узнаёт правду о своём прошлом и отправляется в долгий путь.", s: "studios", o: [`s${i % 6}`], x: [`a${i % 5}`, `h${i % 5}`, `k${i % 5}`], u: [`http://127.0.0.1:${port}/v/${i}.mp4`], ...o });
const films = Array.from({ length: 120 }, (_, i) => film(i)); films[1] = film(1, { id: "s1", k: "s", n: "Сериал", u: [1, 2, 3, 4, 5].map((x) => `http://127.0.0.1:${port}/v/${x}.mp4`) }); films[5] = film(5, { b: null });
const sets = []; for (const [k, l] of [["a", "universe"], ["h", "theme"], ["k", "show"]]) for (let i = 0; i < 5; i++) sets.push([`${k}${i}`, `Подборка ${k}${i}`, l]);
fs.writeFileSync("v1.json", JSON.stringify({ since: 1980, top: ["m9", "s1", "m2", "m3", "m5", "m6", "m7", "m8", "m10", "m11"], films, studios: [0, 1, 2, 3, 4, 5].map((i) => [`s${i}`, `Студия ${i}`, ""]), sets, tubes: [{ id: "UCx", n: "Канал", c: 500, v: Array.from({ length: 24 }, (_, i) => [`abcdefgh${100 + i}`, `Ролик ${i}`, 600 + i, "2026-10"]) }] })); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
let bad = 0; const ok = (name, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", tag, name, more); };
async function run(theme, look, mobile) {
  const n = `${theme === "dark" ? "temnaya" : "svetlaya"}-${look === "lite" ? "lyogkiy" : "polnyy"}${mobile ? "-telefon" : ""}`;
  const L = await lab({ dist, N: 60, port: +port, boot: 8000, set: { theme, filmTrailer: false }, seedExtra: `localStorage.setItem("skmate.look",${JSON.stringify(look === "lite" ? "light" : "full")});`, ...(mobile ? { mobile: true, w: 412, h: 892, ua: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36" } : {}) });
  const q = L.ev, has = (s) => q(`!!document.querySelector(${JSON.stringify(s)})`), until = async (s, ms = 12000) => { for (let i = 0; i < ms / 100; i++) { if (await has(s)) return true; await sleep(100); } return false; };
  const box = (s) => q(`(()=>{const r=document.querySelector(${JSON.stringify(s)})?.getBoundingClientRect();return r?[r.left,r.top,r.width,r.height].map(Math.round).join():null})()`);
  const shot = (name) => L.shot(`${tag}-${name}-${n}.jpg`), focus = (f) => q(`document.querySelector('[data-focus="${f}"]')?.focus()`), click = (s) => q(`document.querySelector(${JSON.stringify(s)})?.click()`);
  try {
    await click('[data-focus="nav-kino"]'); await until(".kn-card", 15000); await sleep(3000);
    if (mobile) {
      await shot("mediateka");
      if (look === "lite" && now) { const ids = await q(`Array.from(document.querySelectorAll("[data-focus^=kn-sh-]")).map(x=>x.dataset.focus).join()`); ok(`${n}: лента рядов`, ids.split(",").length > 3, ids); for (const k of ids.split(",").filter((x) => /sets|studios|sagas/.test(x))) { await click(`[data-focus="${k}"]`); await sleep(1500); await shot(`ryad-${k}`); } await click(`[data-focus="${ids.split(",")[0]}"]`); await sleep(800); ok(`${n}: сетка`, await has(".kn-shelf .kn-grid .kn-card")); }
      await click(".kn-card.kn-v, .kn-card.kn-t"); await until(".film"); await sleep(2500); await shot("film");
      ok(`${n}: без ошибок страницы`, L.errors.length === 0, JSON.stringify(L.errors.slice(0, 2))); return;
    }
    await focus("kn-top-f:kino:m9"); await L.key("ArrowRight", 1200); ok(`${n}: рамка фокуса`, (await q(`getComputedStyle(document.activeElement.querySelector(".kn-pic")||document.body).boxShadow`)).indexOf("7px") > 0, await L.focus()); await shot("mediateka");
    const rows = await q(`Array.from(document.querySelectorAll(".kn-row")).map(x=>x.className.replace("kn-row ","")+":"+x.offsetHeight).join()`); console.log(tag, n, "ряды", rows);
    for (const [k, s] of [["podborki", ".kn-row.kn-f"], ["studii", ".kn-row.kn-s"], ["plitki", ".kn-row.kn-c"], ["kanal", ".kn-row.kn-w"], ["bolshie", ".kn-row.kn-b"]]) if (await has(s)) { await q(`document.querySelector("${s}").scrollIntoView({block:"start"})`); await sleep(1800); if (k === "kanal") { await q(`(()=>{const a=document.querySelector("${s} .kn-all");a&&a.focus()})()`); await sleep(900); } else { await q(`document.querySelector("${s} .kn-card")?.focus()`); await L.key("ArrowRight", 600); } await shot(k); }
    for (const [k, id] of [["film", "m9"], ["film-bez-kadra", "m5"], ["serial", "s1"]]) {
      await q(`document.querySelector(".kn-page").scrollTop=0`); await sleep(900); await focus(`kn-top-f:kino:${id}`); await sleep(200); await L.key("Enter", 300); ok(`${n}: ${k} открылся`, await until(".film")); await sleep(2500); ok(`${n}: ${k} фокус на Смотреть`, /^vd-play/.test(await L.focus()), await L.focus()); await shot(k);
      if (look === "lite" && now) console.log(tag, n, k, "кадр", await box(".film-art"), "текст", await box(".film-text"), "постер", await box(".film-poster"));
      if (k !== "film-bez-kadra") { await L.key("ArrowDown", 900); await shot(`${k}-nizhe`); console.log(tag, n, k, "после вниз", await L.focus()); }
      await L.key("Escape", 900);
    }
    // Плеер: эфир, полоса, список, категории, меню.
    await click('[data-focus="nav-live"]'); await sleep(2500); for (let i = 0; i < 5 && !(await has(".player.pv")); i++) await L.key("Enter", 1800);
    ok(`${n}: плеер открылся`, await has(".player.pv")); await L.key("Enter", 1500); await shot("pleer");
    for (let i = 0; i < 4 && (await has(".tb-hud:not(.out)")); i++) await L.key("Escape", 900);
    if (!(await has(".tp"))) await L.key("ArrowLeft", 1500); if (!(await has(".tp"))) await L.key("Enter", 1500);
    ok(`${n}: список открылся`, await has(".tp-list")); await shot("spisok");
    const was = [await box(".tp-list"), await box(".tp-hole"), await box(".tp-under"), await box(".pv-video, .player video")].join(" | ");
    await L.key("ArrowLeft", 1200); await shot("kategorii"); const cats = [await box(".tp-list"), await box(".tp-hole"), await box(".tp-under"), await box(".pv-video, .player video")].join(" | "); console.log(tag, n, "категории", await box(".tp-cats"), await L.focus(), was, "->", cats);
    if (now) { ok(`${n}: категории ничего не двигают`, was === cats); ok(`${n}: фокус в категориях`, /^pg:/.test(await L.focus())); }
    await L.key("ArrowLeft", 1200); await shot("menyu"); const menu = [await box(".tp-list"), await box(".tp-hole"), await box(".tp-under"), await box(".pv-video, .player video")].join(" | "); console.log(tag, n, "меню", await box(".tp-rail"), await box(".tp-cats"), await L.focus());
    if (now) { ok(`${n}: меню ничего не двигает`, was === menu); ok(`${n}: фокус в меню`, /^pr-/.test(await L.focus())); await L.key("ArrowRight", 700); ok(`${n}: вправо в категории`, /^pg:/.test(await L.focus()), await L.focus()); await L.key("Escape", 700); ok(`${n}: назад в список`, /^pc-/.test(await L.focus()), await L.focus());
      await L.key("ArrowLeft", 700); await click(".tp-away"); await sleep(500); ok(`${n}: нажатие рядом закрывает`, !(await has(".tp-cats")) && /^pc-/.test(await L.focus()), await L.focus()); }
    for (let i = 0; i < 5 && (await has(".player.pv")); i++) await L.key("Escape", 900);
    await click('[data-focus="nav-guide"]'); await sleep(3500); await shot("programma");
    await click('[data-focus="nav-search"]'); await sleep(1500); await shot("poisk");
    ok(`${n}: без ошибок страницы`, L.errors.length === 0, JSON.stringify(L.errors.slice(0, 3)));
  } catch (e) { bad++; console.log(tag, n, "ERR", e.stack); await shot("err").catch(() => 0); } finally { await L.close(); }
}
for (const t of ["dark", "light"]) await run(t, "full"); await run("dark", "full", true); await run("light", "full", true);
if (now) { for (const t of ["dark", "light"]) await run(t, "lite"); await run("dark", "lite", true); await run("light", "lite", true); }
process.exit(now && bad ? 1 : 0);
