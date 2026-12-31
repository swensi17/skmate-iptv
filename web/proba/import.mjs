// Чистая установка и импорт: пустой браузер, мастер кнопками пульта, сверка самого хранилища.
// node import.mjs <сборка> <метка> <сценарий> [прежняя сборка]
import zlib from "node:zlib"; import { createHash } from "node:crypto"; import { lab, sleep } from "./lab.mjs";
const { unpackNow } = await import(process.env.PACK || "/tmp/pack.mjs");
const [dist, tag, what, before] = process.argv.slice(2), OLD = !!process.env.DPORT, PORT = 8970, U = `http://127.0.0.1:${PORT}`;
const da = {}; const say = (k, v, more) => { da[k] = !!v; console.log(`== ${v ? "ДА " : "НЕТ"} ${tag} ${what} ${k}${more ? ": " + more : ""}`); };
const sha = (s) => createHash("sha1").update(s).digest("hex").slice(0, 10);

// ---- данные: списки по версиям и гид -----
const GN = 300, H = 36e5, T0 = Math.floor(Date.now() / H) * H;
const list = (n, v = 1) => { const o = [`#EXTM3U url-tvg="${U}/g.xml"`]; const add = (i, name) => o.push(`#EXTINF:-1 tvg-id="c${i}" tvg-logo="${U}/logo/${i}.png" group-title="Группа ${i % 30}"${i % 2 ? ' catchup="shift" tvg-rec="3"' : ""},${name}`, `${U}/live/${i}`);
  for (let i = 0; i < n; i++) { if (v > 1 && i >= 20 && i < 23) continue; add(i, `Канал номер ${i} HD${v > 1 && (i === 30 || i === 31) ? " новый" : ""}`); } if (v > 1) for (let i = 0; i < 5 * (v - 1); i++) add(500000 + i, `Добавлен ${i} версия ${v}`); return o.join("\n") + "\n"; };
