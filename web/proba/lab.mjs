import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import zlib from "node:zlib"; import { spawn } from "node:child_process";
const KD = ".";
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const T = { ".html": "text/html", ".js": "text/javascript", ".chunk": "text/javascript", ".css": "text/css", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".woff2": "font/woff2" };
const crcT = Array.from({ length: 256 }, (_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; });
const crc = (b) => { let c = ~0; for (const x of b) c = crcT[(c ^ x) & 255] ^ (c >>> 8); return ~c >>> 0; };
const chunk = (t, d) => { const o = Buffer.alloc(12 + d.length); o.writeUInt32BE(d.length); o.write(t, 4); d.copy(o, 8); o.writeUInt32BE(crc(o.subarray(4, 8 + d.length)), 8 + d.length); return o; };
function png(i, W = 512, H = 320) { const raw = Buffer.alloc((W * 4 + 1) * H); for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) { const o = y * (W * 4 + 1) + 1 + x * 4; raw[o] = (x + i * 37) & 255; raw[o + 1] = (y * 2 + i * 91) & 255; raw[o + 2] = (i * 53) & 255; raw[o + 3] = (x - 256) ** 2 / 65536 + (y - 160) ** 2 / 25600 < 1 ? 255 : 0; }
  const h = Buffer.alloc(13); h.writeUInt32BE(W); h.writeUInt32BE(H, 4); h[8] = 8; h[9] = 6; return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk("IHDR", h), chunk("IDAT", zlib.deflateSync(raw, { level: 1 })), chunk("IEND", Buffer.alloc(0))]); }
