// Курсор после перезапуска с открытыми настройками: копия, память, обновление. Только пульт.
import { lab, sleep } from "./lab.mjs";
const [dist, tag] = process.argv.slice(2);
const early = `(function(){var T0=Date.now();window.__sled=[];var im=function(e){return e&&e.getAttribute?(e.getAttribute("data-focus")||e.className||e.tagName):String(e)};["focusin","focusout"].forEach(function(k){document.addEventListener(k,function(e){window.__sled.push((Date.now()-T0)+" "+k.slice(5)+" "+String(im(e.target)).slice(0,30))},true)});var l0=0;setInterval(function(){var l=document.querySelector(".st-sheet-layer")?1:0;if(l!==l0){l0=l;window.__sled.push((Date.now()-T0)+" НАСТРОЙКИ "+l)}},20);})();`;
const L = await lab({ dist, N: 300, port: 8963, early, boot: 0 });
// OKNO=1: у страницы есть фокус окна, как у приложения на экране телевизора. Без него Chrome не рисует :focus.
if (process.env.OKNO) await L.send("Emulation.setFocusEmulationEnabled", { enabled: true });
const vid = () => L.ev(`(function(){var a=document.activeElement;return {okno:document.hasFocus(),podsvetka:!!a&&a!==document.body&&a.matches(":focus"),fon:a?getComputedStyle(a).backgroundColor:""}})()`);
const until = async (e, what, ms = 20000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await L.ev(`!!(${e})`)) return; } catch {} await sleep(150); } await L.shot(`${tag}-net.jpg`); throw new Error(`не дождались: ${what}; окно: ${await L.ev("document.body.innerText.slice(0,600)")}`); };
const foc = () => L.ev(`(function(){var e=document.activeElement;return e?(e.getAttribute("data-focus")||e.className||e.tagName):""})()`);
const text = (s) => L.ev(`document.body.innerText.indexOf(${JSON.stringify(s)})>=0`);
/** Стрелками до цели. test: выражение от a, элемента в фокусе. */
const go = async (test, what, keys = [["ArrowDown", 14], ["ArrowUp", 14], ["ArrowRight", 5], ["ArrowLeft", 5]]) => {
  const on = () => L.ev(`(function(){var a=document.activeElement;return !!(a&&(${test}))})()`), way = [await foc()];
  if (await on()) return; for (const [k, n] of keys) for (let i = 0; i < n; i++) { const was = way[way.length - 1]; await L.key(k, 280); const f = await foc(); way.push(f); if (await on()) { console.log(`${tag} ${what}: ${way.slice(-6).join(" > ")}`); return; } if (f === was) break; }
  await L.shot(`${tag}-net.jpg`); throw new Error(`стрелками не дошли: ${what}; путь ${way.join(" > ")}; окно: ${await L.ev("document.body.innerText.slice(0,300)")}`);
};
const id = (x) => `a.getAttribute("data-focus")===${JSON.stringify(x)}`, says = (x) => `a.hasAttribute("data-focus")&&a.innerText.indexOf(${JSON.stringify(x)})>=0`;
const ok = async (test, what, keys) => { await go(test, what, keys); await sleep(300); await L.key("Enter", 1300); };
const da = {}; const say = (k, v, more) => { da[k] = !!v; console.log(`== ${v ? "ДА " : "НЕТ"} ${tag} ${k}${more ? ": " + more : ""}`); };
const nastroyki = async (sheet) => {
  await L.ev(`sessionStorage.removeItem("skmate.place.v1");setTimeout(function(){location.reload()},50);0`); await sleep(6000);
  await until(`(document.activeElement.getAttribute("data-focus")||"").indexOf("ch-")===0`, "курсор на канале"); await sleep(1500);
  for (let i = 0; i < 4 && !(await foc()).startsWith("nav-"); i++) await L.key("ArrowLeft", 800);
  await ok(id("nav-settings"), "Настройки", [["ArrowDown", 12], ["ArrowUp", 12]]); await until(`document.querySelector('[data-focus="${sheet}"]')`, "список настроек"); await ok(id(sheet), sheet, [["ArrowDown", 25], ["ArrowUp", 25]]); await sleep(800);
};
const RYAD = [["ArrowDown", 40], ["ArrowUp", 40]], OKNO = [["ArrowRight", 3], ["ArrowLeft", 3], ["ArrowDown", 3], ["ArrowUp", 3]];
/** До перезапуска ставим метку: после него её нет. */
const metka = () => L.ev("window.__do=1"), zhdem = (what) => until("!window.__do&&document.readyState==='complete'&&document.querySelector('.st-sheet-layer')", "перезапуск: " + what, 30000);
async function smotri(what, n) {
  const way = []; for (const ms of [500, 1500, 3000, 4000]) { await sleep(ms); way.push(await foc()); }
  const sled = await L.ev(`window.__sled.join(" | ")`), mesto = await L.ev(`sessionStorage.getItem("skmate.place.v1")`); await L.shot(`${tag}-kursor-${n}.jpg`);
  const v0 = await vid(); const est = (f) => /^(sheet-|row-|bk-|set-|find-)/.test(f), keys = []; for (const k of ["ArrowDown", "ArrowDown", "ArrowLeft", "Escape"]) { await L.key(k, 700); const v = await vid(); keys.push(`${k} ${await foc()} ${v.podsvetka ? "виден" : "НЕ ВИДЕН"}`); if (keys.length === 1) await L.shot(`${tag}-kursor-${n}-vniz.jpg`); }
  console.log(tag, what, "место:", mesto, "| след:", String(sled).slice(0, 1600)); say(what + ": курсор виден на строке", est(way[3]) && v0.podsvetka, `${JSON.stringify(v0)} ${way.join(" > ")}; кнопки: ${keys.join(", ")}`);
}
const part = async (name, f) => { try { await f(); } catch (e) { say(name, false, e.message.slice(0, 900)); await L.shot(`${tag}-kursor-net-${Object.keys(da).length}.jpg`); } };
await until("document.readyState==='complete'", "страница");
await part("после восстановления", async () => {
  await nastroyki("sheet-backup"); await ok(id("bk-save"), "сохранить копию", RYAD); await until(`document.querySelector('[data-focus="bk-copy-0"]')`, "копия в списке"); await ok(id("bk-copy-0"), "копия", RYAD);
  await go(id("confirm-ok"), "подтверждение", OKNO); await metka(); await L.key("Enter", 300); await zhdem("копия"); await smotri("после восстановления", 1); });