const names = (t) => t.split("\n").filter((l) => l.startsWith("#EXTINF")).map((l) => l.slice(l.lastIndexOf(",") + 1).trim());
const ft = (t) => new Date(t).toISOString().replace(/[-:T]/g, "").slice(0, 14) + " +0000";
const gid = (v = 1) => { let g = '<?xml version="1.0" encoding="UTF-8"?><tv>'; for (let i = 0; i < GN; i++) g += `<channel id="c${i}"><display-name>Канал номер ${i} HD</display-name></channel>`; for (let i = 0; i < GN; i++) for (let h = -6; h < 48; h++) g += `<programme start="${ft(T0 + h * H)}" stop="${ft(T0 + (h + 1) * H)}" channel="c${i}"><title>П${v} ${i} ${h}</title><desc>О передаче ${i} ${h}</desc></programme>`; return g + "</tv>"; };
const S = { n: +(process.env.N || 300), v: 1, mode: "ok", gmode: "ok", gv: 1, hits: 0, ghits: 0, lm: false, off: false, text: "", open: [] }; const cur = () => list(S.n, S.v);
const HTML = "<!DOCTYPE html><html><head><title>502</title></head><body><h1>Сервер временно недоступен</h1></body></html>";
const C = { "Access-Control-Allow-Origin": "*" };
const route = (q, s, p) => {
  const pl = p === "/pl.m3u" || p === "/pl.m3u.gz" || p === "/szhat.m3u" || p === "/get.php" || p === "/skmate/p/test.m3u", g = p === "/g.xml" || p === "/xmltv.php";
  if (!pl && !g) return false;
  if (S.off) { s.socket.destroy(); return true; }
  if (g) { if (q.method !== "HEAD") S.ghits++; if (S.gmode === "html") { s.writeHead(200, { ...C, "Content-Type": "text/html" }); s.end(HTML); return true; }
    s.writeHead(200, { ...C, "Content-Type": "text/xml", ...(S.lm ? {} : { "Cache-Control": "no-cache" }), "Last-Modified": new Date(T0 - 864e5 + S.gv * 6e4).toUTCString() }); s.end(q.method === "HEAD" ? "" : gid(S.gv)); return true; }
  if (p === "/get.php" && !/username=zritel&password=parol&type=m3u_plus/.test(q.url)) { s.writeHead(403, C); s.end(); return true; }
  S.hits++; if (S.lm) { const wh = s.writeHead.bind(s); s.writeHead = (c, h) => wh(c, { ...h, "Last-Modified": new Date(T0 - 30 * 864e5).toUTCString() }); } const t = S.text = p === "/get.php" ? cur().replace(/ url-tvg="[^"]*"/, "") : cur(), b = Buffer.from(t);
  if (S.mode === "html") { s.writeHead(200, { ...C, "Content-Type": "text/html" }); s.end(HTML); return true; }
  if (S.mode === "500" || S.mode === "403") { s.writeHead(+S.mode, C); s.end(HTML); return true; }
  if (S.mode === "empty") { s.writeHead(200, C); s.end("#EXTM3U\n"); return true; }
  if (S.mode === "obryv") { s.writeHead(200, { ...C, "Content-Length": b.length }); s.write(b.subarray(0, b.length >> 1)); setTimeout(() => s.destroy(), 400); return true; }
  if (S.mode === "visit") { s.writeHead(200, { ...C, "Transfer-Encoding": "chunked" }); s.write(b); S.open.push(s); return true; } // всё отдал, но ответ не закончил
  if (S.mode === "dlina") { s.shouldKeepAlive = true; s.writeHead(200, { ...C, "Content-Length": b.length, Connection: "keep-alive" }); s.end(b); return true; } // длина названа, соединение остаётся
  if (p === "/pl.m3u.gz") { s.writeHead(200, { ...C, "Content-Type": "application/octet-stream" }); s.end(zlib.gzipSync(b)); return true; }
  if (p === "/szhat.m3u") { s.writeHead(200, { ...C, "Content-Encoding": "gzip", "Content-Type": "audio/x-mpegurl" }); s.end(zlib.gzipSync(b)); return true; }
  s.writeHead(200, { ...C, "Content-Type": "audio/x-mpegurl" }); s.end(b); return true;
};
// Файл лежит на флешке Tizen, как в проверке копии.
const fayl = what === "fayl" ? `(function(){var txt=${JSON.stringify("").slice(0, 0)}"";var X=new XMLHttpRequest();X.open("GET","/fayl.txt",false);X.send();txt=X.responseText;var bin=unescape(encodeURIComponent(txt));
var f={name:"moi.m3u",fullPath:"usb1/moi.m3u",isDirectory:false,fileSize:bin.length,readAsText:function(ok){ok(txt)},openStream:function(m,ok){var at=0;ok({eof:false,close:function(){},get bytesAvailable(){return bin.length-at},readBytes:function(n){var a=[];for(var i=0;i<n&&at<bin.length;i++)a.push(bin.charCodeAt(at++));this.eof=at>=bin.length;return a},read:function(n){var r=txt.substr(at,n);at+=n;return r}})}};
var dir={name:"usb1",fullPath:"usb1",isDirectory:true,listFiles:function(ok){ok([f])}};window.tizen={filesystem:{listStorages:function(ok){ok([{label:"usb1",type:"EXTERNAL",state:"MOUNTED"}])},resolve:function(p,ok,no){if(p==="usb1")ok(dir);else if(p==="usb1/moi.m3u")ok(f);else no(new Error("none"))}}};})();` : "";
const route2 = (q, s, p) => { if (p === "/fayl.txt") { s.writeHead(200, { "Content-Type": "text/plain; charset=utf-8" }); s.end(S.text = cur()); return true; } return route(q, s, p); };
// Десять минут часов приложения за три секунды: иначе обновления «каждые N часов» не дождаться. Язык русский.
const early = `(function(){var I=window.setInterval;window.setInterval=function(f,ms){if(ms===600000)ms=3000;return I.apply(window,[f,ms].concat([].slice.call(arguments,2)))};try{Object.defineProperty(navigator,"language",{get:function(){return "ru-RU"}});Object.defineProperty(navigator,"languages",{get:function(){return ["ru-RU"]}})}catch(e){}})();${fayl}`;
const TIZEN = "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.5) AppleWebKit/537.36 (KHTML, like Gecko) 85.0.4183.93/6.5 TV Safari/537.36";
const L = await lab({ dist: before || dist, port: PORT, early, boot: 0, seeded: false, route: route2, rules: "MAP nutrokstore.xyz:80 127.0.0.1:8970 , ", ...(what === "fayl" ? { ua: TIZEN, uaOld: OLD } : {}) });
const ev = L.ev, foc = () => ev(`(function(){var e=document.activeElement;return e?(e.getAttribute("data-focus")||String(e.className)||e.tagName):""})()`);
/** Приветствие с адресом канала встаёт поверх списка один раз: его закрывают кнопкой, как зритель. */
const privet = async () => { if ((await foc()) === "tgw-ok") { await L.key("Enter", 1200); return true; } return false; };
const has = (s) => ev(`!!document.querySelector(${JSON.stringify(s)})`), text = (s) => ev(`document.body.innerText.indexOf(${JSON.stringify(s)})>=0`), vidno = () => ev(`document.body.innerText.replace(/\\s+/g," ").slice(0,400)`);
const until = async (e, name, ms = 30000) => { const t = Date.now(); while (Date.now() - t < ms) { try { if (await ev(`!!(${e})`)) return Date.now() - t; } catch {} await sleep(150); } throw new Error(`не дождались: ${name}; фокус ${await foc()}; окно: ${await vidno()}`); };
const js = async (f, name, ms = 60000) => { const t = Date.now(); while (Date.now() - t < ms) { if (f()) return; await sleep(100); } throw new Error("не дождались: " + name); };
const D = ["ArrowDown", 45], Up = ["ArrowUp", 45], R = ["ArrowRight", 5], Le = ["ArrowLeft", 5];
const go = async (test, name, keys = [D, Up, R, Le]) => { const on = () => ev(`(function(){var a=document.activeElement;return !!(a&&(${test}))})()`), way = [await foc()]; if (await on()) return;
  for (const [k, n] of keys) for (let i = 0; i < n; i++) { const was = way[way.length - 1]; if (await privet()) await sleep(200); await L.key(k, 260); const f = await foc(); way.push(f); if (await on()) return; if (f === was && f !== "tgw-ok") break; } 
  if (await has(".setup-wizard")) { const done = {}; for (let i = 0; i < 80; i++) { const f = way[way.length - 1], tried = done[f] ??= [], next = ["ArrowDown", "ArrowRight", "ArrowUp", "ArrowLeft"].filter((k) => tried.indexOf(k) < 0)[0] ?? ["ArrowDown", "ArrowRight", "ArrowUp", "ArrowLeft"][Math.floor(Math.random() * 4)]; tried.push(next); await L.key(next, 260); way.push(await foc()); if (await on()) return; } }
  throw new Error(`стрелками не дошли: ${name}; путь ${way.join(" > ")}; окно: ${await vidno()}`); };
