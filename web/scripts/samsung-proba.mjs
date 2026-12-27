// A separate trial for Samsung, never published: `node scripts/samsung-proba.mjs` -> release-proba/SkMate-QR-proba-samsung.wgt
// (unsigned) and the instruction beside it. It answers one question: can a phone reach a port that a service inside a
// Tizen package opens. The ordinary .wgt (package-tv.mjs) has no service, since one may keep it from installing.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { buildSync } from "esbuild";
import { zipSync } from "fflate";
import { lanPage } from "../apps/tv/platform/lan/page.mjs";

const web = fileURLToPath(new URL("..", import.meta.url));
const at = join(web, "apps/tv/platform/tizen/proba");
const out = join(web, "release-proba");
const js = buildSync({ entryPoints: [join(at, "proba.ts")], bundle: true, write: false, format: "iife", target: "es2015", minify: true }).outputFiles[0].contents;
mkdirSync(out, { recursive: true });
const wgt = zipSync({
  "config.xml": readFileSync(join(at, "config.xml")),
  "index.html": readFileSync(join(at, "index.html")),
  "proba.js": js,
  "icon.png": readFileSync(join(web, "apps/tv/platform/icon-tizen.png")),
  "service/service.js": readFileSync(join(at, "service.js")),
  "service/server.js": readFileSync(join(web, "apps/tv/platform/webos/service/server.js")),
  "service/page.html": new TextEncoder().encode(lanPage()),
}, { level: 9, mtime: new Date("2026-01-01T00:00:00Z") });
writeFileSync(join(out, "SkMate-QR-proba-samsung.wgt"), wgt);
writeFileSync(join(out, "instruktsiya.txt"), readFileSync(join(at, "instruktsiya.txt")));
console.log(`release-proba/SkMate-QR-proba-samsung.wgt, ${wgt.length} bytes, unsigned`);
