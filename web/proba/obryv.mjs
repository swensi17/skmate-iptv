import fs from "node:fs"; import { lab, sleep } from "./lab.mjs";
/* Ролик прервался посреди, ложный конец, настоящий конец; Rutube на телевизоре. node obryv.mjs <dist> <tag> <port> <old> */
const [dist, tag, port, old] = process.argv.slice(2); let bad = 0; const ok = (n, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", tag, n, more); };
const keys = ["errA0000001", "finA0000002", "oneA0000003", "real0000004", "norm0000005", "norm0000006"], RT = (i) => "https://rutube.ru/play/embed/" + i.toString(16).padStart(32, "0");
const v = keys.map((k, i) => [k, `Ролик ${i}`, 600, "2026-12"]);
const film = (i, o = {}) => ({ id: `m${i}`, k: "m", n: `Фильм ${i}`, y: 2010, g: ["комедия"], c: ["RU"], m: 90, r: 7, v: 500 - i, p: `/p${i}.png`, b: `/b${i}.png`, d: "", s: "studios", ...o });
const films = Array.from({ length: 40 }, (_, i) => film(i, i < 30 ? { l: ["web:" + RT(i + 1)] } : { s: "world", u: [`http://127.0.0.1:${port}/v/${i}.mp4`] }));
fs.writeFileSync("v1.json", JSON.stringify({ since: 1980, top: films.map((f) => f.id), films, tubes: [{ id: "UC1", n: "Канал", c: v.length, v }] })); fs.writeFileSync("version", JSON.stringify({ v: "1" }));
for (const x of ["0", "all"]) fs.writeFileSync(`tube-UC1-${x}.json`, JSON.stringify({ c: v.length, v }));
const L = await lab({ dist, N: 20, guide: false, port: +port, boot: 7000, cpu: 2, seedExtra: old === "1" ? "delete window.IntersectionObserver;" : "" });
const q = L.ev, has = (s) => q(`!!document.querySelector(${JSON.stringify(s)})`), until = async (s, ms = 15000) => { for (let i = 0; i < ms / 100; i++) { if (await has(s)) return true; await sleep(100); } return false; };
const st = async () => JSON.parse(await q(`(()=>{const v=document.querySelector('.player video');return JSON.stringify({t:v?Math.round(v.currentTime):-1,src:(document.querySelector('.site iframe')||{}).src,err:(document.querySelector('.pv-error-title')||{}).textContent,next:!!document.querySelector('[data-focus="vod-next-now"]'),f:document.activeElement?.dataset?.focus})})()`));
try {
  await q(`document.querySelector('[data-focus="nav-kino"]').click()`); await until(".kn-row .kn-card"); await sleep(1500); await L.shot(`${tag}-tv.jpg`);
  const cards = JSON.parse(await q(`JSON.stringify(Array.from(document.querySelectorAll(".kn-card")).map(x=>x.dataset.focus))`)); const rows = JSON.parse(await q(`(async()=>{const p=document.querySelector(".kn-page"),m=[];for(let y=0;y<=p.scrollHeight;y+=400){p.scrollTop=y;await new Promise(r=>setTimeout(r,500));Array.from(document.querySelectorAll(".kn-row")).forEach((x,i)=>{m[i]=Math.max(m[i]||0,x.querySelectorAll(".kn-card, [data-focus]").length)})}p.scrollTop=0;await new Promise(r=>setTimeout(r,800));return JSON.stringify(m)})()`));
  ok("rutube не показан", !cards.some((x) => { const m = /:m(\d+)$/.exec(x || ""); return m && +m[1] < 30; }), `${cards.length} карточек, ряды ${rows}`); ok("пустых рядов нет", rows.length > 0 && rows.every((n) => n > 0));
  const go = async (k) => { for (let i = 0; i < 8 && await has(".player"); i++) await L.key("Escape", 800); await until(`[data-focus*="tube-${k}"]`); await q(`document.querySelector('[data-focus*="tube-${k}"]').focus()`); for (let i = 0; i < 5 && !(await has(".player")); i++) await L.key("Enter", 1500); };
  for (const [k, n] of [[keys[0], "ошибка на 60 из 600"], [keys[1], "ложный конец на 60"]]) {
    await go(k); ok(`${n}: сообщение`, await until(".pv-error-title", 40000)); await sleep(9000); const a = await st(); await L.shot(`${tag}-${k.slice(0, 3)}.jpg`);
    ok(`${n}: тот же ролик, открыт дважды, следующий не включён`, (a.src || "").includes(k) && L.opened[k] === 2 && !a.next && a.err && a.f === "vod-retry", JSON.stringify([a, L.opened[k]]));
  }
  await go(keys[2]); await sleep(22000); let a = await st(); ok("обрыв один раз: пошёл дальше с того же места", (a.src || "").includes(keys[2]) && L.opened[keys[2]] === 2 && a.t > 100 && !a.err, JSON.stringify([a, L.opened[keys[2]]]));
  await go(keys[3]); ok("настоящий конец: карточка следующего", await until('[data-focus="vod-next-now"]', 60000)); await L.shot(`${tag}-konec.jpg`); await sleep(9000); a = await st(); ok("следующий пошёл сам", (a.src || "").includes(keys[4]) || (a.src || "").includes(keys[5]), JSON.stringify(a));
  // Через минуту после запуска плеер Rutube спрошен тайком и ответил: фильмы на месте.
  for (let i = 0; i < 8 && await has(".player"); i++) await L.key("Escape", 800);
  let on = ""; for (let i = 0; i < 90 && on[0] !== "1"; i++) { on = await q(`localStorage.getItem("skmate.rutubePlays.v1")||""`); await sleep(1000); } await sleep(2500);
  const all = JSON.parse(await q(`JSON.stringify(Array.from(document.querySelectorAll(".kn-card")).map(x=>x.dataset.focus))`)); ok("rutube ответил: фильмы показаны", on[0] === "1" && all.some((x) => { const m = /:m(\d+)$/.exec(x || ""); return m && +m[1] < 30; }), `${on} ${all.length}`);
  ok("скрытая рамка убрана", !(await q(`!!document.querySelector('body > iframe')`)), await L.focus()); await L.shot(`${tag}-rutube.jpg`);
  ok("без ошибок страницы", L.errors.length === 0, JSON.stringify(L.errors.slice(0, 3)));
} catch (e) { bad++; console.log(tag, "ERR", e.stack); await L.shot(tag + "-err.jpg").catch(() => 0); } finally { await L.close(); }
process.exit(bad ? 1 : 0);