const id = (x) => `a.getAttribute("data-focus")===${JSON.stringify(x)}`, says = (x) => `a.hasAttribute("data-focus")&&a.innerText.indexOf(${JSON.stringify(x)})>=0`;
const ok = async (test, name, keys, ms = 900) => { await go(test, name, keys); await sleep(250); await L.key("Enter", ms); };
const reload = async (ms = 5000) => { await ev(`setTimeout(function(){location.reload()},30);0`); await sleep(ms); };
const naKanale = async (ms = 30000) => { await sleep(300); await privet(); try { return await until(`document.activeElement&&(document.activeElement.getAttribute("data-focus")||"").indexOf("ch-")===0&&!document.querySelector("[data-modal]")`, "курсор на канале", Math.min(ms, 12000)); } catch (e) { if (!(await privet()) && ms <= 12000) throw e; return until(`document.activeElement&&(document.activeElement.getAttribute("data-focus")||"").indexOf("ch-")===0&&!document.querySelector("[data-modal]")`, "курсор на канале", ms); } };

// ---- хранилище как оно есть на диске -----
const DUMP = `(function(){window.__d=null;var out={ls:{},files:[],kv:[]};for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i);out.ls[k]=localStorage.getItem(k)}
var b64=function(u){var s="";for(var i=0;i<u.length;i+=8192)s+=String.fromCharCode.apply(null,[].slice.call(u.subarray(i,i+8192)));return btoa(s)},val=function(v){return v instanceof Uint8Array?{z:b64(v)}:{v:v}};
var read=function(db,store,to,skip,next){var q;try{q=indexedDB.open(db)}catch(e){next();return}var isNew=false;q.onupgradeneeded=function(){isNew=true;q.transaction.abort()};q.onerror=function(){next()};q.onsuccess=function(){var d=q.result;if(!d.objectStoreNames.contains(store)){d.close();next();return}
var c=d.transaction(store,"readonly").objectStore(store).openCursor();c.onsuccess=function(){var x=c.result;if(!x){d.close();next();return}var k=String(x.key);to.push(skip.test(k)?{k:k}:{k:k,x:val(x.value)});x["continue"]()};c.onerror=function(){d.close();next()}}};
read("skmate","files",out.files,/^$/,function(){read("skmate-guide","kv",out.kv,/^x/,function(){window.__d=JSON.stringify(out)})})})();0`;
const open1 = (x) => (x?.z ? unpackNow(new Uint8Array(Buffer.from(x.z, "base64"))) : x?.v);
async function snimok() {
  await ev(DUMP); await until("window.__d!==null", "снимок хранилища"); const o = JSON.parse(await ev("window.__d")), ls = o.ls; await ev("window.__d=null;0");
  const lists = {}; for (const k in ls) if (/^skmate\.cache\.[^.]+$/.test(k)) lists["память " + k] = ls[k]; for (const f of o.files) if (/cache:|local:/.test(f.k)) lists["база " + f.k] = open1(f.x);
  const metas = {}, prog = new Map(); let desc = 0;
  for (const r of o.kv) { if (r.k[0] === "m") metas[r.k] = open1(r.x) && (typeof open1(r.x) === "string" ? JSON.parse(open1(r.x)) : open1(r.x)); if (r.k[0] === "x") desc++; }
  for (const r of o.kv) if (r.k[0] === "b") { let v = open1(r.x); if (typeof v === "string") v = JSON.parse(v); const m = metas["m|" + r.k.split("|")[1]]; if (!m || String(m.gen) !== r.k.split("|")[2]) continue; v.ids.forEach((e, i) => { const a = prog.get(e) ?? []; for (let j = 0; j < v.rows[i].length; j += 3) a.push([v.rows[i][j], v.rows[i][j + 1], v.rows[i][j + 2]]); prog.set(e, a); }); }
  return { ls, lists, metas, prog, desc };
}
const odin = (s, idp) => { const all = Object.entries(s.lists).filter(([k]) => !idp || k.endsWith(idp)); return all.length === 1 ? all[0] : all; };
function sverSpisok(name, s, want) {
  const all = Object.entries(s.lists), hit = all.find(([, v]) => v === want), w = names(want);
  const got = all.map(([k, v]) => `${k}: ${v === null || v === undefined ? "пусто" : names(v).length + " каналов, " + sha(v)}`).join("; ");
  const n = hit ? names(hit[1]) : []; say(name, !!hit && n.length === w.length && n.every((x, i) => x === w[i]), `нужно ${w.length}, ${sha(want)}; лежит ${got || "ничего"}`);
}
function sverGid(name, s, v) {
  const m = Object.values(s.metas)[0]; if (!m) { say(name, false, "гида в базе нет"); return; }
  const links = new Map(m.links); let miss = 0, wrong = 0, all = 0, last = 0; const from = Date.now(), epg = new Map(); s.prog.forEach((a, e) => { const i = /^\D*\d* ?(\d+) /.exec(a[0]?.[2] ?? "")?.[1]; epg.set(e, a); });
  s.prog.forEach((a) => { const i = a[0][2].split(" ")[1]; for (const [st, en, t] of a) { all++; if (en > last) last = en; if (t !== `П${v} ${i} ${(st - T0) / H}` || en - st !== H) wrong++; } });
  const seen = new Set(); s.prog.forEach((a) => { const i = a[0][2].split(" ")[1], st = new Set(a.map((x) => x[0])); seen.add(i); for (let h = 0; h < 18; h++) if (T0 + h * H > from && !st.has(T0 + h * H)) miss++; });
  const need = Math.min(GN, S.n) - (S.v > 1 ? 3 : 0);
  say(name, seen.size >= need && links.size >= need && !miss && !wrong && !m.partial, `каналов с программой ${seen.size} из ${need}, связей ${links.size}, передач ${all}, чужих или кривых ${wrong}, дыр на 18 ч ${miss}, до +${Math.round((last - from) / H)} ч, описаний записей ${s.desc}${m.partial ? ", неполный" : ""}`);
}
const zhdemGid = async (v, ms = 90000) => { const t = Date.now(); let s; while (Date.now() - t < ms) { s = await snimok(); const m = Object.values(s.metas)[0]; const a = s.prog.values().next().value; if (m && !m.partial && a && a[0][2].startsWith(`П${v} `)) return s; await sleep(2500); } return s; };
const zhdemSpisok = async (want, ms = 45000) => { const t = Date.now(); let s; while (Date.now() - t < ms) { s = await snimok(); if (Object.values(s.lists).some((v) => v === want)) return s; await sleep(1000); } return s; };

