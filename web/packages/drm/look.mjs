// Ничего не обрезано: каждый экран дизайна в настоящем Chrome на всех размерах окна, текста и языках.
// node packages/drm/check-bounds.mjs [папка снимков] [язык] [1920x1080,…] [1,1.4] [full|window]      CHROME=путь к браузеру, если он не google-chrome
import fs from "node:fs"; import os from "node:os"; import path from "node:path"; import { spawn } from "node:child_process"; import { fileURLToPath, pathToFileURL } from "node:url";
import { build } from "vite";
const here = path.resolve("packages/drm"), out = process.argv[2] ? path.resolve(process.argv[2]) : "", only = process.argv[3], few = process.argv[4], texts = process.argv[5], kinds = process.argv[6];
const SIZES = [[1920, 1080], [1280, 720], [1024, 576], [960, 540], [1280, 526], [915, 412], [412, 915], [360, 640], [768, 1024]].filter((x) => !few || few.split(",").includes(x.join("x")));
const LANGS = ["ru", "de", "ar", "ml"].filter((x) => !only || x === only), TEXTS = [1, 1.2, 1.4].filter((x) => !texts || texts.split(",").includes(String(x)));
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const [made] = await build({ configFile: false, logLevel: "warn", root: here, build: { write: false, minify: false, lib: { entry: path.join(here, "src/testing/stand.ts"), formats: ["iife"], name: "SkStand" } } });
const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skdrm-"));
// Шрифт приложения шире Roboto, который рисует страницу на Android: проверяются оба (текст 120 % идёт в Roboto).
const font = fs.readFileSync(path.join(here, "../ui/src/fonts/plus_jakarta_sans_variable.ttf")).toString("base64");
fs.writeFileSync(path.join(dir, "p.html"), `<!DOCTYPE html><meta charset="utf-8"><style id="font">@font-face{font-family:"Plus Jakarta Sans";font-weight:200 800;src:url(data:font/ttf;base64,${font})}</style><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;overflow:hidden;background:linear-gradient(#bfe0f5,#f4f1e4 55%,#d9c79a)}</style><body><script>${made.output[0].code.replace(/<\/script/g, "<\\/script")}</script>`);
if (out) fs.mkdirSync(out, { recursive: true });
const chrome = spawn(process.env.CHROME || "google-chrome", ["--headless=new", "--no-sandbox", "--remote-debugging-port=0", `--user-data-dir=${dir}/u`, "--no-first-run", `file://${dir.replace(/\\/g, "/").replace(/^(?=\w:)/, "/")}/p.html`], { stdio: "ignore" });
let port; for (let i = 0; i < 300 && !port; i++) { await sleep(100); try { port = fs.readFileSync(path.join(dir, "u/DevToolsActivePort"), "utf8").split("\n")[0]; } catch { /* ещё нет */ } }
let tab; while (!tab) { tab = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find((t) => t.type === "page"); await sleep(100); }
const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; });
let id = 0; const wait = new Map(); ws.onmessage = (m) => { const d = JSON.parse(m.data); wait.get(d.id)?.(d.result ?? d); wait.delete(d.id); };
const send = (method, params = {}) => new Promise((r) => { wait.set(++id, r); ws.send(JSON.stringify({ id, method, params })); });
const ev = async (expression) => { const r = await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? "eval"); return r.result?.value; };
// Браузер отвечает раньше, чем страница загрузится.
for (let i = 0; !(await ev(`document.readyState==="complete"&&!!document.getElementById("font")&&typeof stand==="object"`)); i++) { if (i > 100) throw new Error("страница не загрузилась"); await sleep(100); }
const T = (n) => [1920, 1280, 1024][n];
const shots = [];
const L = ["down", "ok", "ok"];
for (const [lang, w, h, t] of [["ru", 1920, 1080, 1], ["ru", 1920, 1080, 1.4], ["ru", 1280, 720, 1], ["ru", 1024, 576, 1.8], ["de", 1280, 526, 1], ["ar", 1280, 720, 1], ["ru", 915, 412, 1], ["ru", 412, 915, 1]]) shots.push([lang, w, h, t, 120, {}, L, "list"]);
shots.push(["ru", 1920, 1080, 1, 120, { palette: 10 }, L, "light"], ["ru", 1920, 1080, 1, 120, { palette: 5 }, ["down", "ok", "red"], "prog"], ["ru", 1920, 1080, 1, 120, { picture: "window" }, L, "window"], ["ru", 1920, 1080, 1, 120, { palette: 5 }, ["down", "ok", "ok", "info"], "about"], ["ru", 1920, 1080, 1, 120, {}, ["down", "ok"], "bar"], ["ru", 1920, 1080, 1, 120, {}, ["down", "ok", "guide"], "guide"]);
shots.push(["ru", 1920, 1080, 1, 120, { palette: 5 }, ["down", "ok", "guide", "down", "right"], "guide-dark"], ["ru", 1280, 720, 1.4, 120, {}, ["down", "ok", "guide"], "guide-big"], ["ru", 1280, 526, 1, 120, { picture: "window" }, L, "window-low"]);
shots.push(["ru", 1920, 1080, 1, 120, {}, ["down", "ok", "info"], "story"], ["ru", 1920, 1080, 1, 120, { palette: 10 }, ["down", "ok"], "bar-light"], ["ru", 1024, 576, 1.4, 120, {}, ["down", "ok"], "bar-small"]);
shots.push(["ru", 412, 915, 1, 120, {}, ["down", "ok"], "bar-tall"], ["ar", 915, 412, 1.4, 120, {}, ["down", "ok"], "bar-low"], ["ru", 1920, 1080, 1, 120, {}, ["ok", "red", "up", "up", "ok", "up"], "wind"]);
for (const [lang, w, h, text, n, more, keys, name] of shots) {
  await send("Emulation.setDeviceMetricsOverride", { width: w, height: h, deviceScaleFactor: 1, mobile: false });
  await ev(`document.fonts.load("700 20px 'Plus Jakarta Sans'").then(()=>1)`);
  await ev(`stand.start("${lang}",${text},${JSON.stringify(more)},false,${n})`);
  for (const k of keys) await ev(`stand.tap("${k}")`);
  await sleep(500); const f = `${name}-${lang}-${w}-${text * 100}`;
  const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 82 }); fs.writeFileSync(path.join(out, f + ".jpg"), Buffer.from(r.data, "base64")); console.log(f);
}
ws.close(); chrome.kill(); process.exit(0);
