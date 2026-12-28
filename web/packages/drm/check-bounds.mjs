// Ничего не обрезано: каждый экран дизайна в настоящем Chrome на всех размерах окна, текста и языках.
// node packages/drm/check-bounds.mjs [папка снимков] [язык] [1920x1080,…] [1,1.4] [full|window]      CHROME=путь к браузеру, если он не google-chrome
import fs from "node:fs"; import os from "node:os"; import path from "node:path"; import { spawn } from "node:child_process"; import { fileURLToPath } from "node:url";
import { build } from "vite";
const here = path.dirname(fileURLToPath(import.meta.url)), out = process.argv[2] ? path.resolve(process.argv[2]) : "", only = process.argv[3], few = process.argv[4], texts = process.argv[5], kinds = process.argv[6];
const SIZES = [[1920, 1080], [1280, 720], [1024, 576], [960, 540], [1280, 526], [915, 412], [412, 915], [360, 640], [768, 1024]].filter((x) => !few || few.split(",").includes(x.join("x")));
const LANGS = ["ru", "de", "ar", "ml"].filter((x) => !only || x === only), TEXTS = [1, 1.2, 1.4].filter((x) => !texts || texts.split(",").includes(String(x)));
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const [made] = await build({ configFile: false, logLevel: "warn", root: here, build: { write: false, minify: false, lib: { entry: path.join(here, "src/testing/stand.ts"), formats: ["iife"], name: "SkStand" } } });
const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skdrm-"));
// Шрифт приложения шире Roboto, который рисует страницу на Android: проверяются оба (текст 120 % идёт в Roboto).
const font = fs.readFileSync(path.join(here, "../ui/src/fonts/plus_jakarta_sans_variable.ttf")).toString("base64");
fs.writeFileSync(path.join(dir, "p.html"), `<!DOCTYPE html><meta charset="utf-8"><style id="font">@font-face{font-family:"Plus Jakarta Sans";font-weight:200 800;src:url(data:font/ttf;base64,${font})}</style><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;overflow:hidden;background:#246}</style><body><script>${made.output[0].code.replace(/<\/script/g, "<\\/script")}</script>`);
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
let bad = 0, seen = 0; const found = new Map();
const tap = (...k) => ev(`stand.tap(${k.map((x) => JSON.stringify(x)).join()})`);
async function look(where, screen, shot) {
  await sleep(170); seen++;
  for (const x of await ev("stand.cut()")) { bad++; const k = `${screen}: ${x.replace(/"[^"]*"/g, '""')}`; const f = found.get(k) ?? { n: 0, at: where, x }; f.n++; found.set(k, f); }
  if (out && shot) { const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 75 }); fs.writeFileSync(path.join(out, `${where.replace(/\W+/g, "-")}-${screen}.jpg`), Buffer.from(r.data, "base64")); }
}
for (const lang of LANGS) for (const [w, h] of SIZES) {
  await send("Emulation.setDeviceMetricsOverride", { width: w, height: h, deviceScaleFactor: 1, mobile: false });
  for (const text of TEXTS) for (const kind of ["full", "window"].filter((x) => !kinds || x === kinds)) {
    const at = `${lang} ${w}x${h} ${text * 100}% ${kind}`, pic = kind === "full" || (text === 1 && w > h);
    const args = `"${lang}",${text},${JSON.stringify({ picture: kind, side: kind === "window" ? "right" : "left", lines: kind === "window" ? 25 : 16 })},${kind === "window" || text !== 1.2}`;
    // Каждый шаг начинается заново и называет, что должно быть на экране: иначе проверялось бы не то.
    const go = async (screen, must, keys, before = "") => { await ev(`stand.start(${args})`); if (before) await ev(before); for (const k of keys) await (k[0] === "+" ? ev(`stand.hold("${k.slice(1)}")`) : tap(k)); await look(at, screen, pic); if (!(await ev(`!!document.querySelector(".drm")&&(${must})`))) { bad++; found.set(`${screen}: не тот экран`, { n: 1, at, x: "не тот экран" }); } };
    const on = (c, min = 1) => `[].filter.call(document.querySelectorAll("${c}"),e=>e.getClientRects().length&&getComputedStyle(e).visibility!=="hidden").length>=${min}`, page = on(".d-row"), bar = `${on(".d-bar")}&&!(${on(".d-panel")})`;
    await ev(`(function(){document.getElementById("font").disabled=${text === 1.2};return document.fonts.load("700 20px 'Plus Jakarta Sans'").then(function(l){return l.length})})()`).then((n) => { if (text !== 1.2 && !n) throw new Error("шрифт не загружен"); });
    await go("list", page, []); await go("list-long", page, ["down"]); await ev("stand.turn()"); await look(at, "list-turned", false); for (let i = 0; i < 12; i++) { await ev("stand.turn()"); } await look(at, "list-turned", false);
    for (const [n, more] of [[9, {}], [120, {}], [5000, {}], [120, { numbers: false }], [120, { numbers: false, logos: false }]]) await go(`list-${n}${Object.keys(more).join("")}`, page, ["down"], `stand.start("${lang}",${text},${JSON.stringify({ picture: kind, side: kind === "window" ? "right" : "left", lines: kind === "window" ? 25 : 16, ...more })},false,${n})`);
    await go("list-end", page, ["up"]); await go("categories", page, ["blue"]); await go("info", bar, ["down", "ok"]);
    await go("story", `${bar}&&${on(".d-story")}`, ["down", "ok", "info"]); await go("about", on(".d-side.big"), ["down", "info"]); await ev("stand.turn()"); await look(at, "about-turned", false); await go("programme", page, ["down", "red"]); await go("programme-end", page, ["down", "red", "up", "chDown", "chDown", "chDown", "chDown", "chDown"]);
    await go("winding", `${bar}&&${on(".d-b-line i")}`, ["ok", "red", "up", "up", "ok", "up"]); await go("records", page, ["down", "green"]);
    await go("menu", page, ["ok", "yellow"]); await go("menu-end", page, ["ok", "yellow", "up"]); await go("failed", bar, ["ok"]); await ev(`stand.state({phase:"failed",error:stand.long("${lang}")})`); await look(at, "failed", pic);
    await go("tracks", page, ["ok", "yellow", ...Array(12).fill("down"), "ok"]); await go("settings", page, ["yellow", "ok"]); await go("playlists", page, ["yellow", "up", "up", "up", "ok"]);
    await go("settings-low", page, ["yellow", "ok", "chDown", "chDown"]); await go("keys", page, ["yellow", "ok", "up", "up", "up", "ok"]); await tap("ok"); await look(at, "job", pic); await go("keys-low", page, ["yellow", "ok", "up", "up", "up", "ok", "up"]);
    await go("note", `${page}&&${on(".d-note")}`, ["down", "+ok", "down", "ok"]); await go("note-over", on(".d-note"), ["ok", "back", "back", "back"]); await go("digits", `${page}&&${on(".d-digits")}`, ["1", "2", "3", "4", "5"]);
    await go("digits-over", `${on(".d-digits")}&&!(${on(".d-panel")})`, ["ok", "1", "2", "3", "4", "5"]);
    await go("list-over", page, ["down", "ok", "ok"]); await go("channel-menu", page, ["down", "+ok"]); await go("move", page, ["blue", ...Array(5).fill("down"), "ok", "down", "+ok", "down", "down", "ok", "up"]);
    await go("guide", on(".d-cell", 3), ["down", "ok", "guide"]); await go("guide-moved", on(".d-cell", 3), ["down", "ok", "guide", "right", "right", "right", "down", "down", "down"]); await go("guide-back", on(".d-cell", 3), ["down", "ok", "guide", "left", "left", "left", "chDown"]);
    await go("search", on(".d-in"), ["yellow", ...Array(5).fill("down"), "ok"], ""); await ev(`(function(){var e=document.querySelector(".d-in");e.value="1";e.dispatchEvent(new Event("input"))})()`); await sleep(300); await look(at, "search-found", pic);
    await go("error", on(".d-empty"), [], `stand.change({channels:[],categories:[],error:stand.long("${lang}")})`);
  }
}
ws.close(); chrome.kill(); await sleep(500); try { fs.rmSync(dir, { recursive: true, force: true }); } catch { /* ещё занята */ }
[...found].sort((a, b) => b[1].n - a[1].n).slice(0, 60).forEach(([k, f]) => console.log(`${f.n}x ${k.split(":")[0]}: ${f.x}   [${f.at}]`));
console.log(`экранов ${seen}, замечаний ${bad}`); process.exit(bad ? 1 : 0);