// ---- мастер кнопками -----
const pechat = async (field, v) => { await ok(id(field), field, [D, Up], 500); await until(`document.activeElement&&document.activeElement.tagName==="INPUT"`, "поле " + field); await L.send("Input.insertText", { text: v }); await sleep(200);
  if (!(await ev(`document.activeElement.value===${JSON.stringify(v)}`))) await ev(`(function(){var a=document.activeElement;Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,"value").set.call(a,${JSON.stringify(v)});var e=document.createEvent("Event");e.initEvent("input",true,true);a.dispatchEvent(e)})();0`); await sleep(300); await L.key("Enter", 900); };
async function doIstochnika() {
  await until(`document.querySelector(".terms,[data-focus='sw-next']")`, "первый экран", 40000); await sleep(1500); say("чистый старт: базы и плейлиста нет", !Object.keys((await snimok()).lists).length);
  if (await has(".terms")) await ok(id("terms-accept"), "условия", [R, Le]);
  for (let i = 0; i < 9 && !(await has('[data-focus="sw-card-type"]')); i++) { if (await has('[data-focus="sw-card-profile"]')) await ok(id("sw-card-profile"), "новый профиль"); else if (await has('[data-focus="sw-next"]')) await ok(id("sw-next"), "дальше", [D, R, Le]); else await ok(`(a.getAttribute("data-focus")||"").indexOf("sw-design-")===0`, "вид"); await sleep(400); }
  await ok(id("sw-card-type"), "ввести здесь", [Up, R, Le]);
}
async function vvod(kind, fields) { await ok(id("sw-kind-" + kind), "вид источника", [D, Up]); await until(`document.querySelector('[data-focus="sw-type"]')`, "форма"); await sleep(400); for (const [f, v] of fields) await pechat("sw-f-" + f, v); await ok(id("sw-go"), "начать импорт", [D, Up]); }
/** Почему m3u.gz не читается: какими кусками он приходит и что говорит распаковка самого приложения. */
async function gzRazbor() { const fs = await import("node:fs"); await L.send("Runtime.evaluate", { expression: fs.readFileSync("/tmp/stream.js", "utf8") + ";window.__s=__s;0" }).then((x) => { if (x.exceptionDetails) console.log(tag, "== разбор gz, код:", JSON.stringify(x.exceptionDetails).slice(0, 500)); });
  await ev(`(function(){var o=window.__gz={k:[]};fetch(${JSON.stringify(U + "/pl.m3u.gz")}).then(function(r){o.telo=String(r.body);o.tip=r.headers.get("content-type");var rd=r.body&&r.body.getReader?r.body.getReader():null;if(!rd)return;var all=[];var next=function(){return rd.read().then(function(x){if(x.done)return;o.k.push([x.value.length,x.value[0],x.value[1]]);for(var i=0;i<x.value.length;i++)all.push(x.value[i]);return next()})};return next().then(function(){var t="";if(!window.__s){o.bez=1;return}return __s.readGuide({body:null,arrayBuffer:function(){return Promise.resolve(new Uint8Array(all).buffer)}},function(x){t+=x}).then(function(){o.dlina=t.length;o.nachalo=t.slice(0,60)},function(e){o.dlina=t.length;o.oshibka=String(e&&e.stack||e)})})}).then(function(){o.vse=1},function(e){o.oshibka2=String(e&&e.stack||e);o.vse=1})})();0`);
  await until("window.__gz&&window.__gz.vse", "разбор gz"); console.log(tag, "== разбор gz", await ev("JSON.stringify(window.__gz)")); }
