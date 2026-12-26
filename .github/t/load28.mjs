// node load28.mjs <pk dir: one unpacked package per version> <reps>: starts on Chromium 47 (Tizen 3) with a slowed CPU,
// from the package and from the build kept after an update, as on the TV (file://)
import fs from "node:fs"; import http from "node:http"; import path from "node:path"; import { spawn, execSync } from "node:child_process";
const [P, REPS] = [path.resolve(process.argv[2]), Number(process.argv[3] ?? 5)], CPUS = process.env.CPUS ?? "0.25", ONLY = process.env.ONLY ? new RegExp(process.env.ONLY) : null;
const sleep = (n) => new Promise((r) => setTimeout(r, n)); const PORT = 8791, M = Number(process.env.CH ?? 3000);
const pl = "#EXTM3U\n" + Array.from({ length: M }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 60}",Канал номер ${i} HD\nhttp://127.0.0.1:${PORT}/live/${i}`).join("\n");
let live = 0, serve = "", got = 0; const CORS = { "Access-Control-Allow-Origin": "*" };
http.createServer((q, s) => { const p = decodeURIComponent(q.url.split("?")[0]);
  if (p === "/pl.m3u") { s.writeHead(200, CORS); return s.end(pl); }
  if (p.startsWith("/live/")) { if (!live) live = Date.now(); s.writeHead(404, CORS); return s.end(); }
  const f = path.join(P, serve, p); if (p.startsWith("/ota/")) { const g = path.join(P, serve, p.slice(5)); if (fs.existsSync(g)) { const b = fs.readFileSync(g); got += b.length; s.writeHead(200, CORS); return s.end(b); } }
  s.writeHead(404, CORS); s.end(); }).listen(PORT, "127.0.0.1");
const seed = `<script>(function(){try{var S=function(k,v){if(localStorage.getItem(k)===null)localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v))};S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"http://127.0.0.1:${PORT}/pl.m3u"}],activeId:"1"});S("skmate.settings.v1",{language:"${process.env.LANGUAGE_TV ?? "ru"}",theme:"dark",epgShared:false,weatherOn:false,updateOnStart:false,metadataOn:false});["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275"].forEach(function(k){S(k,"1")});S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.ota.off","1");S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"})}catch(e){}
var T=window.__T={idb:0,n:0,js:[],err:[]};window.addEventListener("error",function(e){T.err.push(String(e.message||(e.target&&e.target.src)).slice(0,120))},true);var now=function(){return Math.round(performance.now())};
var g=IDBObjectStore.prototype.get;IDBObjectStore.prototype.get=function(k){var r=g.call(this,k);if(this.name==="files")r.addEventListener("success",function(){var v=r.result;if(v&&v.size){T.idb+=v.size;T.n++;T.idbEnd=now()}});return r};
var a=Node.prototype.appendChild;Node.prototype.appendChild=function(c){if(c&&c.tagName==="SCRIPT"&&c.src){var t=now(),o={s:String(c.src).split("/").pop().slice(0,22),at:t};T.js.push(o);c.addEventListener("load",function(){o.end=now()})}return a.call(this,c)};
(function go(){var p=document.getElementById("app");if(p&&p.firstChild&&!T.app)T.app=now();if(p&&!T.row&&document.querySelector(".lrow,.vrow")){T.row=now();return}requestAnimationFrame(go)})()})()</script>`;
const UA = "Mozilla/5.0 (SMART-TV; Linux; Tizen 3.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/3.0 TV Safari/538.1", KEY = fs.existsSync("testkey.pub") ? fs.readFileSync("testkey.pub", "utf8").trim() : "";
const REAL = "wH/bZZAXVNmtBjdxZbse/jcicgr9Djc071sEZDLOCyY=";
/** The package under test: seeded, with the test key where the kept build is ours, and older than what it keeps. */
function prepare(shell, kept) { const d = path.resolve("run"); execSync(`sudo rm -rf ${d} && mkdir -p ${d}/profile && cp -r ${P}/${shell} ${d}/app && chmod -R 777 ${d}`);
  let h = fs.readFileSync(d + "/app/index.html", "utf8").replace("<head>", "<head>" + seed).replace(/<script src="\$WEBAPIS[^>]*><\/script>/, "");
  if (kept) h = h.replace(/"build":\d+/g, '"build":1000'); fs.writeFileSync(d + "/app/index.html", h);
  if (kept && JSON.parse(fs.readFileSync(`${P}/${kept}/update-old.json`, "utf8")).test) { /* never */ }
  if (KEY && kept?.startsWith("new")) { const f = d + "/app/shell.js"; fs.writeFileSync(f, fs.readFileSync(f, "utf8").replace(REAL, KEY)); } }
let id = 0, wait = new Map(), ws;
async function chrome(cpus) { try { execSync("docker rm -f tv 2>/dev/null"); } catch { /* none */ }
  spawn("docker", ["run", "--rm", "--name", "tv", `--cpus=${cpus}`, "--net=host", "-v", process.cwd() + ":/w", "tvimg", "bash", "-c", `rm -f /w/run/profile/Singleton*; xvfb-run -a -s "-screen 0 1920x1080x24" /w/c47/chrome-linux/chrome --no-sandbox --no-first-run --disable-gpu --disable-web-security --allow-file-access-from-files --user-data-dir=/w/run/profile --remote-debugging-port=9333 --window-size=1920,1080 --window-position=0,0 --kiosk --user-agent="${UA}" --host-resolver-rules="MAP * ~NOTFOUND , EXCLUDE 127.0.0.1" about:blank`], { stdio: "ignore" });
  let tab; for (let i = 0; i < 120 && !tab; i++) { await sleep(500); try { tab = (await (await fetch("http://127.0.0.1:9333/json")).json()).find((t) => t.type === "page" && t.webSocketDebuggerUrl); } catch { /* not yet */ } }
  if (!tab) throw new Error("no chromium"); ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; }); wait = new Map(); ws.onmessage = (m) => { const x = JSON.parse(m.data); if (x.id) { wait.get(x.id)?.(x.result ?? x); wait.delete(x.id); } }; await send("Page.enable"); }
