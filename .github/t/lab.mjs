// node lab.mjs <was|new> [shells,comma] [scenarios,comma]   real shells of the packages, small signed builds, one Chrome
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import os from "node:os"; import { spawn } from "node:child_process"; import { createHash, generateKeyPairSync, sign } from "node:crypto"; import { createRequire } from "node:module";
const HERE = path.dirname(process.argv[1]), WEB = process.env.WEB, CHROME = process.env.CHROME;
const [, , KIND = "was", SH = "", SC = ""] = process.argv;
const esbuild = createRequire(path.join(WEB, "package.json"))("esbuild");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const { publicKey, privateKey } = generateKeyPairSync("ed25519");
const PUB = publicKey.export({ type: "spki", format: "der" }).subarray(-32).toString("base64");
const NACL = fs.readFileSync(path.join(WEB, "node_modules/tweetnacl/nacl-fast.min.js"));
const SHELLS = Object.fromEntries((SH || "s12,s15,s17,s18,s19" + (KIND === "new" ? ",cur" : "")).split(",").map((n) => [n, fs.readFileSync(n === "cur" ? path.join(WEB, "apps/tv/platform/shell/shell.js") : path.join(HERE, n + ".js"), "utf8").replace(/PUBLIC_KEY = "[^"]+"/, `PUBLIC_KEY = "${PUB}"`)]));
// The app's own part of the update, as it is in the build
const src = KIND === "was" ? path.join(HERE, "was") : path.join(WEB, "apps/tv/src/state");
async function care(build, old) {
  const entry = fs.existsSync(path.join(src, "otaCare.ts")) ? `import{installOtaCare}from"./otaCare";` : "";
  const r = await esbuild.build({ stdin: { contents: `${entry ? entry + "installOtaCare();" : 'import{installTrialEnd}from"./otaStore";installTrialEnd();'}`, resolveDir: src, loader: "ts" }, bundle: true, write: false, format: "iife", target: "es2017", define: { __APP_BUILD__: String(build), __OLD_TV__: String(old), __APP_VERSION__: '"x"' } });
  return r.outputFiles[0].text;
}
const POLY = `(function(){function S(){}S.prototype={resolve:function(i){return i},createContext:function(u){return{url:u}},import:function(u){return new Promise(function(ok,no){var s=document.createElement("script");s.src=u;s.onload=function(){var x=window.__threw;window.__threw=0;x?no(new Error("threw")):ok()};s.onerror=function(){no(new Error("import"))};document.body.appendChild(s)})}};window.System=new S();System.constructor=S;})();`;
const sha = (b) => createHash("sha256").update(b).digest("hex");
const files = {}; // url path -> bytes
async function make(build, version, old, o = {}) {
  const f = { [`poly-${build}.js`]: POLY, [`index-${build}.js`]: `${o.dead ? 'window.__threw=1;throw new Error("dead");' : ""}document.getElementById("app").innerHTML="<b>"+${build}+"</b>";window.__RUN=${build};${await care(build, old)}` };
  for (let i = 0; i < 20; i++) f[`c${i}-${build}.js`] = "//" + "x".repeat(40000);
  f[`a-${build}.png`] = "png"; f[`i-${build}.css`] = "b{color:red}";
  const dir = `${old ? "old/" : ""}assets/`, m = { version, build, minShell: 1, ...(old ? { line: "old" } : {}), path: dir, polyfills: `poly-${build}.js`, entry: `index-${build}.js`, css: [`i-${build}.css`], files: {} };
  for (const n in f) { const b = Buffer.from(f[n]); files[`/${dir}${n}`] = b; m.files[n] = { size: b.length, sha256: sha(b) }; }
  const payload = JSON.stringify(m); return { m, signed: JSON.stringify({ payload, sig: sign(null, Buffer.from(payload), privateKey).toString("base64") }) };
}
const B = {};
for (const old of [false, true]) { const k = old ? "o" : "n"; B[k] = { pkg: await make(100, "2.9.15", old), a: await make(200, "2.9.19", old), b: await make(300, "2.9.20", old), dead: await make(400, "2.9.21", old, { dead: true }) }; }
const site = new Map(); // context name -> { offer, cut }
const srv = http.createServer((q, s) => {
  const u = new URL(q.url, "http://x"); const [, ctx, shell, line, ...rest] = u.pathname.split("/"); const p = "/" + rest.join("/"); const c = site.get(ctx) ?? {}; const send = (b, t) => { s.writeHead(200, { "Content-Type": t, "Cache-Control": "no-store" }); s.end(b); };
  if (p === "/index.html") { const emb = (x) => JSON.stringify({ ...x.m, files: Object.fromEntries(Object.keys(x.m.files).map((n) => [n, 1])) }); return send(`<!doctype html><body><div id="app"></div><script>window.__SKMATE_EMBEDDED__=${emb(B.n.pkg)};window.__SKMATE_EMBEDDED_OLD__=${emb(B.o.pkg)};</script><script src="nacl.min.js"></script><script src="shell.js"></script></body>`, "text/html"); }
  if (p === "/shell.js") return send(SHELLS[shell], "text/javascript"); if (p === "/nacl.min.js") return send(NACL, "text/javascript");
  if (/update(-old)?\.json$/.test(p)) return c.offer ? send(B[line][c.offer].signed, "application/json") : (s.writeHead(404), s.end());
  const b = files[p]; if (!b) { s.writeHead(404); return s.end(); }
  if (c.cut !== undefined && !/-100\./.test(p) && c.cut-- <= 0) { q.socket.destroy(); return; }
  send(b, p.endsWith("js") ? "text/javascript" : p.endsWith("css") ? "text/css" : "image/png");
});
await new Promise((r) => srv.listen(0, "127.0.0.1", r)); const PORT = srv.address().port;
const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skota-"));
const p = spawn(CHROME, ["--headless=new", "--no-sandbox", "--remote-debugging-port=0", `--user-data-dir=${dir}`, "--no-first-run", "--disable-background-timer-throttling", "--disable-renderer-backgrounding", "--disable-backgrounding-occluded-windows", "--disable-gpu", "about:blank"], { stdio: "ignore" });
let info; for (let i = 0; i < 200 && !info; i++) { await sleep(100); try { info = fs.readFileSync(path.join(dir, "DevToolsActivePort"), "utf8").split("\n"); } catch { /* not yet */ } }
const ws = new WebSocket(`ws://127.0.0.1:${info[0]}${info[1]}`); await new Promise((r) => { ws.onopen = r; });
let id = 0; const wait = new Map(); ws.onmessage = (e) => { const d = JSON.parse(e.data); if (d.id) { wait.get(d.id)?.(d.result ?? d); wait.delete(d.id); } };
const cmd = (method, params = {}, sessionId) => new Promise((r) => { wait.set(++id, r); ws.send(JSON.stringify({ id, method, params, ...(sessionId ? { sessionId } : {}) })); });
// Slows the shell's own store: "lab" = { open, read, hang, quota }
const SLOW = `(function(){try{if(localStorage.getItem("lab.old"))localStorage.setItem("skmate.shell.old","1");}catch(e){return}
var L={};try{L=JSON.parse(localStorage.getItem("lab")||"{}")}catch(e){}window.__t0=Date.now();var N=0,busy=true;
var f=indexedDB.open;IDBFactory.prototype.open=function(n){var r=f.apply(this,arguments);if(n!=="skmate-ota")return r;var h;Object.defineProperty(r,"onsuccess",{set:function(g){r.addEventListener("success",function(e){if(L.hang&&busy)return;setTimeout(function(){g.call(r,e)},busy?L.open||0:0)})}});return r};
setTimeout(function(){busy=false},(L.open||0)+(L.read||0)+8000);
var tr=IDBDatabase.prototype.transaction;IDBDatabase.prototype.transaction=function(s,m){var t=tr.apply(this,arguments);if(this.name!=="skmate-ota"||!L.read||!busy||m!=="readonly")return t;var at=++N*L.read/25;Object.defineProperty(t,"oncomplete",{set:function(g){t.addEventListener("complete",function(e){setTimeout(function(){g.call(t,e)},Math.max(0,window.__t0+(L.open||0)+at-Date.now()))})}});return t};
if(L.quota){var put=IDBObjectStore.prototype.put;IDBObjectStore.prototype.put=function(v,k){if(this.transaction.db.name==="skmate-ota"&&String(k).indexOf(L.quota+"/")===0)throw new DOMException("no room","QuotaExceededError");return put.apply(this,arguments)}}
})()`;
class TV {
  constructor(shell, line, name) { Object.assign(this, { shell, line, name, log: [] }); site.set(name, {}); }
  get site() { return site.get(this.name); }
  async on(lab = {}) { // a start of the app
    this.ctx ??= (await cmd("Target.createBrowserContext")).browserContextId; const url = `http://127.0.0.1:${PORT}/${this.name}/${this.shell}/${this.line}/`;
    const t = await cmd("Target.createTarget", { url: "about:blank", browserContextId: this.ctx }); this.target = t.targetId; this.s = (await cmd("Target.attachToTarget", { targetId: t.targetId, flatten: true })).sessionId;
    await cmd("Page.enable", {}, this.s); const set = `try{localStorage.setItem("skmate.ota.source",location.href.replace(/index.html.*/,"update${this.line === "o" ? "-old" : ""}.json"));localStorage.setItem("skmate.ota.checkAfter","700");${this.line === "o" ? 'localStorage.setItem("skmate.shell.old","1");' : ""}localStorage.setItem("mine","kept");localStorage.setItem("lab",${JSON.stringify(JSON.stringify(lab))})}catch(e){}`;
    await cmd("Page.addScriptToEvaluateOnNewDocument", { source: set + SLOW }, this.s); await cmd("Page.navigate", { url: url + "index.html" }, this.s); this.t = Date.now(); }
  async ev(x) { const r = await cmd("Runtime.evaluate", { expression: x, awaitPromise: true, returnByValue: true }, this.s); return r.result?.value; }
  async run(max = 90000) { const t = Date.now(); let v; while (!(v = await this.ev("window.__RUN||0")) && Date.now() - t < max) await sleep(150); this.log.push(`${v}@${((Date.now() - this.t) / 1000).toFixed(0)}s`); return v; }
  state() { return this.ev(`localStorage.getItem("${this.line === "o" ? "skmate.ota.old.v1" : "skmate.ota.v1"}")`).then((x) => JSON.parse(x || "null")); }
  until(ms) { return sleep(Math.max(0, this.t + ms - Date.now())); }
  async off(kill = false) { if (kill) { void cmd("Page.crash", {}, this.s); await sleep(300); } else { await cmd("Page.navigate", { url: "about:blank" }, this.s); await sleep(200); } await cmd("Target.closeTarget", { targetId: this.target }); await sleep(kill ? 700 : 200); }
  async full(lab) { await this.on(lab); const v = await this.run(); await sleep(23000); await this.off(); return v; }
  async fetched(build) { for (let i = 0; i < 100; i++) { const s = await this.state(); if (Math.max(s?.candidate?.build ?? 0, s?.current?.build ?? 0) >= build) return true; await sleep(200); } return false; }
  // package 100 -> 200 held -> 300 held, as over two releases
  async lived() { this.site.offer = "a"; await this.on(); await this.run(); await this.fetched(200); await this.off(); await this.full(); this.site.offer = "b"; await this.on(); await this.run(); await this.fetched(300); await sleep(500); await this.off(); await this.full(); await this.full(); this.log = []; }
  // the app is asked how it stands after a quiet start
  async plain(lab) { await this.on(lab); const v = await this.run(); await this.until(1500 + (Date.now() - this.t)); await this.off(); return v; }
}
const SCEN = {
  read5: async (tv) => { await tv.lived(); await tv.full({ read: 5000 }); await tv.plain(); return tv.log; },
  read20: async (tv) => { await tv.lived(); await tv.full({ read: 20000 }); await tv.full(); await tv.plain(); return tv.log; },
  read60: async (tv) => { await tv.lived(); await tv.full({ read: 60000 }); await tv.full(); await tv.plain(); return tv.log; },
  open20: async (tv) => { await tv.lived(); await tv.full({ open: 20000 }); await tv.full(); await tv.plain(); return tv.log; },
  hang: async (tv) => { await tv.lived(); await tv.full({ hang: 1 }); await tv.full(); await tv.plain(); return tv.log; },
  ...Object.fromEntries([3, 10, 19].flatMap((s) => [["shut" + s, false], ["kill" + s, true]].map(([n, k]) => [n, async (tv) => { // a new build closed s seconds after its start, twice
    tv.site.offer = "a"; await tv.on(); await tv.run(); await tv.fetched(200); await tv.off(); await tv.full(); await tv.full(); tv.site.offer = "b"; await tv.on(); await tv.run(); await tv.fetched(300); await sleep(300); await tv.off(); tv.log = [];
    for (let i = 0; i < 2; i++) { await tv.on(); await tv.run(); await tv.until(s * 1000); await tv.off(k); } await tv.full(); await tv.plain(); return tv.log; }]))),
  room: async (tv) => { tv.site.offer = "a"; await tv.on(); await tv.run(); await tv.fetched(200); await tv.off(); await tv.full(); await tv.full(); tv.log = []; tv.site.offer = "b"; await tv.on({ quota: 300 }); await tv.run(); await sleep(24000); await tv.off(); await tv.plain({ quota: 300 }); await tv.on(); await tv.run(); await tv.fetched(300); await sleep(300); await tv.off(); await tv.plain(); return tv.log; },
  cut: async (tv) => { tv.site.offer = "a"; await tv.on(); await tv.run(); await tv.fetched(200); await tv.off(); await tv.full(); tv.log = []; tv.site.offer = "b"; tv.site.cut = 9; await tv.on(); await tv.run(); await sleep(24000); await tv.off(); tv.site.cut = undefined; await tv.on(); await tv.run(); await tv.fetched(300); await sleep(300); await tv.off(); await tv.plain(); return tv.log; },
  gone: async (tv) => { await tv.lived(); await tv.on(); await tv.run(); await tv.ev(`new Promise(function(ok){var r=indexedDB.open("skmate-ota",1);r.onsuccess=function(){var t=r.result.transaction("files","readwrite");t.objectStore("files").delete("300/c3-300.js");t.oncomplete=function(){r.result.close();ok(1)}}})`); await tv.off(); tv.log = []; await tv.full(); await tv.full(); await tv.plain(); return tv.log; },
  dead: async (tv) => { await tv.lived(); tv.site.offer = "dead"; await tv.on(); await tv.run(); await tv.fetched(400); await sleep(300); await tv.off(); tv.log = []; for (let i = 0; i < 4; i++) await tv.full(); return tv.log; },
  twenty: async (tv) => { await tv.lived(); for (let i = 0; i < 20; i++) await (i === 7 ? tv.full({ read: 20000 }) : tv.plain()); return tv.log; },
};
const names = (SC || Object.keys(SCEN).join(",")).split(","), LINES = (process.env.LINES ?? "n,o").split(",");
const jobs = []; for (const sh of Object.keys(SHELLS)) for (const l of LINES) for (const n of names) jobs.push([sh, l, n]);
const out = []; let k = 0;
await Promise.all(Array.from({ length: Number(process.env.JOBS ?? 10) }, async () => { while (k < jobs.length) { const [sh, l, n] = jobs[k++]; const tv = new TV(sh, l, `${sh}-${l}-${n}`); let r; try { r = (await SCEN[n](tv)).join(" "); await tv.on(); await tv.run(); const st = await tv.state(); r += ` | bad ${JSON.stringify(st?.bad)} cur ${st?.current?.build} prev ${st?.previous?.build} cand ${st?.candidate?.build} mine ${await tv.ev('localStorage.getItem("mine")')}`; } catch (e) { r = "ERR " + e.message + " " + tv.log.join(" "); } if (tv.ctx) await cmd("Target.disposeBrowserContext", { browserContextId: tv.ctx }); const line = `${KIND} ${sh} ${l} ${n.padEnd(7)} ${r}`; out.push(line); console.log(line); } }));
ws.close(); p.kill(); srv.close(); srv.closeAllConnections(); await sleep(800); try { fs.rmSync(dir, { recursive: true, force: true }); } catch { /* held */ } process.exit(0);