const VID = { ssylka: ["m3u", [["url", `${U}/pl.m3u`]]], gz: ["m3u", [["url", `${U}/pl.m3u.gz`]]], szhat: ["m3u", [["url", `${U}/szhat.m3u`]]], xtream: ["xtream", [["server", U], ["user", "zritel"], ["pass", "parol"]]], avtor: ["m3u", [["url", "https://nutrokstore.xyz/skmate/p/test.m3u"]]] };
async function import1(kind) {
  await doIstochnika(); const t = Date.now();
  if (kind === "fayl") { await ok(id("sw-kind-m3u"), "вид источника", [D, Up]); await ok(id("sw-file"), "файл", [D, Up], 1500); if (!(await text("moi.m3u"))) await ok(says("usb1"), "флешка"); await until(`document.body.innerText.indexOf("moi.m3u")>=0`, "файл в списке"); await ok(says("moi.m3u"), "moi.m3u"); await until(`document.activeElement&&document.activeElement.getAttribute("data-focus")==="entry-field"`, "имя"); await sleep(400); await L.key("Enter", 900); }
  else await vvod(...VID[kind]);
  if (kind === "gz" && OLD) setTimeout(() => void gzRazbor().catch((e) => console.log(tag, "разбор gz ERR", e.message)), 12000);
  await until(`document.querySelector('[data-focus="sw-guide"],[data-focus="sw-back"]')&&!document.querySelector(".sw-progress")&&!document.querySelector('[data-focus="sw-go"]')`, "конец импорта", 150000); const gotov = await has('[data-focus="sw-guide"]'); console.log(tag, what, `мастер за ${Date.now() - t} мс:`, await vidno()); await L.shot(`imp-${tag}-${what}-master.jpg`); return gotov;
}
const izMastera = async () => { await ok(id("sw-next"), "в приложение", [D, R, Le]); await sleep(1500); await naKanale(60000); await sleep(4000); await privet(); await naKanale(); };
/** Перезапуск без сети: на экране то, что лежит в хранилище. */
async function bezSeti(name, first = "Канал номер ") { S.off = true; const t = Date.now(); await reload(1500); let e = ""; try { await naKanale(60000); } catch (x) { e = x.message; } const vis = await text(first); await L.shot(`imp-${tag}-${what}-bez-seti.jpg`); await L.key("ArrowDown", 400); await L.key("ArrowDown", 400); say(name, !e && vis && (await foc()).startsWith("ch-"), e || `за ${Date.now() - t} мс, фокус ${await foc()}`); S.off = false; }
/** Каналы › Настройки › источники › Плейлисты. */
async function kPleylistam() { await naKanale(); for (let i = 0; i < 4 && !(await foc()).startsWith("nav-"); i++) await L.key("ArrowLeft", 700); await ok(id("nav-settings"), "Настройки", [D, Up], 1500); await ok(id("sheet-sources"), "Плейлисты и EPG", [D, Up]); await ok(id("row-tab_SOURCES"), "страница плейлистов", [D, Up]); }
const naKanaly = async () => { for (let i = 0; i < 9 && (!(await foc()).startsWith("ch-") || await has(".st-sheet-layer")); i++) await L.key("Escape", 800); await naKanale(); };
async function rukami(wait = 0) { await kPleylistam(); const h = S.hits; await go(id("pl-refresh-now"), "обновить сейчас", [D, Up]); await L.key("Enter", 500); await js(() => S.hits > h, "запрос после кнопки", 15000); await sleep(3000 + wait); await naKanaly(); }
const part = async (name, f) => { try { await f(); } catch (e) { say(name, false, e.message.slice(0, 1100)); await L.shot(`imp-${tag}-${what}-net-${Object.keys(da).length}.jpg`).catch(() => 0); } };

