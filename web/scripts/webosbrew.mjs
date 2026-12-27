// A Homebrew Channel repository for LG (webOS Homebrew Channel, rooted TVs): `node scripts/webosbrew.mjs <ipk> <site dir>`.
// Writes into <site dir>/webosbrew/: the .ipk itself, manifest.json (its version, size and SHA-256) and api/apps.json,
// the index a viewer adds once in Homebrew Channel › Settings › Add repository: https://skmate.uz/webosbrew/api/apps.json
// The package offered there changes only with what the TV installs (platform/webos/packageMark.mjs), not with each release: the app
// updates itself, and a newer number here made Homebrew Channel ask for the same update again. The last one offered is kept in
// platform/webos/offered.json (commit it with the release); --force offers the new package anyway.
// Homebrew Channel then installs and updates SkMate without Developer Mode (no "Unknown method install for /dev").
import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { createHash } from "node:crypto";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { keepsPackage, packageMark } from "../apps/tv/platform/webos/packageMark.mjs";

const [ipkPath, siteDir, base = "https://skmate.uz/webosbrew/"] = process.argv.slice(2).filter((a) => a !== "--force");
const force = process.argv.includes("--force");
if (!ipkPath || !siteDir) {
  console.error("usage: node scripts/webosbrew.mjs <SkMate-IPTV-webos.ipk> <site dir> [base url] [--force]");
  process.exit(1);
}
const web = fileURLToPath(new URL("..", import.meta.url));
const info = JSON.parse(readFileSync(join(web, "apps/tv/platform/webos/appinfo.json"), "utf8"));
const version = JSON.parse(readFileSync(join(web, "apps/tv/package.json"), "utf8")).version;
const ipk = readFileSync(ipkPath);
const sha256 = createHash("sha256").update(ipk).digest("hex");

const out = join(siteDir, "webosbrew");
const offeredPath = join(web, "apps/tv/platform/webos/offered.json");
let offered = null;
try { offered = JSON.parse(readFileSync(offeredPath, "utf8")); } catch { /* none yet */ }
const mark = packageMark(join(web, "release/webos"), join(web, "release/webos-service"));
if (keepsPackage(offered, mark, out, force)) {
  console.log(`webosbrew repository: stays at ${offered.version}, the app updates itself to ${version} (--force to offer the new package)`);
  process.exit(0);
}
mkdirSync(join(out, "api"), { recursive: true });
const ipkName = `SkMate-IPTV-webos-v${version}.ipk`;
copyFileSync(ipkPath, join(out, ipkName));
copyFileSync(join(web, "apps/tv/platform/icon.png"), join(out, "icon.png"));

const manifest = {
  id: info.id,
  version,
  type: "web",
  title: info.title,
  appDescription: "IPTV player: M3U and Xtream playlists, TV guide, archive. Free, open-source, no ads.",
  iconUri: `${base}icon.png`,
  sourceUrl: "https://github.com/swensi17/skmate-tv",
  rootRequired: false,
  ipkUrl: `${base}${ipkName}`,
  ipkHash: { sha256 },
  ipkSize: ipk.length,
};
writeFileSync(join(out, "manifest.json"), JSON.stringify(manifest, null, 2) + "\n");
const index = {
  paging: { page: 1, count: 1, maxPage: 1, itemsTotal: 1, prevUrl: null, nextUrl: null },
  packages: [{
    id: info.id,
    title: info.title,
    iconUri: manifest.iconUri,
    manifestUrl: `${base}manifest.json`,
    manifest,
    pool: "main",
    category: "multimedia",
    stats: { downloads: 0, stars: 0 },
    shortDescription: "IPTV player for LG webOS: M3U, Xtream, TV guide, archive",
  }],
};
writeFileSync(join(out, "api/apps.json"), JSON.stringify(index, null, 2) + "\n");
writeFileSync(offeredPath, JSON.stringify({ version, mark }, null, 2) + "\n");
console.log(`webosbrew repository: ${base}api/apps.json (${info.id} ${version}, sha256 ${sha256.slice(0, 12)}…)`);
