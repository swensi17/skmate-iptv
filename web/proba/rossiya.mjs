// медиатека при закрытых адресах: node proba/rossiya.mjs <dist> <zal> <пары.json> <vse|molchit>
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import { spawn } from "node:child_process";
const [dist, zal, pairsFile, how] = process.argv.slice(2), port = 5241, cdp = 9571, sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const T = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".jpg": "image/jpeg", ".woff2": "font/woff2" };
const srv = http.createServer((q, s) => { const p = decodeURIComponent(q.url.split("?")[0]);
  if (p === "/pl.m3u") { s.writeHead(200); return s.end("#EXTM3U\n#EXTINF:-1,Канал\nhttp://127.0.0.1:1/x"); }
  const F = path.join(dist, p === "/" ? "index.html" : p); if (!fs.existsSync(F) || fs.statSync(F).isDirectory()) { s.writeHead(404); return s.end(); }
  s.writeHead(200, { "Content-Type": T[path.extname(F)] ?? "application/octet-stream" }); fs.createReadStream(F).pipe(s); });
await new Promise((r) => srv.listen(port, "127.0.0.1", r));
const pairs = JSON.parse(fs.readFileSync(pairsFile, "utf8")), hall = JSON.parse(fs.readFileSync(path.join(zal, "kino/v1.json"), "utf8")), rt = (k) => (pairs[k] ? `web:https://rutube.ru/play/embed/${pairs[k]}` : "");
const withRt = [], without = [];
for (const f of hall.films) if (f.k === "m" && f.yt?.length === 1 && f.y >= (hall.since ?? 0)) (pairs[f.yt[0]] ? withRt : without).push(f);
for (const f of hall.films) if (f.yt?.some((k) => pairs[k])) f.rt = f.yt.map(rt);
for (const t of hall.tubes) t.rt = t.v.map((v) => rt(v[0]));
const mine = [...withRt.slice(0, 3), ...without.slice(0, 1)]; mine.forEach((f) => { f.w = "mine"; });
hall.films = [...mine, ...hall.films.filter((f) => !mine.includes(f))];
hall.since = 0;
const first = Buffer.from(JSON.stringify(hall));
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
  const F = path.join(zal, new URL(u).pathname.replace("/zal/", "")), ok = fs.existsSync(F), body = !ok ? Buffer.alloc(0) : /v1\.json$/.test(F) ? first : fs.readFileSync(F);
  void send("Fetch.fulfillRequest", { requestId: d.params.requestId, responseCode: ok ? 200 : 404, responseHeaders: [{ name: "Access-Control-Allow-Origin", value: "*" }, { name: "Content-Type", value: T[path.extname(F)] ?? "application/octet-stream" }], body: body.toString("base64") }); };