const POSTERS = Array.from({ length: 24 }, (_, i) => png(i, 342, 513));
const GEN = ["боевик","комедия","драма","фантастика","триллер","ужасы","мелодрама","детектив"];
const FILMS = (port, n = 5000) => "#EXTM3U\n" + Array.from({ length: n }, (_, i) => `#EXTINF:-1 ${i % 3 ? `tvg-logo="http://127.0.0.1:${port}/poster/${i}.png" ` : ""}group-title="Кино ${GEN[i % 40 % 8]} ${i % 40}",Фильм номер ${i} (${1980 + (i * 7) % 47})\nhttp://127.0.0.1:${port}/v/${i}.mp4`).join("\n");
const tmdb = (u) => { const q = new URL(u); if (/genre\//.test(q.pathname)) return { genres: GEN.map((name, i) => ({ id: i + 1, name })) };
  if (/\/search\//.test(q.pathname)) { const m = /\d+/.exec(q.searchParams.get("query") || ""); const i = m ? +m[0] : 0; return { results: [film(i)] }; }
  const one = /\/(movie|tv)\/(\d+)/.exec(q.pathname); if (one) { const f = film(+one[2] - 1000); return { ...f, overview: "Герой узнаёт правду о своём прошлом и отправляется в путь.", runtime: 121, genres: [{ id: 1, name: "боевик" }], backdrop_path: "/back.png", credits: { cast: [], crew: [] }, videos: { results: [{ site: "YouTube", key: "YihPA42fdQ8", type: "Trailer", official: true, iso_639_1: "ru", size: 1080 }] } }; }
  const p = +(q.searchParams.get("page") || 1), tr = /trending/.test(q.pathname); return { results: Array.from({ length: 20 }, (_, k) => film(tr ? p * 100 + k : (p * 20 + k) * 9)) }; };
const film = (i) => ({ id: i + 1000, title: `Фильм номер ${i}`, original_title: `Film ${i}`, release_date: `${1980 + (i * 7) % 47}-05-01`, vote_average: 5 + (i % 50) / 10, vote_count: 900, genre_ids: [1 + (i % 8), 1 + ((i >> 3) % 8)], poster_path: `/p${i}.png`, popularity: 9 });
const f = (t) => new Date(t).toISOString().replace(/[-:T]/g, "").slice(0, 14) + " +0000";
export async function lab({ dist, set = {}, seedExtra = "", N = 300, cpu = 6, port = 8951, w = 1920, h = 1080, mobile = false, lists = null, boot = 6000, ua = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/79.0.3945.79 Safari/537.36 WebAppManager", guide = true }) {
  const root = path.resolve(dist), C = { "Access-Control-Allow-Origin": "*" }, n = { tmdb: 0, logos: 0, live: [] }, pics = Array.from({ length: 24 }, (_, i) => png(i));
  const t0 = Math.floor(Date.now() / 36e5) * 36e5; let g = "<tv>";
  if (guide) { for (let i = 0; i < N; i++) g += `<channel id="c${i}"><display-name>Канал номер ${i} HD</display-name></channel>`; for (let i = 0; i < N; i++) for (let h = -6; h < 18; h++) g += `<programme start="${f(t0 + h * 36e5)}" stop="${f(t0 + (h + 1) * 36e5)}" channel="c${i}"><title>Передача ${i} о разном, выпуск ${h + 7}</title><desc>Описание ${i}</desc></programme>`; } g += "</tv>";
  const srv = http.createServer((q, s) => { const p = decodeURIComponent(q.url.split("?")[0]);
    if (p === "/pl.m3u") { s.writeHead(200, C); return s.end(`#EXTM3U url-tvg="http://127.0.0.1:${port}/g.xml"\n` + Array.from({ length: N }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" tvg-logo="http://127.0.0.1:${port}/logo/${i}.png" group-title="Группа ${i % 30}"${i % 2 ? ' catchup="shift" tvg-rec="3"' : ""},Канал номер ${i} HD\nhttp://127.0.0.1:${port}/live/${i}`).join("\n")); }
    if (p === "/films.m3u") { s.writeHead(200, C); return s.end(FILMS(port)); }
    if (p.startsWith("/poster/")) { n.logos++; return setTimeout(() => { s.writeHead(200, { ...C, "Content-Type": "image/png", "Cache-Control": "max-age=864000" }); s.end(POSTERS[parseInt(p.slice(8)) % 24]); }, 60); }
    if (p.startsWith("/v/")) { const F = process.env.CLIP, z = fs.statSync(F).size, m = /bytes=(\d+)-(\d*)/.exec(q.headers.range || ""); const a = m ? +m[1] : 0, b = m && m[2] ? +m[2] : z - 1; s.writeHead(m ? 206 : 200, { ...C, "Content-Type": "video/mp4", "Accept-Ranges": "bytes", "Content-Length": b - a + 1, "Content-Range": `bytes ${a}-${b}/${z}` }); return fs.createReadStream(F, { start: a, end: b }).pipe(s); }
    if (p === "/g.xml") { s.writeHead(200, C); return s.end(g); }
    if (p.startsWith("/logo/")) { n.logos++; return setTimeout(() => { s.writeHead(200, { ...C, "Content-Type": "image/png", "Cache-Control": "max-age=864000" }); s.end(pics[parseInt(p.slice(6)) % 24]); }, 40); }
    if (p.startsWith("/live/")) { n.live.push(+p.slice(6)); const F = process.env.CLIP; s.writeHead(200, { ...C, "Content-Type": "video/mp4" }); return fs.createReadStream(F).pipe(s); }
    let F = path.join(root, p); if (p === "/") F = path.join(root, "index.html"); if (!F.startsWith(root) || !fs.existsSync(F)) { s.writeHead(404, C); return s.end(); }
    s.writeHead(200, { "Content-Type": T[path.extname(F)] ?? "application/octet-stream" }); fs.createReadStream(F).pipe(s); });
  await new Promise((r) => srv.listen(port, "127.0.0.1", r));
  const dir = fs.mkdtempSync(path.join(process.cwd(), "prof-"));
  const cp = spawn("google-chrome", ["--headless=new", "--no-sandbox", "--remote-debugging-port=0", `--user-data-dir=${dir}`, "--no-first-run", "--mute-audio", "--autoplay-policy=no-user-gesture-required", "--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1", "--window-size=1920,1080", "about:blank"], { stdio: "ignore" });
  let dp; for (let i = 0; i < 200 && !dp; i++) { await sleep(100); try { dp = fs.readFileSync(path.join(dir, "DevToolsActivePort"), "utf8").split("\n")[0]; } catch {} }
  const tab = (await (await fetch(`http://127.0.0.1:${dp}/json`)).json()).find((t) => t.type === "page");
  const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; });
  const asked = []; let id = 0; let pz; const wait = new Map(), errors = [];
  ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id) { wait.get(d.id)?.(d); wait.delete(d.id); } else if (d.method === "Runtime.exceptionThrown") errors.push(d.params.exceptionDetails.exception?.description ?? d.params.exceptionDetails.text); else if (d.method === "Debugger.paused") pz?.(d.params.callFrames.slice(0, 14).map((f) => [f.functionName, f.location.lineNumber, f.location.columnNumber, f.url.split("/").pop()])); else if (d.method === "Fetch.requestPaused") { const u = d.params.request.url; if (/nutrokstore/.test(u)) { asked.push({ u, ref: d.params.request.headers.Referer ?? "", cookie: d.params.request.headers.Cookie ?? "" }); const nm = u.split("?")[0].split("/").pop(), F = `${KD}/${nm}`, ok = fs.existsSync(F); return send("Fetch.fulfillRequest", { requestId: d.params.requestId, responseCode: ok ? 200 : 404, responseHeaders: [{ name: "Access-Control-Allow-Origin", value: "*" }, { name: "Content-Type", value: "application/json" }], body: ok ? fs.readFileSync(F).toString("base64") : "" }); }
    if (/archive\.org/.test(u)) return send("Fetch.fulfillRequest", { requestId: d.params.requestId, responseCode: 302, responseHeaders: [{ name: "Location", value: `http://127.0.0.1:${port}/v/1.mp4` }, { name: "Access-Control-Allow-Origin", value: "*" }] });
    n.tmdb++; const img = /\/t\/p\//.test(u); const b = img ? POSTERS[u.length % 24] : Buffer.from(JSON.stringify(tmdb(u))); setTimeout(() => send("Fetch.fulfillRequest", { requestId: d.params.requestId, responseCode: 200, responseHeaders: [{ name: "Access-Control-Allow-Origin", value: "*" }, { name: "Content-Type", value: img ? "image/png" : "application/json" }], body: b.toString("base64") }), 80); } };
  const send = (method, params = {}) => new Promise((r) => { wait.set(++id, (d) => r(d.result ?? d)); ws.send(JSON.stringify({ id, method, params })); });
  const ev = async (e) => { const r = await send("Runtime.evaluate", { expression: e, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? "eval"); return r.result?.value; };
  const CODES = { Enter: 13, Escape: 27, ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40, PageUp: 33, PageDown: 34 };
  const evk = (k) => ({ key: k, code: k, windowsVirtualKeyCode: CODES[k], ...(k === "Enter" ? { text: "\r" } : {}) });
  const down = (k, rep = false) => send("Input.dispatchKeyEvent", { type: "keyDown", ...(rep ? { autoRepeat: true } : {}), ...evk(k) }), up = (k) => send("Input.dispatchKeyEvent", { type: "keyUp", ...evk(k) });
  const key = async (k, ms = 300) => { await down(k); await sleep(30); await up(k); await sleep(ms); };
  const shot = async (file) => { const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 80 }); fs.writeFileSync(file, Buffer.from(r.data, "base64")); };
  await send("Runtime.enable"); await send("Fetch.enable", { patterns: [{ urlPattern: "*api.themoviedb.org*" }, { urlPattern: "*image.tmdb.org*" }, { urlPattern: "*nutrokstore.xyz*" }, { urlPattern: "*archive.org*" }] }); await send("Page.enable"); await send("Emulation.setUserAgentOverride", { userAgent: ua });
  await send("Emulation.setDeviceMetricsOverride", { width: w, height: h, deviceScaleFactor: 1, mobile });
  if (mobile) await send("Emulation.setTouchEmulationEnabled", { enabled: true });
  const seed = `if(!localStorage.getItem("skmate.playlists.v1")){const S=(k,v)=>localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v));
S("skmate.playlists.v1",${JSON.stringify(lists ?? { list: [{ id: "1", name: "Test", url: `http://127.0.0.1:${port}/pl.m3u` }, { id: "2", name: "Фильмы", url: `http://127.0.0.1:${port}/films.m3u`, kind: "movies" }], activeId: "1" })});S("skmate.settings.v1",Object.assign({language:"ru",theme:"dark",epgShared:false,weatherOn:false,updateOnStart:false,metadataOn:false},${JSON.stringify(set)}));for(const k of ["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275","skmate.quickZoom280"])S(k,"1");S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});}${seedExtra}`;
  await send("Page.addScriptToEvaluateOnNewDocument", { source: seed });
  await send("Page.navigate", { url: `http://127.0.0.1:${port}/` }); await sleep(boot);
  const slow = (r = cpu) => send("Emulation.setCPUThrottlingRate", { rate: r });
  const heap = async () => { for (let i = 0; i < 3; i++) await send("HeapProfiler.collectGarbage"); return { mb: Math.round((await send("Runtime.getHeapUsage")).usedSize / 1e5) / 10, nodes: (await send("Memory.getDOMCounters")).nodes }; };
  const focus = () => ev(`(()=>{const e=document.activeElement;return e?(e.dataset.focus||e.className||e.tagName)+" | "+(e.innerText||"").replace(/\\s+/g," ").slice(0,70):""})()`);
  const close = async () => { try { await Promise.race([send("Browser.close"), sleep(2000)]); } catch {} cp.kill(); srv.closeAllConnections(); srv.close(); await sleep(700); try { fs.rmSync(dir, { recursive: true, force: true, maxRetries: 5 }); } catch {} };
  return { wsPause: () => new Promise((r) => { pz = r; }), send, ev, key, down, up, shot, focus, slow, heap, errors, n, asked, close };
}