if (VID[what] || what === "fayl") await part("импорт", async () => {
  say("мастер: импорт удался", await import1(what)); const want = S.text; if (what !== "fayl") { sverSpisok("список в хранилище до выхода из мастера", await zhdemSpisok(want), want); } await izMastera();
  const s = await zhdemGid(1); sverSpisok("список в хранилище", s, want); sverGid("гид в хранилище", s, 1); await L.shot(`imp-${tag}-${what}-kanaly.jpg`); await bezSeti("перезапуск без сети: каналы из хранилища"); });
if (what === "dlina" || what === "visit") await part("импорт", async () => { S.mode = what; const g = await import1("ssylka"); say("мастер: импорт удался", g); if (g) { sverSpisok("список в хранилище", await zhdemSpisok(S.text), S.text); await izMastera(); await bezSeti("перезапуск без сети: каналы из хранилища"); } });
if (what === "stranica") await part("первый импорт со страницей ошибки", async () => { S.mode = "html"; const g = await import1("ssylka"); const s = await snimok(); say("страница ошибки не принята за плейлист", !g && !Object.keys(s.lists).length && JSON.parse(s.ls["skmate.playlists.v1"] || '{"list":[]}').list.length <= 1, JSON.stringify(Object.keys(s.lists)));
  S.mode = "ok"; await ok(id("sw-next"), "ещё раз", [D, R, Le]); await sleep(800); await vvod(...VID.ssylka); await until(`document.querySelector('[data-focus="sw-guide"]')`, "импорт со второго раза", 60000); sverSpisok("после повтора список в хранилище", await zhdemSpisok(S.text), S.text); });
