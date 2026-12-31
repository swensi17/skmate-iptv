// Копия с Android на флешке: та же дорога, что у зрителя, в собранном приложении.
import fs from "node:fs"; import { createCipheriv, pbkdf2Sync, randomBytes } from "node:crypto"; import { zipSync, strToU8 } from "fflate"; import { lab, sleep } from "./lab.mjs";
// Только кнопки пульта: фокус ставит само приложение. VHOD=1: проба входа в Резервную копию.
const [dist, tag] = process.argv.slice(2), PORT = 8961, PASS = "secret-1", out = { tag };
const sealBox = (k, b) => { const iv = randomBytes(12), c = createCipheriv("aes-256-gcm", k, iv); return [iv, Buffer.concat([c.update(b), c.final(), c.getAuthTag()])]; };
const kdf = () => { const salt = randomBytes(16); return [pbkdf2Sync(PASS, salt, 210000, 32, "sha256"), { scheme: "container-aes-gcm", kdf: "PBKDF2WithHmacSHA256", iterations: 210000, salt: salt.toString("base64") }]; };
const body = (extra = {}) => Buffer.from(zipSync({ "backup.json": strToU8(JSON.stringify({ version: 25, profiles: [{ id: 1, name: "A", isKids: false, pinHash: null }], activeProfileId: 1, defaultSourceId: 7,
  sources: [{ id: 7, name: "С телефона", type: "M3U", url: `http://127.0.0.1:${PORT}/pl.m3u?a=1` }, { id: 8, name: "Логин", type: "XTREAM", url: "http://127.0.0.1:1", username: "u", password: null }],
  links: [{ profileId: 1, sourceId: 7 }, { profileId: 1, sourceId: 8 }], epgSources: "[]", userData: [5, 9].map((i) => ({ t: "LIVE", src: 7, rid: "", name: `Канал номер ${i} HD`, p: 1, kind: "fav", at: i })), settings: { theme_mode: "LIGHT", seek_step_sec: 30 }, ...extra })), "wallpaper/w.jpg": randomBytes(400000) }));
