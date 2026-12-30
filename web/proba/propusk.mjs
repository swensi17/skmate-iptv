import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
const [dist, tag, port, old] = process.argv.slice(2);
const film = (i, o = {}) => ({ id: `m${i}`, k: "m", n: `Фильм ${i}`, y: 1990 + i, g: ["комедия"], c: ["RU"], m: 90, r: 7, v: 500 - i, p: `/p${i}.png`, b: `/b${i}.png`, d: "Описание.", s: "world", u: [`http://127.0.0.1:${port}/v/${i}.mp4`], ...o });
const key = (n) => `abcdefghi${String(n).padStart(2, "0")}`, RT = "https://rutube.ru/play/embed/" + "a".repeat(32);
const films = Array.from({ length: 30 }, (_, i) => film(i));
films[1] = film(1, { id: "s1", k: "s", n: "Сериал", u: [1, 2, 3].map((x) => `http://127.0.0.1:${port}/v/${x}.mp4`) });
films[2] = film(2, { u: undefined, yt: [key(2)] }); films[3] = film(3, { u: undefined, yt: [key(3)], rt: ["web:" + RT] });
fs.writeFileSync("v1.json", JSON.stringify({ since: 1980, top: ["m9", "s1", "m2", "m3", "m5", "m6"], films })); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
const m = (d, k = "intro") => JSON.stringify({ d, s: [[0, 20, k]] });
fs.writeFileSync("skip-movie-9.json", m(0)); fs.writeFileSync("skip-tv-1-1-1.json", m(0)); fs.writeFileSync(`skip-yt-${key(2)}.json`, m(60)); fs.writeFileSync(`skip-yt-${key(3)}.json`, m(60));
let bad = 0; const ok = (name, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", tag, name, more); };
async function run(mode, ids, rut) {
  const L = await lab({ dist, N: 20, guide: false, port: +port, boot: 7000, set: { skipParts: mode }, seedExtra: (old === "1" ? "delete window.IntersectionObserver;" : "") + (rut ? `localStorage.setItem("skmate.tubeClosed.v1",String(Date.now()+36e5));localStorage.setItem("skmate.rutubePlays.v1","1:"+Date.now());` : "") });
  const q = L.ev, has = (s) => q(`!!document.querySelector(${JSON.stringify(s)})`), until = async (s, ms = 12000) => { for (let i = 0; i < ms / 100; i++) { if (await has(s)) return true; await sleep(100); } return false; };
  const st = async () => JSON.parse(await q(`(()=>{const v=document.querySelector('.player video');return JSON.stringify({t:v?+v.currentTime.toFixed(1):-1,p:v?v.paused:null,s:!!document.querySelector('.vod-skips'),h:!!document.querySelector('.tb-hud:not(.out)'),f:document.activeElement?.dataset?.focus??"",pl:!!document.querySelector('.player')})})()`));
  const to = async (t) => { await q(`document.querySelector('.player video').currentTime=${t}`); await sleep(1500); };
  const again = async () => { await to(45); await to(1); await until(".vod-skips", 6000); await sleep(200); };
  try {
    for (const id of ids) {
      const n = `${mode} ${rut ? "rutube" : id}`;
      await q(`document.querySelector('[data-focus="nav-kino"]').click()`); await until(`[data-focus="kn-top-f:kino:${id}"]`); await sleep(1200);
      await q(`document.querySelector('[data-focus="kn-top-f:kino:${id}"]').focus()`); for (let i = 0; i < 5 && !(await has(".player")); i++) await L.key("Enter", 1800);
      ok(`${n}: кнопки пришли`, await until(".vod-skips", 20000)); await sleep(200);
      let a = await st(); ok(`${n}: фокус на пропуске${a.h ? ", панель видна" : ""}`, a.f === "vod-skip", JSON.stringify(a)); await L.shot(`${tag}-${mode}-${rut ? "rutube" : id}.jpg`);
      if (mode === "auto") { await sleep(6500); a = await st(); ok(`${n}: ушёл сам`, a.t > 20 && !a.p && !a.s, JSON.stringify(a)); }
      else {
        await L.key("Enter", 900); a = await st(); ok(`${n}: ОК пропустил без паузы`, a.t >= 20 && !a.p && !a.s, JSON.stringify(a));
        await sleep(6000); await again(); a = await st(); ok(`${n}: без панели фокус на пропуске`, a.f === "vod-skip" && a.s && !a.h, JSON.stringify(a));
        await L.key("ArrowRight", 250); a = await st(); ok(`${n}: вправо Смотреть`, a.f === "vod-watch" && a.t < 12, JSON.stringify(a)); await L.key("ArrowLeft", 250); a = await st(); ok(`${n}: влево Пропустить`, a.f === "vod-skip" && a.t < 12, JSON.stringify(a));
        await L.key("ArrowRight", 250); await L.key("Enter", 900); a = await st(); ok(`${n}: Смотреть убирает`, !a.s && !a.p && a.t < 16 && a.pl, JSON.stringify(a));
        await again(); await L.key("Escape", 700); a = await st(); ok(`${n}: Назад убирает`, !a.s && !a.p && a.pl, JSON.stringify(a));
        await again(); await L.key("ArrowDown", 600); a = await st(); ok(`${n}: вниз в панель`, a.s && a.h && a.f === "vod-play", JSON.stringify(a)); await L.shot(`${tag}-${mode}-${rut ? "rutube" : id}-panel.jpg`);
        await L.key("Enter", 700); a = await st(); ok(`${n}: в панели ОК ставит паузу`, a.p === true, JSON.stringify(a));
      }
      for (let i = 0; i < 6 && await has(".player"); i++) await L.key("Escape", 800); await q(`document.querySelector('[data-focus="nav-live"]')?.click()`); await sleep(900);
    }
    if (mode === "ask" && !rut) {
      const byText = (s, t) => q(`(()=>{const e=Array.from(document.querySelectorAll(${JSON.stringify(s)})).find(x=>x.textContent.indexOf(${JSON.stringify(t)})>=0);if(e){e.focus();e.click()}return !!e})()`);
      await q(`document.querySelector('[data-focus="nav-settings"]').click()`); await sleep(1200); await byText("[data-focus]", "Плейлисты"); await sleep(900); if (!(await has('[data-focus="pl-1"]'))) { await byText(".st-sheet [data-focus]", "Плейлисты"); await sleep(900); }
const press = async (sel, t) => { await q(`(()=>{const e=Array.from(document.querySelectorAll(${JSON.stringify(sel)})).find(x=>x.textContent.indexOf(${JSON.stringify(t)})>=0);if(e)e.focus()})()`); await L.key("Enter", 1000); };
for (let i = 0; i < 4 && !(await has(".pe-dialog")); i++) { if (await q(`Array.from(document.querySelectorAll("[data-focus]")).some(x=>x.textContent.trim()==="Изменить")`)) await press("[data-focus]", "Изменить"); else await press('[data-focus="pl-1"]', ""); }
      for (const f of ["pe-name", "pe-url"]) {
        const box = () => q(`(()=>{const r=document.querySelector('[data-focus="${f}"]')?.closest('.in-field, .entry-row, button')?.getBoundingClientRect();return r?[Math.round(r.top),Math.round(r.bottom)]:null})()`);
        await q(`document.querySelector('[data-focus="${f}"]')?.focus()`); const was = await box(); await L.key("Enter", 700); const up = await box(); await L.shot(`${tag}-${f}.jpg`);
        ok(`поле ${f} над клавиатурой`, !!up && up[1] <= 470 && up[0] >= 0, JSON.stringify([was, up])); await L.key("Escape", 700); const back = await box(); ok(`поле ${f} вернулось`, JSON.stringify(back) === JSON.stringify(was), JSON.stringify(back));
      }
    }
    ok(`${mode}: без ошибок страницы`, L.errors.length === 0, JSON.stringify(L.errors.slice(0, 3)));
  } catch (e) { bad++; console.log(tag, "ERR", e.stack); await L.shot(tag + "-err.jpg").catch(() => 0); } finally { await L.close(); }
}
await run("ask", ["m9", "s1", "m2"]); await run("ask", ["m3"], true); await run("auto", ["m2"]);
process.exit(bad ? 1 : 0);
