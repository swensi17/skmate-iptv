// медиатека при закрытых адресах: node proba/rossiya.mjs <dist> <zal> <пары.json> <otkryt|zakryt|molchit>
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import { spawn } from "node:child_process";
const [dist, zal, pairsFile, how] = process.argv.slice(2), port = 5241, cdp = 9571, sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const T = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".jpg": "image/jpeg", ".woff2": "font/woff2" };
const srv = http.createServer((q, s) => { const p = decodeURIComponent(q.url.split("?")[0]);
  if (p === "/pl.m3u") { s.writeHead(200); return s.end("#EXTM3U\n#EXTINF:-1,Канал\nhttp://127.0.0.1:1/x"); }
  const F = path.join(dist, p === "/" ? "index.html" : p); if (!fs.existsSync(F) || fs.statSync(F).isDirectory()) { s.writeHead(404); return s.end(); }
  s.writeHead(200, { "Content-Type": T[path.extname(F)] ?? "application/octet-stream" }); fs.createReadStream(F).pipe(s); });
await new Promise((r) => srv.listen(port, "127.0.0.1", r));
// То же, что делает правка сервера: rt, rp, rn, rv, rvt, rvp.
const pairs = JSON.parse(fs.readFileSync(pairsFile, "utf8")), read = (f) => JSON.parse(fs.readFileSync(path.join(zal, "kino", f), "utf8")), hall = read("v1.json");
const of = (keys) => (keys.some((k) => pairs[k]) ? { rt: keys.map((k) => (pairs[k] ? `web:https://rutube.ru/play/embed/${pairs[k][0]}` : "")), rp: keys.map((k) => pairs[k]?.[1] ?? "") } : {});
const files = new Map();
for (const f of hall.films) if (f.yt) Object.assign(f, of(f.yt));
for (const t of hall.tubes) {
  Object.assign(t, of(t.v.map((v) => v[0])));
  if (!t.c) continue;
  const all = read(`tube-${t.id}-all.json`), here = all.v.filter((v) => pairs[v[0]]), rv = here.slice(0, 20), g = of(rv.map((v) => v[0]));
  if (here.length) Object.assign(t, { rn: here.length, rv, rvt: g.rt, rvp: g.rp });
  files.set(`tube-${t.id}-all.json`, Buffer.from(JSON.stringify({ ...all, ...of(all.v.map((v) => v[0])) })));
}
files.set("v1.json", Buffer.from(JSON.stringify(hall)));
const canPlay = (f) => !f.yt || f.yt.some((k) => pairs[k]);
const dir = fs.mkdtempSync(path.join(process.cwd(), "prof-"));
const cp = spawn(process.env.CHROME ?? "google-chrome", ["--headless=new", "--no-sandbox", `--remote-debugging-port=${cdp}`, `--user-data-dir=${dir}`, "--no-first-run", "--mute-audio", "--autoplay-policy=no-user-gesture-required", "--window-size=1920,1080", "about:blank"], { stdio: "ignore" });
let tab; for (let i = 0; i < 100 && !tab; i++) { await sleep(200); try { tab = (await (await fetch(`http://127.0.0.1:${cdp}/json`)).json()).find((t) => t.type === "page"); } catch { /* ещё поднимается */ } }
const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; });
let id = 0; const wait = new Map(), asked = [], errors = [];
const send = (method, params = {}) => new Promise((r) => { wait.set(++id, (d) => r(d.result ?? d)); ws.send(JSON.stringify({ id, method, params })); });
ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id) { wait.get(d.id)?.(d); wait.delete(d.id); return; }
  if (d.method === "Runtime.exceptionThrown") errors.push(d.params.exceptionDetails.exception?.description ?? d.params.exceptionDetails.text);
  if (d.method === "Network.requestWillBeSent") asked.push(d.params.request.url);
  if (d.method !== "Fetch.requestPaused") return;
  const u = d.params.request.url; if (!/skmate\.uz\/zal\//.test(u)) return; // молчащий адрес: ответа нет никогда
  const F = path.join(zal, new URL(u).pathname.replace("/zal/", "")), ok = fs.existsSync(F), body = !ok ? Buffer.alloc(0) : files.get(path.basename(F)) ?? fs.readFileSync(F);
  void send("Fetch.fulfillRequest", { requestId: d.params.requestId, responseCode: ok ? 200 : 404, responseHeaders: [{ name: "Access-Control-Allow-Origin", value: "*" }, { name: "Content-Type", value: T[path.extname(F)] ?? "application/octet-stream" }], body: body.toString("base64") }); };
