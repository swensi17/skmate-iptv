// Копия с Android на флешке: та же дорога, что у зрителя, в собранном приложении.
import fs from "node:fs"; import { createCipheriv, pbkdf2Sync, randomBytes } from "node:crypto"; import { zipSync, strToU8 } from "fflate"; import { lab, sleep } from "./lab.mjs";
const [dist, tag] = process.argv.slice(2), PORT = 8961, PASS = "secret-1", out = { tag };
const sealBox = (k, b) => { const iv = randomBytes(12), c = createCipheriv("aes-256-gcm", k, iv); return [iv, Buffer.concat([c.update(b), c.final(), c.getAuthTag()])]; };
const kdf = () => { const salt = randomBytes(16); return [pbkdf2Sync(PASS, salt, 210000, 32, "sha256"), { scheme: "container-aes-gcm", kdf: "PBKDF2WithHmacSHA256", iterations: 210000, salt: salt.toString("base64") }]; };
const body = (extra = {}) => Buffer.from(zipSync({ "backup.json": strToU8(JSON.stringify({ version: 25, profiles: [{ id: 1, name: "A", isKids: false, pinHash: null }], activeProfileId: 1, defaultSourceId: 7,
  sources: [{ id: 7, name: "С телефона", type: "M3U", url: `http://127.0.0.1:${PORT}/pl.m3u?a=1` }, { id: 8, name: "Логин", type: "XTREAM", url: "http://127.0.0.1:1", username: "u", password: null }],
  links: [{ profileId: 1, sourceId: 7 }, { profileId: 1, sourceId: 8 }], epgSources: "[]", userData: [5, 9].map((i) => ({ t: "LIVE", src: 7, rid: "", name: `Канал номер ${i} HD`, p: 1, kind: "fav", at: i })), settings: { theme_mode: "LIGHT", seek_step_sec: 30 }, ...extra })), "wallpaper/w.jpg": randomBytes(400000) }));