await part("после очистки памяти", async () => {
  await nastroyki("sheet-app"); await ok(id("row-app_memory"), "память", RYAD); await until(`document.querySelector('[data-focus^="set-mem"]')`, "список памяти"); await sleep(1500); const last = await L.ev(`(function(){var a=document.querySelectorAll('[data-focus^="set-mem"]');return a[a.length-1].getAttribute("data-focus")})()`);
  await ok(id(last), "очистить", RYAD); await go(id("confirm-ok"), "подтверждение", OKNO); await metka(); await L.key("Enter", 300); await zhdem("память"); await smotri("после очистки памяти", 2); });
// Сам файл обновления здесь не ставится: useUpdates.ts в конце пишет отметку и зовёт location.reload(), это и делаем.
for (const [what, row, n] of [["после обновления, строка проверки", "row-check_updates", 3], ["после обновления, список разделов", "", 4]]) await part(what, async () => {
  await nastroyki("sheet-app"); if (row) await go(id(row), "проверка обновлений", RYAD); else await L.key("Escape", 900);
  await metka(); await L.ev(`localStorage.setItem("skmate.update.at",String(Date.now()));setTimeout(function(){location.reload()},50);0`); await zhdem("обновление"); await smotri(what, n); });
say("ошибок страницы нет", !L.errors.length, JSON.stringify(L.errors.slice(0, 3)));
const plokho = Object.keys(da).filter((k) => !da[k]); console.log(`==СВОД ${tag}: хорошо ${Object.keys(da).length - plokho.length} из ${Object.keys(da).length}${plokho.length ? "; плохо: " + plokho.join("; ") : ""}`); await L.close(); process.exit(plokho.length ? 1 : 0);
