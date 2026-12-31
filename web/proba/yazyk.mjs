// Снимки с настоящими постерами: node nast.mjs <dist> <do|posle> <port>. Каталог v1.json берётся с публичного адреса.
import { lab, sleep } from "./labn.mjs";
const [dist, tag, port] = process.argv.slice(2); let bad = 0; const ok = (n, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", tag, n, more); };
for (const [lang, theme] of [["ar", "dark"], ["ru", "light"], ["ar", "light"]]) { const look = "full";
  const n = `${lang}-${theme === "light" ? "svetlaya" : "tyomnaya"}`;
  const L = await lab({ dist, N: 60, port: +port, boot: 8000, set: { theme, language: lang, filmTrailer: false }, seedExtra: `localStorage.setItem("skmate.look","${look}");` }), q = L.ev, has = (s) => q(`!!document.querySelector(${JSON.stringify(s)})`);
  const until = async (s) => { for (let i = 0; i < 150; i++) { if (await has(s)) return true; await sleep(100); } return false; }, shot = (x) => L.shot(`${tag}-${x}-${n}.jpg`), box = (s) => q(`(()=>{const r=document.querySelector(${JSON.stringify(s)})?.getBoundingClientRect();return r?[r.left,r.top,r.width,r.height].map(Math.round).join():null})()`);
  try {
    await q(`document.querySelector('[data-focus="nav-kino"]').click();0`); await until(".kn-row .kn-card"); await sleep(5000); await q(`document.querySelector(".kn-page").scrollTop=0;document.querySelector(".kn-row .kn-card").focus();0`); await sleep(1500); await L.key(lang === "ar" ? "ArrowLeft" : "ArrowRight", 3000); await shot("mediateka"); console.log(tag, n, "корень", await q(`document.documentElement.dir+" "+document.documentElement.lang+" второй ряд карточек: "+Array.prototype.indexOf.call(document.activeElement.parentElement.children,document.activeElement)`)); console.log(tag, n, await L.focus());
    const row = (c) => q(`!!document.activeElement.closest(${JSON.stringify(c)})`), names = []; let films = 0, sets = 0;
    for (let i = 0; i < 46 && !(films && sets); i++) {
      names.push(await q(`(document.activeElement.closest(".kn-row")||{className:"?"}).className+" "+((document.activeElement.closest(".kn-row")||{dataset:{}}).dataset.row||"")`));
      if (!films && await row(".kn-row.kn-t, .kn-row.kn-v, .kn-row.kn-b")) { films = 1; for (const k of ["film", "film2"]) { await L.key("Enter", 6000); ok(k, await has(".film"), await L.focus()); await shot(k); await L.key("ArrowDown", 1500); await shot(`${k}-nizhe`); await L.key("Escape", 1500); await L.key("ArrowRight", 600); } }
      if (!sets && await row(".kn-row.kn-f")) { sets = 1; await sleep(5000); await shot("podborki"); console.log(tag, n, "плитка", await box(".kn-card.kn-f:focus .kn-pic"), await box(".kn-card.kn-f:focus .f1"), await box(".kn-card.kn-f:focus .f0"), await box(".kn-card.kn-f:focus .f2")); }
      await L.key("ArrowDown", 700);
    }
    ok("подборки и фильмы нашлись", films && sets, names.join(" | ")); await sleep(4000); await shot("mediateka-nizhe");
    await q(`document.querySelector('[data-focus="nav-live"]').click();0`); await sleep(2500); for (let i = 0; i < 5 && !(await has(".player.pv")); i++) await L.key("Enter", 1800);
    await L.key("Enter", 2000); await shot("pleer"); console.log(tag, n, "полоса", await box(".tb-col"), "часы", await box(".tb-corner"));
    for (let i = 0; i < 4 && (await has(".tb-hud:not(.out)")); i++) await L.key("Escape", 900); if (!(await has(".tp"))) await L.key("ArrowLeft", 1500); await shot("spisok"); await L.key("ArrowLeft", 1200); await shot("kategorii");
    ok("без ошибок", L.errors.length === 0, JSON.stringify(L.errors.slice(0, 2)));
  } catch (e) { bad++; console.log(tag, n, "ERR", e.stack); await shot("err").catch(() => 0); } finally { await L.close(); }
}
process.exit(0);