const own = () => body(), locked = () => { const [k1, b1] = kdf(), [k, head] = kdf(), h = Buffer.from(JSON.stringify(head)), n = Buffer.alloc(4); n.writeUInt32BE(h.length); return Buffer.concat([Buffer.from("OWNTVBK1"), n, h, ...sealBox(k, body({ crypto: b1 }))]); };
const early = `(function(){var D={"owntv-backup.own":"${own().toString("base64")}","parol.own":"${locked().toString("base64")}","pin.own":"${body({ profiles: [{ id: 1, name: "A", isKids: false, pinHash: null, pinLocked: true }] }).toString("base64")}","photo.jpg":"AAAA"};
var file=function(n){var s=atob(D[n]);return{name:n,fullPath:"usb1/"+n,isDirectory:false,fileSize:s.length,readAsText:function(a,b){a("")},openStream:function(m,ok){var at=0;ok({eof:false,close:function(){},readBytes:function(k){var r=[],i;for(i=0;i<k&&at<s.length;i++,at++){var c=s.charCodeAt(at);r.push(c>127?c-256:c)}return r}})}}};
var dir={name:"usb1",fullPath:"usb1",isDirectory:true,listFiles:function(ok){ok(Object.keys(D).map(file))}};
window.tizen={filesystem:{listStorages:function(ok){ok([{label:"usb1",type:"EXTERNAL",state:"MOUNTED"}])},resolve:function(p,ok,no){if(p==="usb1")ok(dir);else if(p.indexOf("usb1/")===0)ok(file(p.slice(5)));else no(new Error("none"))}}}})();`;
const L = await lab({ dist, N: 300, port: PORT, early, boot: 0, ua: "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.5) AppleWebKit/537.36 (KHTML, like Gecko) 85.0.4183.93/6.5 TV Safari/537.36" });
const until = async (e, what, ms = 20000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await L.ev(`!!(${e})`)) return; } catch {} await sleep(150); } await L.shot(`${tag}-net.jpg`); throw new Error(`не дождались: ${what}; окно: ${await L.ev("document.body.innerText.slice(0,600)")}`); };
const by = (t) => `[].slice.call(document.querySelectorAll("[data-focus]")).filter(function(e){return e.innerText.indexOf(${JSON.stringify(t)})>=0})[0]`;
const vid = () => L.ev(`document.body.innerText.length+"|"+document.querySelectorAll("[data-focus]").length+"|"+document.querySelectorAll('[data-modal]').length+"|"+document.body.innerText.slice(0,3000)`);
const press = async (e, what) => { await until(e, what); await sleep(400); for (let i = 0; i < 4; i++) { if (!(await L.ev(`(function(){var e=(${e});if(!e)return false;e.focus();return true})()`))) return; await sleep(600); const was = await vid(), tam = await L.ev(`document.activeElement===(${e})`); if (tam && i !== 1) await L.key("Enter", 900); else { await L.ev(`(function(){var e=(${e});e&&e.click();return 0})()`); await sleep(900); } if (await vid() !== was) return; console.log(`${tag}: ${what}, нажатие ${i + 1} ничего не изменило, фокус ${await L.focus()}`); } };
const store = (k) => L.ev(`JSON.parse(localStorage.getItem(${JSON.stringify(k)})||"null")`);
async function round(name, pass) {
  await until(`document.querySelector('[data-focus^="ch"]')||document.querySelectorAll("[data-focus]").length>5`, "список"); await sleep(1500);
  await press(`document.querySelector('[data-focus="settings"],[data-focus="nav-settings"],[data-focus$="settings"]')`, "Настройки");
  await press(`document.querySelector('[data-focus="sheet-backup"]')`, "раздел Резервная копия"); await press(`document.querySelector('[data-focus="bk-load"]')`, "Восстановить из файла");
  await press(by("usb1") + "||" + `document.querySelector('[data-focus="fx-0"]')`, "флешка"); await until(by(name), `файл ${name} в списке`); await L.shot(`${tag}-spisok.jpg`);
  out[`${name} виден, лишнего нет`] = !(await L.ev(`document.body.innerText.indexOf("photo.jpg")>=0`));
  await press(by(name), name);
  if (pass) for (const p of ["не тот", pass]) { await until(`document.querySelector('input[type="password"]')`, "ввод пароля"); await sleep(600); await L.shot(`${tag}-parol.jpg`); await L.send("Input.insertText", { text: p }); await sleep(300); await L.key("Enter", 1500); }
  await until(`JSON.parse(localStorage.getItem("skmate.settings.v1")).theme==="light"&&JSON.parse(localStorage.getItem("skmate.playlists.v1")).list.length===3`, "плейлист и тема в памяти");
  await until(`document.querySelector('[data-focus="bkl-ok"]')`, "окно о том, что не перенеслось", 30000); await sleep(500); await L.shot(`${tag}-ostalos.jpg`);
  out[`${name}: окно`] = await L.ev(`document.querySelector('[data-focus="bkl-ok"]').closest("[data-modal]").innerText.replace(/\\s+/g," ")`); out[`${name}: фокус на Готово`] = (await L.focus()).startsWith("bkl-ok");
  await L.key("Enter", 800); out[`${name}: окно закрыто`] = await L.ev(`!document.querySelector('[data-focus="bkl-ok"]')&&localStorage.getItem("skmate.restoreLeft")===null`); await sleep(4000);
}
const word = async (p) => { await until(`document.querySelector('input[type="password"]')`, "поле"); await sleep(600); await L.send("Input.insertText", { text: p }); await sleep(300); await L.key("Enter", 1500); };
// Первый запуск: мастер, Восстановить из копии.
async function wizard(name, pass) {
  await L.ev(`(function(){localStorage.clear();localStorage.setItem("skmate.playlists.v1",'{"list":[],"activeId":null}');localStorage.setItem("skmate.termsAccepted","99");localStorage.setItem("skmate.tgWelcome",String(Date.now()));setTimeout(function(){location.reload()},50);return 0})()`); await sleep(5000);
  const card = `document.querySelector('[data-focus="sw-card-restore"]')`;
  for (let i = 0; i < 12 && !(await L.ev(`!!${card}`)); i++) { await L.ev(`(function(){var e=document.querySelector('[data-focus^="sw-design-"]')||document.querySelector('[data-focus="sw-next"]');if(e)e.focus();return 0})()`); await sleep(500); await L.key("Enter", 900); }
  await press(card, "карточка Восстановить"); await press(by("usb1") + "||" + `document.querySelector('[data-focus="fx-0"]')`, "флешка"); await press(by(name), name);
  if (pass) { await word("не тот"); await L.shot(`${tag}-master-parol.jpg`); await word(pass); }
  await until(`JSON.parse(localStorage.getItem("skmate.playlists.v1")).list.length===1`, "плейлист после мастера"); await sleep(5000);
}
try {
  await until("document.readyState==='complete'", "страница"); await round("owntv-backup.own");
  const pl = await store("skmate.playlists.v1"), id = pl.list[pl.list.length - 1].id; out["плейлистов"] = pl.list.length; out["логин без пароля пропущен"] = !pl.list.some((p) => p.name === "Логин");
  out["тема"] = (await store("skmate.settings.v1")).theme; out["избранное до открытия"] = await store("skmate.favorites.v1");
  await L.ev(`(function(){var s=JSON.parse(localStorage.getItem("skmate.playlists.v1"));s.activeId=${JSON.stringify(id)};localStorage.setItem("skmate.playlists.v1",JSON.stringify(s));setTimeout(function(){location.reload()},50);return 0})()`);
  await sleep(8000); out["избранное после открытия"] = await store("skmate.favorites.v1"); await L.shot(`${tag}-posle.jpg`);
  await L.ev(`(function(){var s=JSON.parse(localStorage.getItem("skmate.settings.v1"));s.theme="dark";localStorage.setItem("skmate.settings.v1",JSON.stringify(s));setTimeout(function(){location.reload()},50);return 0})()`); await sleep(6000);
  await round("parol.own", PASS); out["с паролем прочитан"] = true;
  await wizard("parol.own", PASS); await until(`document.querySelector('[data-focus="bkl-ok"]')`, "окно после мастера", 30000); out["мастер: пароль"] = true;
  await wizard("pin.own"); await until(`document.querySelector(".pin-input")`, "просьба задать PIN"); await L.shot(`${tag}-pin.jpg`);
  out["PIN: экран"] = await L.ev(`document.body.innerText.replace(/\\s+/g," ").slice(0,200)`); out["PIN: до него ничего не видно"] = !(await L.ev(`!!document.querySelector('[data-focus^="ch-"]')`));
  await word("1234"); await word("9999"); out["PIN: другой повтор не принят"] = await L.ev(`!!document.querySelector(".pin-input")`); await word("1234");
  await until(`document.querySelector('[data-focus="bkl-ok"]')`, "окно после PIN", 30000); const b = (await store("skmate.profiles.v1")).profiles[0]; out["PIN: сохранён"] = !!b.pinHash && !b.pinLost;
  out["PIN: в окне его уже нет"] = !(await L.ev(`document.querySelector('[data-focus="bkl-ok"]').closest("[data-modal]").innerText.indexOf("PIN")>=0`));
  const f = out["избранное после открытия"]; out["итог"] = out["owntv-backup.own виден, лишнего нет"] && out["тема"] === "light" && out["логин без пароля пропущен"] && f.length === 2 && f.every((k) => k.startsWith("f3|")) && Object.keys(out).every((k) => !/фокус|закрыто|мастер|PIN/.test(k) || out[k]) && /Логин/.test(out["owntv-backup.own: окно"]);
} catch (e) { out["сбой"] = String(e.message); }
out["ошибки"] = L.errors.slice(0, 5); await L.close(); console.log("==СВОД", JSON.stringify(out, null, 1)); process.exit(out["итог"] ? 0 : 1);