if (what === "obnovleniya") {
  await part("первый импорт", async () => { say("мастер: импорт удался", await import1("ssylka")); await izMastera(); const s = await zhdemGid(1); sverSpisok("первый список", s, cur()); sverGid("первый гид", s, 1); });
  await part("вручную, тот же файл", async () => { const a = await snimok(), k = Object.keys(a.ls).find((x) => /^skmate\.cache\..*\.at$/.test(x)); S.gv = 2; await rukami(); const s = await zhdemGid(2); sverSpisok("вручную, тот же файл: список цел", s, cur()); say("вручную, тот же файл: время обновлено", +s.ls[k] > +a.ls[k], `${a.ls[k]} > ${s.ls[k]}`); sverGid("вручную: гид пришёл новый", s, 2); });
  await part("вручную, изменённый", async () => { S.v = 2; S.gv = 3; await rukami(); sverSpisok("вручную, изменённый: в хранилище новый", await zhdemSpisok(cur()), cur()); sverGid("вручную, изменённый: гид", await zhdemGid(3), 3); await bezSeti("после изменённого, без сети"); });
  await part("само при запуске", async () => { S.v = 3; const h = S.hits; await reload(); await naKanale(); await js(() => S.hits > h, "запрос при запуске", 20000); sverSpisok("само при запуске: в хранилище новый", await zhdemSpisok(cur()), cur()); });
  await part("само по часам", async () => { await ev(`(function(){var s=JSON.parse(localStorage.getItem("skmate.settings.v1"));s.plEvery=2;localStorage.setItem("skmate.settings.v1",JSON.stringify(s))})();0`); await reload(); await naKanale(); await sleep(4000); const h = S.hits; await sleep(7000); say("по часам: раньше срока не спрашивает", S.hits === h, `${S.hits - h} запросов`);
    S.v = 4; await ev(`(function(){for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i);if(/^skmate\\.cache\\..*\\.at$/.test(k))localStorage.setItem(k,String(Date.now()-3*3600000))}})();0`); await js(() => S.hits > h, "запрос по часам", 25000); sverSpisok("по часам: в хранилище новый", await zhdemSpisok(cur()), cur()); });
  const good = cur();
  for (const [m, name, w] of [["html", "страница вместо списка", 0], ["500", "ошибка 500", 0], ["403", "отказ 403", 0], ["obryv", "обрыв на половине", 1000], ["visit", "сервер не закрывает ответ", 23000]]) await part(name, async () => { S.mode = m; try { await rukami(w); const s = await snimok(); sverSpisok(`${name}: каналы в хранилище целы`, s, good); say(`${name}: каналы на экране`, await text("Канал номер ")); S.mode = "ok"; await bezSeti(`${name}: после перезапуска каналы есть`); S.off = false; } finally { S.mode = "ok"; S.off = false; for (const x of S.open.splice(0)) x.destroy(); } });
  await part("страница вместо гида", async () => { await reload(); await naKanale(); await sleep(3000); const a = await snimok(); S.gmode = "html"; const g = S.ghits; await rukami(3000); await sleep(4000); const s = await snimok(), va = +a.prog.values().next().value[0][2][1]; say("гид спрошен", S.ghits > g, `${S.ghits - g}`); sverGid("страница вместо гида: прежний гид цел", s, va); });
}
if (what === "obnovleniya") await part("пустой список", async () => { await reload(); await naKanale(); const good = cur(); S.mode = "empty"; await kPleylistam(); const h = S.hits; await go(id("pl-refresh-now"), "обновить сейчас", [D, Up]); await L.key("Enter", 500); await js(() => S.hits > h, "запрос после кнопки", 15000); let skazano = false; for (let i = 0; i < 20 && !skazano; i++) { skazano = await text("Список пришёл пустым"); await sleep(200); } say("пустой список: зритель видит строку", skazano); await sleep(3000); sverSpisok("пустой список: каналы в хранилище целы", await snimok(), good); await L.shot(`imp-${tag}-${what}-pusto.jpg`); await naKanaly(); say("пустой список: каналы на экране", await text("Канал номер ")); S.mode = "ok"; await bezSeti("пустой список: после перезапуска каналы есть"); });
// Сервер назвал дату файла, а про кэш молчит: движок вправе отдать старую копию с диска, приложение просит этого не делать.
if (what === "kesh") await part("дата файла без слов о кэше", async () => { S.lm = true; say("мастер: импорт удался", await import1("ssylka")); await izMastera(); await zhdemGid(1); S.v = 2; S.gv = 2; const h = S.hits, g = S.ghits; await kPleylistam(); await go(id("pl-refresh-now"), "обновить сейчас", [D, Up]); await L.key("Enter", 15000); say("обновить сейчас: сервер спрошен", S.hits > h && S.ghits > g, `список ${S.hits - h}, гид ${S.ghits - g}`); sverSpisok("обновить сейчас: в хранилище новый", await snimok(), cur()); sverGid("обновить сейчас: гид новый", await zhdemGid(2, 30000), 2);
  const h2 = S.hits; await reload(9000); sverSpisok(`перезапуск: в хранилище новый, запросов ${S.hits - h2}`, await snimok(), cur()); });
