// node film.mjs <сборка> <порт> : возврат из фильма на ту же карточку, и после захода в другой раздел
import { lab, sleep } from "./lab.mjs";
const [dist, port] = process.argv.slice(2), L = await lab({ dist, port: +port, cpu: 1 }), q = L.ev;
let bad = 0; const ok = (n, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", "фильм", n, more); };
const foc = () => q(`(document.activeElement&&document.activeElement.dataset&&document.activeElement.dataset.focus)||""`);
const until = async (js, what) => { for (let i = 0; i < 200; i++) { if (await q(js)) return; await sleep(100); } throw new Error("не дождались: " + what); };
const film = `!!document.querySelector("main.film-on")`, go = async (id) => { await q(`(()=>{const e=document.querySelector('[data-focus="nav-${id}"]');e.focus();e.click();return 0})()`); };
const top = () => q(`Math.round(document.querySelector(".kn-page").scrollTop)`);
try {
  await until(`!!document.querySelector('[data-focus="nav-kino"]')`, "меню"); await sleep(2500); await go("kino"); await until(`!!document.querySelector(".kn-row .kn-card")`, "медиатека"); await sleep(1500);
  for (const [r, c] of [[1, 2], [4, 3], [9, 1]]) {
    await q(`(()=>{document.querySelectorAll(".kn-row")[${r}].scrollIntoView();return 0})()`); await until(`document.querySelectorAll(".kn-row")[${r}].querySelectorAll(".kn-card").length>${c}`, "ряд " + r);
    await q(`(()=>{document.querySelectorAll(".kn-row")[${r}].querySelectorAll(".kn-card")[${c}].focus();return 0})()`); await sleep(900); const id = await foc(), at = await top();
    await L.key("Enter", 300); if (!(await q(film))) { await sleep(1500); if (!(await q(film))) { console.log("   ряд " + r + " не с фильмами: " + id); await L.key("Escape", 900); continue; } }
    await sleep(900); await L.key("Escape", 1200); ok(`ряд ${r}: назад на ту же карточку`, await foc() === id && !(await q(film)), id + " / " + await foc()); ok(`ряд ${r}: место прокрутки то же`, Math.abs(await top() - at) < 3, at + " / " + await top());
    await L.key("ArrowRight", 400); ok(`ряд ${r}: пульт живой`, await foc() !== id, await foc()); await L.key("ArrowLeft", 400); ok(`ряд ${r}: и обратно`, await foc() === id, await foc());
    await L.key("Enter", 300); await until(film, "фильм ещё раз"); await sleep(700); await go("live"); await until(`!!document.querySelector('.home-on [data-focus^="ch-"]')`, "каналы"); await sleep(1000); ok(`ряд ${r}: другой раздел не под фильмом`, !(await q(film)));
    await go("kino"); await until(`!!document.querySelector(".kn-row .kn-card")`, "медиатека снова"); await sleep(2000); ok(`ряд ${r}: после другого раздела та же карточка`, await foc() === id && !(await q(film)), id + " / " + await foc());
    await L.key("Enter", 300); await until(film, "фильм после раздела"); await sleep(900); await L.key("Escape", 1200); ok(`ряд ${r}: и снова назад на неё`, await foc() === id, id + " / " + await foc());
    await go("live"); await until(`!!document.querySelector('.home-on [data-focus^="ch-"]')`, "каналы"); await sleep(1000); await go("kino"); await until(`!!document.querySelector(".kn-row .kn-card")`, "медиатека"); await sleep(2000); ok(`ряд ${r}: фильм закрыт, другой раздел, медиатека: та же карточка`, await foc() === id && !(await q(film)), id + " / " + await foc());
  }
  await L.shot("film-nazad.jpg"); ok("без ошибок страницы", L.errors.length === 0, JSON.stringify(L.errors.slice(0, 2)));
} catch (e) { bad++; console.log("ERR", e.stack); await L.shot("film-err.jpg").catch(() => 0); } finally { await L.close(); }
process.exit(bad ? 1 : 0);
