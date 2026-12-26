// Shared helper: serves a built app and drives it in headless Chrome over CDP. import { open } from "./cdp.mjs"
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import os from "node:os"; import { spawn } from "node:child_process";
const CHROME = "google-chrome";
const TYPES = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".jpg": "image/jpeg", ".woff2": "font/woff2" };
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
/** open({dist, width, height, dpr, mobile, seed (JS run before the page), ua, args}) -> {ev, key, shot, size, reload, errors, send, close} */
export async function open({ dist, width = 1920, height = 1080, dpr = 1, mobile = false, seed = "", ua = "", args = [], block = null }) {
  const root = path.resolve(dist);
  const srv = http.createServer((q, s) => {
    let f = path.join(root, decodeURIComponent(q.url.split("?")[0])); if (!f.startsWith(root)) { s.writeHead(403); return s.end(); }
    if (fs.existsSync(f) && fs.statSync(f).isDirectory()) f = path.join(f, "index.html");
    if (block?.test(f) || !fs.existsSync(f)) { s.writeHead(404); return s.end(); }
    s.writeHead(200, { "Content-Type": TYPES[path.extname(f)] ?? "application/octet-stream" }); fs.createReadStream(f).pipe(s);
  });
  await new Promise((r) => srv.listen(0, "127.0.0.1", r));
  const url = `http://127.0.0.1:${srv.address().port}/index.html`, dir = fs.mkdtempSync(path.join(os.tmpdir(), "skcdp-"));
  const p = spawn(CHROME, ["--headless=new", "--no-sandbox", "--remote-debugging-port=0", `--user-data-dir=${dir}`, "--no-first-run", "--mute-audio", "--autoplay-policy=no-user-gesture-required", ...args, "about:blank"], { stdio: "ignore" });
  let port; for (let i = 0; i < 450 && !port; i++) { await sleep(100); try { port = fs.readFileSync(path.join(dir, "DevToolsActivePort"), "utf8").split("\n")[0]; } catch { /* not yet */ } }
  const tab = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find((t) => t.type === "page");
  const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; });
  let id = 0; const wait = new Map(), errors = [], trace = [], chunks = [];
  ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id) { wait.get(d.id)?.(d); wait.delete(d.id); } else if (d.method === "HeapProfiler.addHeapSnapshotChunk") chunks.push(d.params.chunk); else if (d.method === "Tracing.dataCollected") trace.push(...d.params.value); else if (d.method === "Tracing.tracingComplete") trace.done = true; else if (d.method === "Runtime.exceptionThrown") errors.push(d.params.exceptionDetails.exception?.description ?? d.params.exceptionDetails.text); };
  const send = (method, params = {}) => new Promise((r) => { wait.set(++id, (d) => r(d.result ?? d)); ws.send(JSON.stringify({ id, method, params })); });
  const size = (w, h, d = 1, m = false) => send("Emulation.setDeviceMetricsOverride", { width: w, height: h, deviceScaleFactor: d, mobile: m });
  const ev = async (expression) => { const r = await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? "eval"); return r.result?.value; };
  const CODES = { Enter: 13, Escape: 27, Backspace: 8, ArrowLeft: 37, ArrowUp: 38, ArrowRight: 39, ArrowDown: 40, PageUp: 33, PageDown: 34 };
  const key = async (k, holdMs = 0) => { const e = { key: k, code: k, windowsVirtualKeyCode: CODES[k] ?? k.toUpperCase().charCodeAt(0), ...(k === "Enter" ? { text: "\r" } : {}) }; await send("Input.dispatchKeyEvent", { type: "keyDown", ...e }); for (let t = 0; t < holdMs; t += 40) { await sleep(40); await send("Input.dispatchKeyEvent", { type: "keyDown", autoRepeat: true, ...e }); } await send("Input.dispatchKeyEvent", { type: "keyUp", ...e }); };
  const shot = async (file) => { const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 80 }); fs.writeFileSync(file, Buffer.from(r.data, "base64")); };
  const snapshot = async (file) => { chunks.length = 0; await send("HeapProfiler.takeHeapSnapshot", { reportProgress: false }); await sleep(500); fs.writeFileSync(file, chunks.join("")); chunks.length = 0; };
  await send("Runtime.enable"); await send("Page.enable"); if (ua) await send("Emulation.setUserAgentOverride", { userAgent: ua });
  await size(width, height, dpr, mobile); if (mobile) await send("Emulation.setTouchEmulationEnabled", { enabled: true, maxTouchPoints: 5 }); if (seed) await send("Page.addScriptToEvaluateOnNewDocument", { source: seed });
  await send("Page.navigate", { url }); await sleep(2500);
  const close = async () => { try { await Promise.race([send("Browser.close"), sleep(2000)]); } catch { /* gone */ } p.kill(); srv.close(); srv.closeAllConnections?.(); await sleep(500); try { fs.rmSync(dir, { recursive: true, force: true }); } catch { /* still held */ } };
  return { ev, key, shot, size, send, errors, trace, snapshot, pid: () => p.pid, reload: () => send("Page.reload"), close };
}
