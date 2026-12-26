// node load28.mjs <pk dir: one unpacked package per version> <reps>: starts on Chromium 47 (Tizen 3) with a slowed CPU,
// from the package and from the build kept after an update, as on the TV (file://)
import fs from "node:fs"; import http from "node:http"; import path from "node:path"; import { spawn, execSync } from "node:child_process";
const [P, REPS] = [path.resolve(process.argv[2]), Number(process.argv[3] ?? 5)], CPUS = process.env.CPUS ?? "0.25", LINE = process.env.LINE ?? "old", UPD = LINE === "old" ? "update-old.json" : "update.json", STATE = LINE === "old" ? "skmate.ota.old.v1" : "skmate.ota.v1", ONLY = process.env.ONLY ? new RegExp(process.env.ONLY) : null;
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
var g=IDBObjectStore.prototype.get;IDBObjectStore.prototype.get=function(k){var r=g.call(this,k);if(this.name==="files")r.addEventListener("success",function(){var v=r.result;if(v&&v.size){T.idb+=v.size;T.n++;T.idb0=T.idb0||now();T.idbEnd=now()}});return r};
var a=Node.prototype.appendChild;Node.prototype.appendChild=function(c){if(c&&c.tagName==="SCRIPT"&&c.src){var t=now(),o={s:String(c.src).split("/").pop().slice(0,22),at:t};T.js.push(o);c.addEventListener("load",function(){o.end=now()})}return a.call(this,c)};
(function go(){var p=document.getElementById("app");if(p&&p.firstChild&&!T.app)T.app=now();if(p&&!T.row&&document.querySelector(".lrow,.vrow")){T.row=now();return}requestAnimationFrame(go)})()})()</script>`;
const UA = "Mozilla/5.0 (SMART-TV; Linux; Tizen 3.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/3.0 TV Safari/538.1", KEY = fs.existsSync("testkey.pub") ? fs.readFileSync("testkey.pub", "utf8").trim() : "";
const REAL = "wH/bZZAXVNmtBjdxZbse/jcicgr9Djc071sEZDLOCyY=";
/** The package under test: seeded, with the test key where the kept build is ours, and older than what it keeps. */
function prepare(shell, kept) { if (kept && !fs.existsSync(`${P}/${kept}/${UPD}`)) throw new Error("no manifest"); const d = path.resolve("run"); execSync(`sudo rm -rf ${d} && mkdir -p ${d}/profile && cp -r ${P}/${shell} ${d}/app && chmod -R 777 ${d}`);
  let h = fs.readFileSync(d + "/app/index.html", "utf8").replace("<head>", "<head>" + seed).replace(/<script src="\$WEBAPIS[^>]*><\/script>/, "");
  if (kept) h = h.replace(/"build":\d+/g, '"build":1000'); fs.writeFileSync(d + "/app/index.html", h);
  if (kept && JSON.parse(fs.readFileSync(`${P}/${kept}/${UPD}`, "utf8")).test) { /* never */ }
  if (KEY && kept?.startsWith("new")) { const f = d + "/app/shell.js"; fs.writeFileSync(f, fs.readFileSync(f, "utf8").replace(REAL, KEY)); } }
let id = 0, wait = new Map(), ws;
async function chrome(cpus) { try { execSync("docker rm -f tv 2>/dev/null"); } catch { /* none */ }
  spawn("docker", ["run", "--rm", "--name", "tv", `--cpus=${cpus}`, "--net=host", "-v", process.cwd() + ":/w", "tvimg", "bash", "-c", `rm -f /w/run/profile/Singleton*; xvfb-run -a -s "-screen 0 1920x1080x24" /w/chr/chrome-linux/chrome --no-sandbox --no-first-run --disable-gpu --disable-web-security --allow-file-access-from-files --user-data-dir=/w/run/profile --remote-debugging-port=9333 --window-size=1920,1080 --window-position=0,0 --kiosk --user-agent="${UA}" --host-resolver-rules="MAP * ~NOTFOUND , EXCLUDE 127.0.0.1" about:blank`], { stdio: "ignore" });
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
// a profile of the start: where the time goes, by function
const v = process.env.V ?? "new"; prepare(v, null); await chrome("4"); await go(HOME); await until("window.__T&&__T.row", 60000); await sleep(9000);
const tot = new Map(), incl = new Map(); let all = 0; const N = 6, src = {};
const snip = (u, l, c) => { const f = String(u).replace("file:///w/run/app/", ""); try { src[f] ??= fs.readFileSync(`${P}/${v}/${f}`, "utf8").split("\n"); return src[f][l]?.slice(c, c + 90).replace(/\s+/g, " "); } catch { return ""; } };
await send("Profiler.enable"); await send("Profiler.setSamplingInterval", { interval: 500 });
for (let k = 0; k < N; k++) { await go("about:blank"); await sleep(700); await send("Network.enable"); await send("Network.setCacheDisabled", { cacheDisabled: true }); await send("Profiler.start"); await go(HOME); await until("window.__T&&__T.row", 60000); const { profile } = await send("Profiler.stop"); const el = await ev("__T.row"); console.log("CHECK prof row", el);
  const seen = []; const walk = (n, path) => { const cf = n.callFrame ?? n, key = [cf.functionName || "(anon)", String(cf.url).split("/").pop().slice(0, 18), (cf.lineNumber ?? 0), (cf.columnNumber ?? 0), cf.url].join("|"); const h = n.hitCount ?? 0; if (!/idle|^\(root/.test(key)) { all += h; tot.set(key, (tot.get(key) ?? 0) + h); } let sum = h; for (const c of n.children ?? []) sum += walk(c, path); incl.set(key, (incl.get(key) ?? 0) + sum); return sum; }; walk(profile.head ?? profile.nodes?.[0]); }
const show = (m, t) => { console.log("CHECK ==", t, "samples per start", Math.round(all / N)); for (const [k, h] of [...m].sort((a, b) => b[1] - a[1]).slice(0, 45)) { const [f, , l, c, u] = k.split("|"); console.log("CHECK ", (100 * h / all).toFixed(1) + "%", f, l + ":" + c, snip(u, +l - (/^file/.test(u) ? 1 : 0), Math.max(0, +c - 1)) ); } };
show(tot, "self"); show(incl, "inclusive"); execSync("docker rm -f tv"); process.exit(0);