if (what === "poverh") await part("поверх 2.9.32", async () => {
  say("2.9.32: импорт удался", await import1("ssylka")); await izMastera(); await zhdemGid(1);
  for (let i = 0; i < 3; i++) await L.key("ArrowDown", 300); await L.key("Enter", 3500); if (!(await has(".player"))) await L.key("Enter", 3500); await sleep(6000); for (let i = 0; i < 5 && !(await foc()).startsWith("ch-"); i++) await L.key("Escape", 1200); await L.key("ArrowDown", 400);
  await L.down("Enter"); for (let i = 0; i < 12; i++) { await sleep(90); await L.down("Enter", true); } await L.up("Enter"); await sleep(900); console.log(tag, "меню канала:", (await vidno()).slice(-300)); await ok(id("cm-fav"), "в избранное", [D, Up]); await sleep(600); await naKanaly();
  await ev(`(function(){var s=JSON.parse(localStorage.getItem("skmate.settings.v1"));s.theme="light";s.plEvery=6;s.uiScale=90;s.listWrap=true;localStorage.setItem("skmate.settings.v1",JSON.stringify(s))})();0`); await reload(7000); await naKanale(); await sleep(2500);
  const a = await snimok(), J = (s, k) => JSON.parse(s.ls[k] || "null"); say("2.9.32: есть избранное и история", J(a, "skmate.favorites.v1")?.length === 1 && J(a, "skmate.history.v1")?.length >= 1, `${a.ls["skmate.favorites.v1"]} | ${a.ls["skmate.history.v1"]}`);
  await L.shot(`imp-${tag}-poverh-1.jpg`); L.root(dist); const t = Date.now(); S.off = true; await reload(1500); await naKanale(60000); console.log(tag, `новая сборка поверх, без сети: курсор на канале за ${Date.now() - t} мс`); await sleep(5000); const b = await snimok(); await L.shot(`imp-${tag}-poverh-2.jpg`);
  for (const [k, n] of [["skmate.playlists.v1", "плейлисты"], ["skmate.favorites.v1", "избранное"], ["skmate.history.v1", "история"], ["skmate.profiles.v1", "профили"]]) say(`поверх 2.9.32: ${n} на месте`, a.ls[k] && a.ls[k] === b.ls[k], b.ls[k]?.slice(0, 200));
  const sa = J(a, "skmate.settings.v1"), sb = J(b, "skmate.settings.v1"), diff = Object.keys(sa).filter((k) => JSON.stringify(sa[k]) !== JSON.stringify(sb[k])); say("поверх 2.9.32: настройки на месте", !diff.length, diff.map((k) => `${k}: ${JSON.stringify(sa[k])} > ${JSON.stringify(sb[k])}`).join("; ") || `${Object.keys(sa).length} настроек, новых ${Object.keys(sb).length - Object.keys(sa).length}`);
  sverSpisok("поверх 2.9.32: список цел", b, cur()); sverGid("поверх 2.9.32: гид прежний, без загрузки", b, 1); const lost = Object.keys(a.ls).filter((k) => !(k in b.ls)); console.log(tag, "ключей пропало:", lost.join(", ") || "нет");
  S.off = false; S.v = 2; S.gv = 2; await reload(); await rukami(); sverSpisok("поверх 2.9.32: обновление вручную", await zhdemSpisok(cur()), cur()); sverGid("поверх 2.9.32: новый гид", await zhdemGid(2), 2); const c = await snimok(); say("после обновления избранное и история целы", c.ls["skmate.favorites.v1"] === a.ls["skmate.favorites.v1"] && c.ls["skmate.history.v1"] === a.ls["skmate.history.v1"]); });
say("ошибок страницы нет", !L.errors.length, JSON.stringify(L.errors.slice(0, 3)).slice(0, 600)); for (const x of S.open) x.destroy();
const plokho = Object.keys(da).filter((k) => !da[k]); console.log(`==СВОД ${tag} ${what}: хорошо ${Object.keys(da).length - plokho.length} из ${Object.keys(da).length}${plokho.length ? "; плохо: " + plokho.join("; ") : ""}`); await L.close(); process.exit(plokho.length ? 1 : 0);
