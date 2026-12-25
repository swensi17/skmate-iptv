// То же приложение, что у людей: дизайн DRM на всех размерах, общий размер шрифта и языки, границы той же проверкой.
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs"; import { execSync } from "node:child_process"; import { pathToFileURL } from "node:url"; import path from "node:path";
fs.mkdirSync("out", { recursive: true });
const { build } = await import(pathToFileURL(path.resolve("web/node_modules/vite/dist/node/index.js")).href);
const [m] = await build({ configFile: false, logLevel: "warn", root: "web/packages/drm", build: { write: false, minify: false, lib: { entry: path.resolve("web/packages/drm/src/testing/cut.ts"), formats: ["iife"], name: "SkCut" } } });
const CUT = m.output[0].code.replace(/^var SkCut/, "window.SkCut");
const TV = await provider(120); let bad = 0; const dead = ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"];
const only = process.argv[2];
for (const [w, h] of [[1920, 1080], [1280, 720], [1024, 576], [1280, 526], [915, 412], [412, 915]].filter((x) => x.join("x") === only)) for (const [language, fontSize, uiScale] of [["ru", 100, 100], ["de", 120, 80], ["ar", 140, 100], ["ml", 140, 100]]) {
  const a = await open({ dist: "web/apps/tv/dist", width: w, height: h, mobile: w < 1000, seed: seed(TV.url, { design: "drm", language, fontSize, uiScale }), args: dead });
  const at = `${w}x${h}-${language}-${fontSize}`;
  const look = async (n, must) => { await sleep(450); await a.shot(`out/${at}-${n}.jpg`); const ok = await a.ev(must); const list = ok ? await a.ev(`(${CUT.includes("window.SkCut") ? "window.SkCut||" : ""}0)&&(typeof window.SkCut==="function"?window.SkCut:window.SkCut.cut)(document.querySelector(".drm"))`) : ["не тот экран"]; if (!Array.isArray(list)) { bad++; console.log("  FAIL проверка не загружена"); } else if (list.length) { bad += list.length; console.log("  FAIL", at, n, list.slice(0, 6).join(" | ")); } else console.log("  ok  ", at, n); };
  const col = async (c) => { for (const type of ["rawKeyDown", "keyUp"]) await a.send("Input.dispatchKeyEvent", { type, key: "Unidentified", windowsVirtualKeyCode: c }); };
  const rows = `document.querySelectorAll(".d-row.pick").length>0`;
  try {
    for (let i = 0; i < 60 && !(await a.ev(rows)); i++) await sleep(300);
    const page = await a.ev("innerWidth+'x'+innerHeight+' '+matchMedia('(pointer: coarse)').matches"); console.log("  окно", at, page); if (!page.startsWith(`${w}x${h} `)) { bad++; console.log("  FAIL окно не той ширины", at, page); }
    await a.ev(CUT); await look("list", rows);
    await a.key("ArrowDown"); await a.key("Enter"); await look("info", `document.querySelector(".d-bar").getClientRects().length>0`);
    await a.key("Enter"); await look("list-over", rows); await col(457); await look("about", `!!document.querySelector(".d-side.big")`); await col(457); await look("list-again", rows); await col(403); await look("programme", rows); await col(405); await look("menu", rows);
    await a.key("ArrowUp"); await look("menu-end", rows); if (a.errors.length) { bad++; console.log("  FAIL ошибки", a.errors[0]); }
  } catch (e) { bad++; console.log("  FAIL", at, e.message); } finally { await a.close(); }
}
TV.close(); console.log("bad", bad); process.exit(bad ? 1 : 0);
