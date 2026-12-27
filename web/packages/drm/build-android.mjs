// Собирает страницу для Android одним файлом под старый WebView (ES5): node packages/drm/build-android.mjs <папка assets>
import fs from "node:fs"; import path from "node:path"; import { fileURLToPath } from "node:url";
import ts from "typescript"; import { minify } from "terser"; import { build } from "vite";
const here = path.dirname(fileURLToPath(import.meta.url));
const out = path.resolve(process.argv[2] ?? path.join(here, "dist-android"));
const [made] = await build({ configFile: false, logLevel: "warn", root: here, build: { write: false, minify: false, target: "es2015", modulePreload: false, lib: { entry: path.join(here, "src/android/page.ts"), formats: ["iife"], name: "SkDrm" } } });
const es5 = ts.transpileModule(made.output[0].code, { compilerOptions: { target: ts.ScriptTarget.ES5, module: ts.ModuleKind.None } }).outputText;
const small = await minify(es5, { ecma: 5, format: { ascii_only: false, comments: false } });
fs.mkdirSync(out, { recursive: true });
fs.writeFileSync(path.join(out, "drm.js"), small.code + "\n");
fs.copyFileSync(path.join(here, "src/android/index.html"), path.join(out, "index.html"));
fs.copyFileSync(path.join(here, "src/android/page.json"), path.join(out, "page.json"));
console.log(`${out}: drm.js ${small.code.length} байт`);