const send = (method, params = {}) => new Promise((r) => { wait.set(++id, r); ws.send(JSON.stringify({ id, method, params })); }), ev = async (expression) => { const r = await Promise.race([send("Runtime.evaluate", { expression, returnByValue: true }), sleep(20000)]); return r?.result?.value; };
const cpu = (n) => { try { execSync(`docker update --cpus=${n} tv`, { stdio: "ignore" }); } catch (e) { console.log("CHECK cpu ERR", String(e).slice(0, 100)); } };
const go = async (u) => { await send("Page.navigate", { url: u }); }; const HOME = "file:///w/run/app/index.html";
const until = async (js, ms) => { for (let t = 0; t < ms; t += 250) { if (await ev(js)) return true; await sleep(250); } return false; };
const med = (l) => { const s = l.filter((x) => typeof x === "number" && !isNaN(x)).sort((x, y) => x - y); return s.length ? s[s.length >> 1] : null; };
const shot = async (f) => { const r = await Promise.race([send("Page.captureScreenshot", { format: "png" }), sleep(20000)]); fs.mkdirSync("out", { recursive: true }); if (r?.data) fs.writeFileSync("out/" + f + ".png", Buffer.from(r.data, "base64")); };
const vs = fs.readdirSync(P).sort(), cases = [];
for (const v of vs) cases.push([v, null]); for (const v of vs) cases.push([v.startsWith("new") ? v : v, v]); for (const s of vs.filter((x) => !x.startsWith("new"))) for (const k of vs) if (k !== s && k > s) cases.push([s, k]);
if (process.env.LIST) { for (const c of cases) console.log(c.join(">")); process.exit(0); }
for (const [shell, kept] of cases) { const name = kept ? `kept ${kept} in shell ${shell}` : `package ${shell}`; if (ONLY && !ONLY.test(name)) continue;
  try { prepare(shell, kept); serve = kept ?? shell; await chrome("4"); await go(HOME); const up = await until("window.__T&&__T.row", 60000); if (!up) { console.log("CHECK", name, "ERR first", await ev("JSON.stringify(window.__T||0)")); await shot("first-" + name.replace(/\W+/g, "_")); continue; }
    await sleep(4000); let dl = null;
    if (kept) { await ev(`localStorage.setItem("skmate.ota.off","0");localStorage.setItem("skmate.ota.source","http://127.0.0.1:${PORT}/ota/update-old.json");localStorage.setItem("skmate.ota.checkAfter","500")`); got = 0; const t0 = Date.now(); await go("about:blank"); await sleep(300); await go(HOME); const ok = await until(`(JSON.parse(localStorage["skmate.ota.old.v1"]||"{}").candidate||{}).build`, 90000); dl = [Date.now() - t0, got]; if (!ok) { console.log("CHECK", name, "ERR not fetched", got, await ev(`localStorage["skmate.ota.error"]+" "+localStorage["skmate.ota.old.v1"]`)); continue; } await ev(`localStorage.setItem("skmate.ota.off","1")`); }
    const all = []; let trial = null; const want = kept ? JSON.parse(JSON.parse(fs.readFileSync(`${P}/${kept}/update-old.json`, "utf8")).payload).version : null;
    for (let i = 0; i < REPS + 1; i++) { await go("about:blank"); await sleep(1200); cpu(CPUS); await sleep(300); live = 0; await go(HOME); await until("window.__T&&__T.row", 120000); await sleep(100); for (let t = 0; t < 12000 && !live; t += 200) await sleep(200); cpu("4"); await sleep(500);
      const r = JSON.parse((await ev(`JSON.stringify({app:__T.app,row:__T.row,idb:__T.idb,n:__T.n,idbEnd:__T.idbEnd,js:__T.js,err:__T.err.slice(0,3),t0:performance.timing.navigationStart,old:document.documentElement.className.indexOf("old-tv")>=0,ota:localStorage["skmate.ota.old.v1"]||"",e:localStorage["skmate.ota.error"]||""})`)) ?? "{}");
      r.live = live ? live - r.t0 : null; const e = r.js?.filter((x) => x.end) ?? []; r.scripts = e.map((x) => `${x.s}:${x.at}-${x.end}`); if (i === 0) trial = r; else all.push(r); if (i === 0 && kept) await sleep(kept ? 21000 : 0); }
    const kb = (n) => Math.round((n ?? 0) / 1024); const m = (f) => med(all.map(f));
    console.log("CHECK", name, JSON.stringify({ app: m((r) => r.app), row: m((r) => r.row), rows: all.map((r) => r.row), live: m((r) => r.live), readKB: kb(m((r) => r.idb)), files: m((r) => r.n), readEnd: m((r) => r.idbEnd), first: kept ? { app: trial.app, row: trial.row } : undefined, dl, want, err: all[0]?.err, ota: kept ? all.at(-1)?.ota.slice(0, 200) : undefined, e: all.at(-1)?.e })); console.log("CHECK   scripts", all.at(-1)?.scripts?.join(" ")); await shot(name.replace(/\W+/g, "_"));
  } catch (e) { console.log("CHECK", name, "ERR", String(e).slice(0, 200)); } finally { try { ws.close(); } catch { /* gone */ } } }
try { execSync("docker rm -f tv"); } catch { /* gone */ } process.exit(0);