const ev = async (e) => { const r = await send("Runtime.evaluate", { expression: e, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? "eval"); return r.result?.value; };
const shot = async (f) => { const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 80 }); fs.writeFileSync(`${how}-${f}.jpg`, Buffer.from(r.data, "base64")); };
const until = async (e, ms) => { const t = Date.now(); while (Date.now() - t < ms) { if (await ev(e)) return Date.now() - t; await sleep(150); } return -1; };
const CODES = { Enter: 13, Escape: 27, ArrowUp: 38, ArrowDown: 40 };
const key = async (k, ms = 400) => { const p = { key: k, code: k, windowsVirtualKeyCode: CODES[k], ...(k === "Enter" ? { text: "\r" } : {}) }; await send("Input.dispatchKeyEvent", { type: "keyDown", ...p }); await send("Input.dispatchKeyEvent", { type: "keyUp", ...p }); await sleep(ms); };
let bad = 0; const ok = (name, got, more = "") => { if (!got) bad++; console.log(got ? "да " : "НЕТ", how, name, more); };
await send("Runtime.enable"); await send("Page.enable"); await send("Network.enable");
const closed = ["*nutrokstore.xyz*", "*image.tmdb.org*", "*api.themoviedb.org*", "*youtube.com*", "*youtube-nocookie.com*", "*ytimg.com*", "*googlevideo.com*"];
if (how === "molchit") await send("Fetch.enable", { patterns: ["*skmate.uz/zal/*", ...closed].map((urlPattern) => ({ urlPattern })) });
else { await send("Network.setBlockedURLs", { urls: closed }); await send("Fetch.enable", { patterns: [{ urlPattern: "*skmate.uz/zal/*" }] }); }
await send("Emulation.setDeviceMetricsOverride", { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false });
await send("Page.addScriptToEvaluateOnNewDocument", { source: `if(location.port==="${port}"&&!localStorage.getItem("skmate.playlists.v1")){const S=(k,v)=>localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v));S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"http://127.0.0.1:${port}/pl.m3u"}],activeId:"1"});S("skmate.settings.v1",{language:"ru",theme:"dark",epgShared:false,weatherOn:false,updateOnStart:false,preview:false});for(const k of ["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275","skmate.quickZoom280"])S(k,"1");S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});}` });
const go = async () => { await send("Page.navigate", { url: `http://127.0.0.1:${port}/index.html?layout=tv` }); await until(`!!document.querySelector('[data-focus=nav-kino]')`, 20000); await sleep(800); await ev(`document.querySelector('[data-focus=nav-kino]').click()`); };
const pics = () => ev(`(()=>{const a=[...document.querySelectorAll('.kn-row img')].filter(i=>i.getBoundingClientRect().top<innerHeight&&i.getBoundingClientRect().left<innerWidth&&i.getBoundingClientRect().right>0);const g=a.filter(i=>i.naturalWidth>0);return JSON.stringify({видно:a.length,есть:g.length,букв:[...document.querySelectorAll('.kn-row .badge')].filter(i=>i.getBoundingClientRect().top<innerHeight&&i.getBoundingClientRect().left<innerWidth).length,ждут:[...document.querySelectorAll('.kn-row .wait')].filter(i=>i.getBoundingClientRect().top<innerHeight&&i.getBoundingClientRect().left<innerWidth).length,откуда:[...new Set(g.map(i=>new URL(i.src).host))]})})()`);
try {
  await go(); let t = await until(`!!document.querySelector('.kn-card')`, 25000); ok("медиатека открылась", t >= 0, `${t} мс`);
  await sleep(9000); let p = await pics(); ok("постеры на первом экране", JSON.parse(p).есть > 5, p); await shot("1-mediateka");
  const rows = await ev(`[...document.querySelectorAll('.kn-row h3')].map(x=>x.textContent).join('; ')`); console.log(rows);
  for (const name of ["Студии", "Недавно добавленные", "Зона Лазерсона", "Технологии и авто", "Отечественные студии", "Детективы"]) {
    if (!(await ev(`(()=>{const r=[...document.querySelectorAll('.kn-row')].find(r=>r.querySelector('h3')?.textContent===${JSON.stringify(name)});r&&r.scrollIntoView({block:'start'});return !!r})()`))) continue;
    await sleep(6000); console.log(name, await pics()); await shot("2-" + name.replace(/ /g, "_")); }
  const play = async (f, tag, ms) => {
    await go(); await until(`!!document.querySelector('.kn-card')`, 25000); await sleep(1500);
    await ev(`(()=>{const c=[...document.querySelectorAll('.kn-row')].find(r=>r.querySelector('h3')?.textContent==="Недавно добавленные").querySelector('[data-focus$="${f.id}"]');c.click()})()`);
    await until(`!!document.querySelector('[data-focus^="vd-play"],[data-focus^="vd-resume"],[data-focus^="vd-start"]')`, 8000); await sleep(1500); await shot(`3-${tag}-stranica`); asked.length = 0;
    await ev(`document.querySelector('[data-focus^="vd-play"],[data-focus^="vd-resume"],[data-focus^="vd-start"]').click()`);
    const from = Date.now(), seen = []; let state = "";
    while (Date.now() - from < ms) { const now = await ev(`JSON.stringify([document.querySelector('.site iframe')?.src??'',document.querySelector('.pv-error')?.innerText.replace(/\\s+/g,' ')??'',+(document.querySelector('.pv-video')?.currentTime??0).toFixed(1),document.querySelector('.site')?.className])`); const [src, err, at, cls] = JSON.parse(now); const s = [src.slice(8, 60), err, cls].join(" "); if (s !== state) { state = s; seen.push(`${Date.now() - from} мс: ${s}`); } if (err || (at > 6 && /rutube/.test(src))) { await sleep(1500); await shot(`3-${tag}`); return { src, err, at, seen, ms: Date.now() - from }; } await sleep(250); }
    await shot(`3-${tag}`); return { src: "", err: "", at: 0, seen };
  };
  const say = (x) => x.seen.join(" | ");
  let r = await play(withRt[0], "pervyi", 75000); ok("фильм с rt: играет Rutube", r.at > 6, `${withRt[0].n}: ${say(r)}`);
  ok("закрытость YouTube запомнена", !!(await ev(`localStorage.getItem('skmate.tubeClosed.v1')`)));
  if (r.at > 6) { await key("ArrowDown", 700); await shot("3-pervyi-knopki"); }
  r = await play(withRt[1], "vtoroi", 60000); ok("второй фильм: Rutube сразу, YouTube не спрошен", r.at > 6 && !/youtube/.test(say(r)), `${withRt[1].n}: ${say(r)}`);
  r = await play(without[0], "bez_rt", 40000); ok("без rt: короткое сообщение", /YouTube здесь не открывается/.test(r.err), `${r.err} | ${say(r)}`);
  r = await play(withRt[0], "s_mesta", 60000); console.log("тот же фильм снова:", r.at, say(r));
  ok("ошибок страницы нет", errors.length === 0, errors.slice(0, 3).join(" / "));
} catch (e) { bad++; console.log("сбой", e); await shot("sboi"); }
cp.kill(); srv.close(); await sleep(800); try { fs.rmSync(dir, { recursive: true, force: true }); } catch { /* занято */ }
process.exit(bad ? 1 : 0);