const ev = async (e) => { const r = await send("Runtime.evaluate", { expression: e, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? "eval"); return r.result?.value; };
const shot = async (f) => { const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 80 }); fs.writeFileSync(`${how}-${f}.jpg`, Buffer.from(r.data, "base64")); };
const until = async (e, ms) => { const t = Date.now(); while (Date.now() - t < ms) { if (await ev(e)) return Date.now() - t; await sleep(150); } return -1; };
const CODES = { Enter: 13, Escape: 27, ArrowUp: 38, ArrowDown: 40 };
const key = async (k, ms = 400) => { const p = { key: k, code: k, windowsVirtualKeyCode: CODES[k], ...(k === "Enter" ? { text: "\r" } : {}) }; await send("Input.dispatchKeyEvent", { type: "keyDown", ...p }); await send("Input.dispatchKeyEvent", { type: "keyUp", ...p }); await sleep(ms); };
let bad = 0; const ok = (name, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", how, name, more); };
await send("Runtime.enable"); await send("Page.enable"); await send("Network.enable");
const closed = ["*nutrokstore.xyz*", "*image.tmdb.org*", "*api.themoviedb.org*", "*youtube.com*", "*youtube-nocookie.com*", "*ytimg.com*", "*googlevideo.com*"];
if (how === "otkryt") await send("Fetch.enable", { patterns: [{ urlPattern: "*skmate.uz/zal/*" }] }).then(() => send("Network.setBlockedURLs", { urls: ["*nutrokstore.xyz/skmate/tv/*"] }));
else if (how === "molchit") await send("Fetch.enable", { patterns: ["*skmate.uz/zal/*", ...closed].map((urlPattern) => ({ urlPattern })) });
else { await send("Network.setBlockedURLs", { urls: closed }); await send("Fetch.enable", { patterns: [{ urlPattern: "*skmate.uz/zal/*" }] }); }
await send("Emulation.setDeviceMetricsOverride", { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false });
await send("Page.addScriptToEvaluateOnNewDocument", { source: `if(location.port==="${port}"&&!localStorage.getItem("skmate.playlists.v1")){const S=(k,v)=>localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v));S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"http://127.0.0.1:${port}/pl.m3u"}],activeId:"1"});S("skmate.settings.v1",{language:"ru",theme:"dark",epgShared:false,weatherOn:false,updateOnStart:false,preview:false});for(const k of ["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275","skmate.quickZoom280"])S(k,"1");S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});}` });
const go = async () => { await send("Page.navigate", { url: `http://127.0.0.1:${port}/index.html?layout=tv` }); await until(`!!document.querySelector('[data-focus=nav-kino]')`, 20000); await sleep(800); await ev(`document.querySelector('[data-focus=nav-kino]').click()`); };
const pics = () => ev(`(()=>{const a=[...document.querySelectorAll('.kn-row img')].filter(i=>i.getBoundingClientRect().top<innerHeight&&i.getBoundingClientRect().left<innerWidth&&i.getBoundingClientRect().right>0);const g=a.filter(i=>i.naturalWidth>0);return JSON.stringify({видно:a.length,есть:g.length,букв:[...document.querySelectorAll('.kn-row .badge')].filter(i=>i.getBoundingClientRect().top<innerHeight&&i.getBoundingClientRect().left<innerWidth).length,ждут:[...document.querySelectorAll('.kn-row .wait')].filter(i=>i.getBoundingClientRect().top<innerHeight&&i.getBoundingClientRect().left<innerWidth).length,откуда:[...new Set(g.map(i=>new URL(i.src).host))]})})()`);
const rowsNow = () => ev(`JSON.stringify([...document.querySelectorAll('.kn-row h3')].map(x=>x.textContent))`).then(JSON.parse);
const film = async (id, tag, ms) => {
  await go(); await until(`!!document.querySelector('.kn-card')`, 25000); await sleep(1500);
  // Через поиск медиатеки: он тоже смотрит в отобранный каталог.
  await ev(`document.querySelector('[data-focus=kn-search]').click()`); await sleep(900);
  await ev(`(()=>{const i=document.querySelector('input');i.focus();i.value=${JSON.stringify(hall.films.find((f) => f.id === id).n)};i.dispatchEvent(new Event('input',{bubbles:true}))})()`); await key("Enter", 1500);
  const there = await ev(`!!document.querySelector('[data-focus="kn-g-f:kino:${id}"]')`);
  if (!there) { await shot(`3-${tag}-net`); return { there, src: "", err: "", at: 0, seen: [] }; }
  await ev(`document.querySelector('[data-focus="kn-g-f:kino:${id}"]').click()`); await until(`!!document.querySelector('[data-focus^="vd-play"],[data-focus^="vd-resume"],[data-focus^="vd-start"]')`, 8000); await sleep(5000);
  const trailer = await ev(`!!document.querySelector('[data-focus=vd-trailer]')`); await shot(`3-${tag}-stranica`);
  if (!ms) return { there, trailer };
  await ev(`document.querySelector('[data-focus^="vd-play"],[data-focus^="vd-resume"],[data-focus^="vd-start"]').click()`);
  const from = Date.now(), seen = []; let state = "";
  while (Date.now() - from < ms) { const [src, err, at] = JSON.parse(await ev(`JSON.stringify([document.querySelector('.site iframe')?.src??'',document.querySelector('.pv-error')?.innerText.replace(/\\s+/g,' ')??'',+(document.querySelector('.pv-video')?.currentTime??0).toFixed(1)])`)); const s = `${src.slice(8, 60)} ${err}`; if (s !== state) { state = s; seen.push(`${Date.now() - from} мс: ${s}`); } if (err || at > 12) { await shot(`3-${tag}`); return { there, trailer, src, err, at, seen }; } await sleep(250); }
  await shot(`3-${tag}`); return { there, trailer, src: "", err: "", at: 0, seen };
};
const mosf = hall.films.filter((f) => f.k === "m" && f.yt?.length === 1 && f.y >= (hall.since ?? 0));
const withRt = mosf.filter((f) => pairs[f.yt[0]] && f.n !== "Белый тигр").sort((a, b) => b.v - a.v)[0], without = mosf.filter((f) => !canPlay(f)).sort((a, b) => b.v - a.v)[0];
const say = (x) => x.seen.join(" | ");
/** Что видно зрителю: ролики и фильмы во всех рядах, без тех, что нечем играть. */
const lost = () => ev(`JSON.stringify([...document.querySelectorAll('.kn-page [data-focus]')].map(x=>x.dataset.focus))`).then((x) => JSON.parse(x)).then((ids) => {
  const byId = new Map(hall.films.map((f) => [f.id, f])); return ids.filter((x) => { const m = /f:kino:(.*)$/.exec(x); if (!m) return false; const f = byId.get(m[1]); return m[1].startsWith("tube-") ? !pairs[m[1].slice(5)] : f ? !canPlay(f) : false; }); });
const wholePage = async () => { const h = await ev(`document.querySelector('.kn-page').scrollHeight`); for (let y = 0; y < h; y += 900) { await ev(`document.querySelector('.kn-page').scrollTop=${y}`); await sleep(250); } await ev(`document.querySelector('.kn-page').scrollTop=0`); await sleep(400); };
try {
  await go(); let t = await until(`!!document.querySelector('.kn-card')`, 25000); ok("медиатека открылась", t >= 0, `${t} мс`);
  if (how === "otkryt") {
    await sleep(9000); const rows = await rowsNow(); await shot("1-mediateka"); console.log(rows.length, rows.join("; "));
    await wholePage(); ok("открыт: видны и ролики без Rutube", (await lost()).length > 100, String((await lost()).length));
    ok("закрытость не записана", !(await ev(`localStorage.getItem('skmate.tubeClosed.v1')`)));
    const r = await film(without.id, "bez_rt", 0); ok("открыт: фильм без rt находится", r.there, `${without.n}, кнопка Трейлер: ${r.trailer}`);
  } else {
    t = await until(`!!localStorage.getItem('skmate.tubeClosed.v1')`, 30000); ok("проба поняла, что YouTube закрыт", t >= 0, `${t} мс`);
    await sleep(9000); const rows = await rowsNow(), p = await pics(); await shot("1-mediateka"); console.log(rows.length, rows.join("; ")); ok("картинки на первом экране", JSON.parse(p).есть >= 8, p);
    await wholePage(); const bad1 = await lost(); ok("закрыт: нет ни одного ролика только с YouTube", bad1.length === 0, bad1.slice(0, 5).join(" "));
    const n = rows.indexOf("Технологии и авто") >= 0 ? "Технологии и авто" : rows.find((x) => hall.tubes.some((y) => y.n === x));
    await ev(`(()=>{const r=[...document.querySelectorAll('.kn-row')].find(r=>r.querySelector('h3')?.textContent===${JSON.stringify(n)});r.scrollIntoView({block:'start'});r.querySelectorAll('.kn-card')[2].focus()})()`); await sleep(6000);
    const at = () => ev(`JSON.stringify([document.activeElement?.dataset?.focus,Math.round(document.activeElement?.getBoundingClientRect().top),Math.round(document.activeElement?.getBoundingClientRect().left)])`).then(JSON.parse);
    await shot("2-kanal"); console.log(n, await pics());
    if (how === "zakryt") {
      const was = await at(); await send("Network.setBlockedURLs", { urls: closed.filter((x) => !/youtube|ytimg|googlevideo/.test(x)) });
      t = await until(`!localStorage.getItem('skmate.tubeClosed.v1')`, 100000); ok("открылся на ходу: замечено без перезапуска", t >= 0, `${t} мс`); await sleep(6000);
      const now = await at(), more = await rowsNow(); ok("курсор на той же карточке и на том же месте", now[0] === was[0] && Math.abs(now[1] - was[1]) < 6 && Math.abs(now[2] - was[2]) < 6, `${was} / ${now}`); ok("ряды вернулись", more.length > rows.length, `${rows.length} и ${more.length}`); await shot("4-otkrylsya");
      await send("Network.setBlockedURLs", { urls: closed }); await ev(`localStorage.setItem('skmate.tubeClosed.v1',String(Date.now()+8e7))`);
    }
    // Канал целиком.
    await go(); await until(`!!document.querySelector('.kn-card')`, 25000); await sleep(1500);
    if (await ev(`(()=>{const r=[...document.querySelectorAll('.kn-row')].find(r=>r.querySelector('h3')?.textContent===${JSON.stringify(n)});r.scrollIntoView();return !!r})()`)) { await sleep(1500); const all = await ev(`(()=>{const r=[...document.querySelectorAll('.kn-row')].find(r=>r.querySelector('h3')?.textContent===${JSON.stringify(n)}).querySelector('.kn-all');const t=r?.innerText;r?.click();return t})()`); await sleep(8000); console.log("все ролики:", all, "высота", await ev(`document.querySelector('.kn-page').scrollHeight`)); ok("канал целиком: лишнего нет", (await lost()).length === 0); await shot("2-kanal-ves"); await key("Escape", 800); }
    let r = await film(withRt.id, "s_rt", 60000); ok("фильм с rt: сразу Rutube, играет", r.at > 12 && !/youtube/.test(say(r)), `${withRt.n}: ${r.at} с, ${say(r)}`); ok("кнопки Трейлер нет", r.there && !r.trailer);
    r = await film(without.id, "bez_rt", 0); ok("фильма без rt нет и в поиске", !r.there, without.n);
    const tiger = hall.films.find((f) => f.n === "Белый тигр" && f.rt); if (tiger && how === "zakryt") { r = await film(tiger.id, "18plus", 40000); console.log("с отметкой 18+:", r.at, r.err, say(r)); }
  }
  ok("ошибок страницы нет", errors.length === 0, errors.slice(0, 3).join(" / "));
} catch (e) { bad++; console.log("сбой", e); await shot("sboi"); }
cp.kill(); srv.close(); await sleep(800); try { fs.rmSync(dir, { recursive: true, force: true }); } catch { /* занято */ }
process.exit(bad ? 1 : 0);
