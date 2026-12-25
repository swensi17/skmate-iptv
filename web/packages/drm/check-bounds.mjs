// Ничего не обрезано: каждый экран дизайна в настоящем Chrome на всех размерах окна, текста и языках.
// node packages/drm/check-bounds.mjs [папка снимков] [язык] [1920x1080,…]      CHROME=путь к браузеру, если он не google-chrome
import fs from "node:fs"; import os from "node:os"; import path from "node:path"; import { spawn } from "node:child_process"; import { fileURLToPath } from "node:url";
import { build } from "vite";
const here = path.dirname(fileURLToPath(import.meta.url)), out = process.argv[2] ? path.resolve(process.argv[2]) : "", only = process.argv[3], few = process.argv[4];
const SIZES = [[1920, 1080], [1280, 720], [1024, 576], [1280, 526], [915, 412], [412, 915], [360, 640], [768, 1024]].filter((x) => !few || few.split(",").includes(x.join("x")));
const LANGS = ["ru", "de", "ar", "ml"].filter((x) => !only || x === only), TEXTS = [1, 1.2, 1.4];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const [made] = await build({ configFile: false, logLevel: "warn", root: here, build: { write: false, minify: false, lib: { entry: path.join(here, "src/testing/stand.ts"), formats: ["iife"], name: "SkStand" } } });
const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skdrm-"));
fs.writeFileSync(path.join(dir, "p.html"), `<!DOCTYPE html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;overflow:hidden;background:#246}</style><body><script>${made.output[0].code.replace(/<\/script/g, "<\\/script")}</script>`);
if (out) fs.mkdirSync(out, { recursive: true });
const chrome = spawn(process.env.CHROME || "google-chrome", ["--headless=new", "--no-sandbox", "--remote-debugging-port=0", `--user-data-dir=${dir}/u`, "--no-first-run", `file://${dir.replace(/\\/g, "/").replace(/^(?=\w:)/, "/")}/p.html`], { stdio: "ignore" });
let port; for (let i = 0; i < 300 && !port; i++) { await sleep(100); try { port = fs.readFileSync(path.join(dir, "u/DevToolsActivePort"), "utf8").split("\n")[0]; } catch { /* ещё нет */ } }
let tab; while (!tab) { tab = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find((t) => t.type === "page"); await sleep(100); }
const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; });
let id = 0; const wait = new Map(); ws.onmessage = (m) => { const d = JSON.parse(m.data); wait.get(d.id)?.(d.result ?? d); wait.delete(d.id); };
const send = (method, params = {}) => new Promise((r) => { wait.set(++id, r); ws.send(JSON.stringify({ id, method, params })); });
const ev = async (expression) => { const r = await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? "eval"); return r.result?.value; };
let bad = 0, seen = 0; const found = new Map();
const tap = (...k) => ev(`stand.tap(${k.map((x) => JSON.stringify(x)).join()})`);
async function look(where, screen, shot) {
  await sleep(170); seen++;
  for (const x of await ev("stand.cut()")) { bad++; const k = `${screen}: ${x.replace(/"[^"]*"/g, '""')}`; const f = found.get(k) ?? { n: 0, at: where, x }; f.n++; found.set(k, f); }
  if (out && shot) { const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 75 }); fs.writeFileSync(path.join(out, `${where.replace(/\W+/g, "-")}-${screen}.jpg`), Buffer.from(r.data, "base64")); }
}
for (const lang of LANGS) for (const [w, h] of SIZES) {
  await send("Emulation.setDeviceMetricsOverride", { width: w, height: h, deviceScaleFactor: 1, mobile: false });
  for (const text of TEXTS) for (const kind of ["full", "window"]) {
    const at = `${lang} ${w}x${h} ${text * 100}% ${kind}`, pic = kind === "full" || (text === 1 && w > h);
    await ev(`stand.start("${lang}",${text},${JSON.stringify({ picture: kind, side: kind === "window" ? "right" : "left", lines: kind === "window" ? 25 : 18 })},${kind === "full"})`);
    await look(at, "list", pic); await tap("down"); await look(at, "list-long", pic); await ev("stand.turn()"); await look(at, "list-turned", false);
    await tap("up", "up"); await look(at, "list-end", pic);
    await tap("blue"); await look(at, "categories", pic); await tap("back"); await tap("down", "ok"); await look(at, "info", pic);
    await tap("info"); await tap("info"); await look(at, "story", pic);
    await tap("ok"); await tap("red"); await look(at, "programme", pic); await tap("up", "up", "ok"); await tap("up"); await look(at, "winding", pic);
    await tap("green"); await look(at, "records", pic); await tap("yellow"); await look(at, "menu", pic); await ev(`stand.state({phase:"failed",error:stand.long("${lang}")})`); await tap("back"); await look(at, "failed", pic);
    await ev(`stand.state({phase:"playing",error:undefined})`); await tap("yellow", "down", "down", "down", "down", "down", "down", "down"); await ev(`stand.hold("ok")`); await look(at, "after-menu", false);
    await tap("yellow", "up", "up", "up", "up", "ok"); await look(at, "settings", pic);
    for (let i = 0; i < 9; i++) await tap("down"); await tap("ok"); await look(at, "keys", pic); await tap("ok"); await look(at, "job", pic);
    await tap("back", "back", "back", "back", "back"); await tap("ok"); await ev(`stand.hold("ok")`); await look(at, "note", pic); await tap("1", "2", "3", "4", "5"); await look(at, "digits", pic); await sleep(1500);
    await ev(`stand.change({channels:[],categories:[],error:stand.long("${lang}")})`); await look(at, "error", pic);
  }
}
ws.close(); chrome.kill(); await sleep(500); try { fs.rmSync(dir, { recursive: true, force: true }); } catch { /* ещё занята */ }
[...found].sort((a, b) => b[1].n - a[1].n).slice(0, 60).forEach(([k, f]) => console.log(`${f.n}x ${k.split(":")[0]}: ${f.x}   [${f.at}]`));
console.log(`экранов ${seen}, замечаний ${bad}`); process.exit(bad ? 1 : 0);