const own = () => body(), locked = () => { const [k1, b1] = kdf(), [k, head] = kdf(), h = Buffer.from(JSON.stringify(head)), n = Buffer.alloc(4); n.writeUInt32BE(h.length); return Buffer.concat([Buffer.from("OWNTVBK1"), n, h, ...sealBox(k, body({ crypto: b1 }))]); };
const early = `(function(){var T0=Date.now();window.__sled=[];var im=function(e){return e&&e.getAttribute?(e.getAttribute("data-focus")||e.className||e.tagName):String(e)};["focusin","focusout"].forEach(function(k){document.addEventListener(k,function(e){window.__sled.push((Date.now()-T0)+" "+k.slice(5)+" "+String(im(e.target)).slice(0,30))},true)});var l0=0;setInterval(function(){var l=document.querySelector(".st-sheet-layer")?1:0;if(l!==l0){l0=l;window.__sled.push((Date.now()-T0)+" НАСТРОЙКИ "+l)}},20);var D={"owntv-backup.own":"${own().toString("base64")}","parol.own":"${locked().toString("base64")}","pin.own":"${body({ profiles: [{ id: 1, name: "A", isKids: false, pinHash: null, pinLocked: true }] }).toString("base64")}","bitiy.own":"${own().subarray(0, 900).toString("base64")}","photo.jpg":"AAAA"};
var file=function(n){var s=atob(D[n]);return{name:n,fullPath:"usb1/"+n,isDirectory:false,fileSize:s.length,readAsText:function(a,b){a("")},openStream:function(m,ok){var at=0;ok({eof:false,close:function(){},readBytes:function(k){var r=[],i;for(i=0;i<k&&at<s.length;i++,at++){var c=s.charCodeAt(at);r.push(c>127?c-256:c)}return r}})}}};
var dir={name:"usb1",fullPath:"usb1",isDirectory:true,listFiles:function(ok){ok(Object.keys(D).map(file))}};
window.tizen={filesystem:{listStorages:function(ok){ok([{label:"usb1",type:"EXTERNAL",state:"MOUNTED"}])},resolve:function(p,ok,no){if(p==="usb1")ok(dir);else if(p.indexOf("usb1/")===0)ok(file(p.slice(5)));else no(new Error("none"))}}}})();`;
const L = await lab({ dist, N: 300, port: PORT, early, boot: 0, ua: "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.5) AppleWebKit/537.36 (KHTML, like Gecko) 85.0.4183.93/6.5 TV Safari/537.36" });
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
const store = (k) => L.ev(`JSON.parse(localStorage.getItem(${JSON.stringify(k)})||"null")`);
const chist = () => L.ev(`JSON.parse(localStorage.getItem("skmate.playlists.v1")).list.length`);
/** С канала: влево категории, влево меню, вниз до Настроек. */
async function vKopiyu() {
  await until(`(document.activeElement.getAttribute("data-focus")||"").indexOf("ch-")===0`, "курсор на канале"); await sleep(1500); const way = [await foc()];
  for (let i = 0; i < 4 && !(await foc()).startsWith("nav-"); i++) { await L.key("ArrowLeft", 800); way.push(await foc()); } console.log(tag, "в меню:", way.join(" > "));
  await ok(id("nav-settings"), "Настройки", [["ArrowDown", 12], ["ArrowUp", 12]]); await until(`document.querySelector('[data-focus="sheet-backup"]')`, "список настроек"); await ok(id("sheet-backup"), "Резервная копия", [["ArrowDown", 20], ["ArrowUp", 20]]);
  await until(`document.querySelector('[data-focus="bk-load"]')`, "строка Восстановить из файла"); await go(id("bk-load"), "Восстановить из файла");
}
async function fayl(name) { await L.key("Enter", 1500); await until(`document.body.innerText.indexOf("usb1")>=0||document.body.innerText.indexOf(${JSON.stringify(name)})>=0`, "флешка"); if (!(await text(name))) await ok(says("usb1"), "флешка"); await until(`document.body.innerText.indexOf(${JSON.stringify(name)})>=0`, `файл ${name} в списке`); }
const parol = async (p) => { await until(`document.activeElement&&document.activeElement.getAttribute("data-focus")==="entry-field"`, "ввод пароля"); await sleep(500); await L.send("Input.insertText", { text: p }); await sleep(300); await L.key("Enter", 2500); };
const pin = async (p) => { await until(`document.activeElement&&document.activeElement.className==="pin-input"`, "поле PIN"); await sleep(500); await L.send("Input.insertText", { text: p }); await sleep(300); await L.key("Enter", 1500); };
const okno = async (what) => { await until(`document.querySelector('[data-focus="bkl-ok"]')`, "окно Перенеслось не всё: " + what, 30000); await sleep(500); return L.ev(`document.querySelector('[data-focus="bkl-ok"]').closest("[data-modal]").innerText.replace(/\\s+/g," ")`); };
const da = {}; const say = (k, v, more) => { da[k] = !!v; console.log(`== ${v ? "ДА " : "НЕТ"} ${tag} ${k}${more ? ": " + more : ""}`); };
async function round(name, pass) {
  await vKopiyu(); await fayl(name); await L.shot(`${tag}-spisok.jpg`); say(`${name} виден, лишнего нет`, !(await text("photo.jpg"))); const bylo = await chist(); await ok(says(name), name);
  if (pass) { await parol("не тот"); say("неверный пароль: сказано, ничего не изменено", await text("Неверный пароль копии") && await chist() === bylo); await L.shot(`${tag}-parol.jpg`); await parol(pass); }
  await until(`JSON.parse(localStorage.getItem("skmate.settings.v1")).theme==="light"&&JSON.parse(localStorage.getItem("skmate.playlists.v1")).list.length===3`, "плейлист и тема в памяти");
  const w = await okno(name); await L.shot(`${tag}-ostalos.jpg`); say(`${name}: окно Перенеслось не всё`, /Перенеслось не всё/.test(w) && /Логин/.test(w), w); say(`${name}: курсор на Готово`, await foc() === "bkl-ok", await foc());
  await L.key("Enter", 1000); say(`${name}: Готово закрывает`, await L.ev(`!document.querySelector('[data-focus="bkl-ok"]')&&localStorage.getItem("skmate.restoreLeft")===null`)); await sleep(1500); say(`${name}: курсор вернулся на канал`, (await foc()).startsWith("ch-"), await foc());
}
const zanovo = async (js) => { await L.ev(`(function(){${js==="0"||/place/.test(js)?js:js+';sessionStorage.removeItem("skmate.place.v1")'};setTimeout(function(){location.reload()},50);return 0})()`); await sleep(6000); };
// Первый запуск: мастер, Восстановить из копии.
async function wizard(name, pass) {
  await zanovo(`localStorage.clear();localStorage.setItem("skmate.playlists.v1",'{"list":[],"activeId":null}');localStorage.setItem("skmate.termsAccepted","99");localStorage.setItem("skmate.tgWelcome",String(Date.now()))`); const way = [];
  for (let i = 0; i < 8 && !(await L.ev(`!!document.querySelector('[data-focus="sw-card-restore"]')`)); i++) { const next = await L.ev(`!!document.querySelector('[data-focus="sw-next"]')`); await ok(next ? id("sw-next") : `(a.getAttribute("data-focus")||"").indexOf("sw-design-")===0`, "дальше в мастере", [["ArrowDown", 6], ["ArrowRight", 5], ["ArrowLeft", 5]]); way.push(await foc()); } console.log(tag, "мастер:", way.join(" > "));
  await go(id("sw-card-restore"), "карточка Восстановить", [["ArrowRight", 4], ["ArrowLeft", 4], ["ArrowDown", 4], ["ArrowUp", 4]]); await fayl(name); await ok(says(name), name);
  if (name === "bitiy.own") return;
  if (pass) { await parol("не тот"); say("мастер: неверный пароль сказан", await text("Неверный пароль копии") && await chist() === 0); await L.shot(`${tag}-master-parol.jpg`); await parol(pass); }
  await until(`JSON.parse(localStorage.getItem("skmate.playlists.v1")).list.length===1`, "плейлист после мастера"); await sleep(5000);
}
const part = async (name, f) => { try { await f(); } catch (e) { say(name, false, e.message.slice(0, 900)); await L.shot(`${tag}-net-${Object.keys(da).length}.jpg`); } };
await until("document.readyState==='complete'", "страница");
if (process.env.VHOD) await part("вход в Резервную копию", async () => { await vKopiyu(); say("вход в Резервную копию", true); await L.shot(`${tag}-vhod.jpg`); });
else {
  await part("битый файл", async () => { await vKopiyu(); await fayl("bitiy.own"); const b = await chist(); await ok(says("bitiy.own"), "bitiy.own"); await sleep(1000); await L.shot(`${tag}-bitiy.jpg`); say("битый файл: сказано, ничего не изменено", await text("Файл резервной копии не читается") && await chist() === b); });
  for (const [name, sheet] of [["страница Резервная копия", "backup"], ["список настроек", ""]]) await part("перезапуск: " + name, async () => {
    await L.ev(`sessionStorage.setItem("skmate.place.v1",JSON.stringify({section:"live",guideAsLive:false,sheet:${JSON.stringify(sheet)}}))`); await zanovo("0"); await sleep(3000);
    const f = await foc(), l = await L.ev(`!!document.querySelector(".st-sheet-layer")`); console.log(tag, "след фокуса:", (await L.ev(`window.__sled.join(" | ")`)).slice(0, 1500)); await L.shot(`${tag}-perezapusk-${sheet || "spisok"}.jpg`);
    await L.key("ArrowDown", 500); say("перезапуск, " + name + ": курсор есть", l && /^(bk-|sheet-)/.test(f), `до нажатия ${f}, после вниз ${await foc()}, настройки ${l}`);
  });
  await zanovo(`sessionStorage.removeItem("skmate.place.v1")`);
  await part("копия без пароля", async () => { await round("owntv-backup.own"); const pl = await store("skmate.playlists.v1"), last = pl.list[pl.list.length - 1].id; say("логин без пароля пропущен", !pl.list.some((p) => p.name === "Логин"));
    await zanovo(`var s=JSON.parse(localStorage.getItem("skmate.playlists.v1"));s.activeId=${JSON.stringify(last)};localStorage.setItem("skmate.playlists.v1",JSON.stringify(s))`); await sleep(2000); const f = await store("skmate.favorites.v1"); say("избранное на своих каналах", f && f.length === 2 && f.every((k) => k.startsWith("f3|")), JSON.stringify(f)); await L.shot(`${tag}-posle.jpg`); });
  await zanovo(`var s=JSON.parse(localStorage.getItem("skmate.settings.v1"));s.theme="dark";localStorage.setItem("skmate.settings.v1",JSON.stringify(s))`);
  await part("копия с паролем", () => round("parol.own", PASS));
  await part("мастер, битый файл", async () => { await wizard("bitiy.own"); await sleep(1000); await L.shot(`${tag}-master-bitiy.jpg`); say("мастер, битый файл: сказано", await text("Это не копия SkMate") && await chist() === 0); });
  await part("мастер, копия с паролем", async () => { await wizard("parol.own", PASS); say("мастер, копия с паролем: перенеслась, окно показано", true, await okno("мастер")); });
  await part("профиль с PIN", async () => { await wizard("pin.own"); await until(`document.querySelector(".pin-input")`, "просьба задать PIN"); await L.shot(`${tag}-pin.jpg`); say("PIN: каналов до него не видно", !(await L.ev(`!!document.querySelector('[data-focus^="ch-"]')`)), await L.ev(`document.body.innerText.replace(/\\s+/g," ").slice(0,160)`));
    await pin("1234"); await pin("9999"); say("PIN: другой повтор не принят", await L.ev(`!!document.querySelector(".pin-input")`) && !(await store("skmate.profiles.v1")).profiles[0].pinHash); await pin("1234"); const w = await okno("после PIN"), b = (await store("skmate.profiles.v1")).profiles[0]; say("PIN: сохранён, в окне его уже нет", !!b.pinHash && !b.pinLost && !/PIN/.test(w), w);
    await zanovo("0"); say("PIN: после перезапуска спрашивается новый", await L.ev(`!!document.querySelector(".pin-input")&&!document.querySelector('[data-focus^="ch-"]')`)); await pin("1234"); await sleep(2500); say("PIN: новый открывает профиль", await L.ev(`!!document.querySelector('[data-focus^="ch-"]')`)); });
}
say("ошибок страницы нет", !L.errors.length, JSON.stringify(L.errors.slice(0, 3)));
const plokho = Object.keys(da).filter((k) => !da[k]); console.log(`==СВОД ${tag}: хорошо ${Object.keys(da).length - plokho.length} из ${Object.keys(da).length}${plokho.length ? "; плохо: " + plokho.join("; ") : ""}`); await L.close(); process.exit(plokho.length ? 1 : 0);
