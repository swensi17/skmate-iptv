// Packs the built web app (apps/tv/dist) for the televisions, into web/release/:
//   SkMate-IPTV-web-vX.Y.Z.zip      the app for any web server (GitHub Pages, a NAS, a hosted TV app)
//   SkMate-IPTV-tizen-vX.Y.Z.wgt    Samsung Tizen widget, unsigned: sign it with your own Samsung
//                                   certificate (Tizen Studio) before it installs on a TV
//   SkMate-IPTV-tizen-wifi-vX.Y.Z.wgt  the same with the service for the QR of the home Wi-Fi, Tizen 3 and newer, for testers
//                                   (platform/tizen/qr.mjs says what differs and why)
//   webos/ and webos-service/       the webOS app and its service (the page a phone opens over the home Wi-Fi); both go into the
//                                   .ipk: `ares-package --no-minify web/release/webos web/release/webos-service`
//                                   (--no-minify: the packer would otherwise rewrite the built code)
// The version comes from apps/tv/package.json and is written into config.xml and appinfo.json here,
// so the three never disagree. Source maps, tests and dev files never get in: only dist and the icons.
import { mkdirSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync, cpSync } from "node:fs";
import { dirname, join, relative } from "node:path";
import { fileURLToPath } from "node:url";
import { zipSync } from "fflate";
import { createHash, createPrivateKey, sign } from "node:crypto";
import { homedir } from "node:os";
import { lanPage } from "../apps/tv/platform/lan/page.mjs";
import { packedAssets } from "../apps/tv/platform/shell/files.mjs";
import { qrConfig, qrService, PREVIEW_FILE, previewService, SERVICE_FILE, WIDE_ICON } from "../apps/tv/platform/tizen/qr.mjs";

const web = fileURLToPath(new URL("..", import.meta.url));
const app = join(web, "apps/tv");
const dist = join(app, "dist");
const platform = join(app, "platform");
const out = join(web, "release");
const version = JSON.parse(readFileSync(join(app, "package.json"), "utf8")).version;

if (!statSync(dist, { throwIfNoEntry: false })?.isDirectory()) {
  console.error("apps/tv/dist is missing: run `npm run build` first");
  process.exit(1);
}

/** Every file under [dir] as zip entries, with paths relative to [dir]. */
function files(dir, base = dir, into = {}) {
  for (const name of readdirSync(dir)) {
    const p = join(dir, name);
    if (statSync(p).isDirectory()) files(p, base, into);
    else if (!name.endsWith(".map") && name !== ".DS_Store") into[relative(base, p).split("\\").join("/")] = readFileSync(p);
  }
  return into;
}

// ---- Updates over the air (2.7.1): the shell on the TV runs the newest build it has checked (platform/shell) ----
// On a TV the app runs from file://, where it always takes the legacy (SystemJS) build: that build is what is shipped.
const html = readFileSync(join(dist, "index.html"), "utf8");
const pick = (re) => { const m = html.match(re); if (!m) { console.error("index.html: not found " + re); process.exit(1); } return m[1].replace(/^\.\/assets\//, ""); };
const polyfills = pick(/id="vite-legacy-polyfill" src="([^"]+)"/);
const entry = pick(/id="vite-legacy-entry" data-src="([^"]+)"/);
const css = [...html.matchAll(/<link rel="stylesheet"[^>]*href="\.\/assets\/([^"]+)"/g)].map((m) => m[1]);
const assets = packedAssets(readdirSync(join(dist, "assets")), css);
const { build, notes } = JSON.parse(readFileSync(join(dist, "version.json"), "utf8"));
const sha = (b) => createHash("sha256").update(b).digest("hex");
const filesOf = {};
for (const n of assets) { const b = readFileSync(join(dist, "assets", n)); filesOf[n] = { size: b.length, sha256: sha(b) }; }
const manifest = { version, build, minShell: 1, path: "assets/", polyfills, entry, css, files: filesOf };
// What is new goes signed with the release, for the update window; the package itself has no use for it.
const told = (m) => JSON.stringify(notes ? { ...m, notes } : m);
// Read by installed shells from the site (skmate.uz / GitHub Pages): what the newest build is and how to check it,
// signed with the author's Ed25519 key (kept outside git; SKMATE_OTA_KEY or ~/dev/skmate-secrets/ota/ota-ed25519.pem).
// Without the key no package is made: a shell runs nothing unsigned, and an unsigned release would never update.
const keyPath = process.env.SKMATE_OTA_KEY || join(homedir(), "dev/skmate-secrets/ota/ota-ed25519.pem");
if (!statSync(keyPath, { throwIfNoEntry: false })) { console.error(`update signing key not found: ${keyPath}`); process.exit(1); }
const payload = told(manifest);
const sig = sign(null, Buffer.from(payload, "utf8"), createPrivateKey(readFileSync(keyPath))).toString("base64");
writeFileSync(join(dist, "update.json"), JSON.stringify({ payload, sig }));
const embedded = { ...manifest, files: Object.fromEntries(assets.map((n) => [n, 1])) };

// One package for every TV (2.7.5): the light build (`npm run build:old` → apps/tv/dist-old: ES5, CSS without
// variables, heavy effects off) travels inside it as old/assets/. A TV whose engine has no CSS variables (Samsung Tizen
// 2.4/3.0, LG webOS 1-3) starts it and follows update-old.json (signed the same way), served at the site's root next
// to update.json; the site keeps the light build's files at old/, so old/assets/ is the same path in both places.
const distOld = join(app, "dist-old");
if (!statSync(distOld, { throwIfNoEntry: false })?.isDirectory()) {
  console.error("apps/tv/dist-old is missing: run `npm run build:old` first");
  process.exit(1);
}
// A light build left from an earlier release went into 2.9.6-2.9.8 under their numbers: old TVs ran 2.9.5 and were
// offered an update that could not install. Both builds are of this version, the light one made after the full one.
const stamp = (dir) => JSON.parse(readFileSync(join(dir, "version.json"), "utf8"));
const full = stamp(dist);
const light = stamp(distOld);
if (full.version !== version || light.version !== version || light.build < full.build) {
  console.error(`stale build: package ${version}, dist ${full.version} (${full.build}), dist-old ${light.version} (${light.build}): run npm run build && npm run package`);
  process.exit(1);
}
const htmlOld = readFileSync(join(distOld, "index.html"), "utf8");
const pickOld = (re) => { const m = htmlOld.match(re); if (!m) { console.error("old index.html: not found " + re); process.exit(1); } return m[1].replace(/^\.\/assets\//, ""); };
const assetsOld = readdirSync(join(distOld, "assets")).filter((n) => !n.endsWith(".map"));
const filesOfOld = {};
for (const n of assetsOld) { const b = readFileSync(join(distOld, "assets", n)); filesOfOld[n] = { size: b.length, sha256: sha(b) }; }
const manifestOld = {
  // line "old": signed into the payload, so a shell on one line never takes the other line's build.
  version, build: JSON.parse(readFileSync(join(distOld, "version.json"), "utf8")).build, minShell: 1, line: "old", path: "old/assets/",
  polyfills: pickOld(/id="vite-legacy-polyfill" src="([^"]+)"/), entry: pickOld(/id="vite-legacy-entry" data-src="([^"]+)"/),
  css: [...htmlOld.matchAll(/<link rel="stylesheet"[^>]*href="\.\/assets\/([^"]+)"/g)].map((m) => m[1]), files: filesOfOld,
};
// Each build must bring its stylesheet: linked in index.html, or inside the entry. 2.9.16 went out to the old TVs with
// neither, and they drew bare white boxes.
const styled = (dir, m) => (m.css.length > 0 ? m.css.some((n) => statSync(join(dir, "assets", n)).size > 50_000)
  : /\.st-focusable/.test(readFileSync(join(dir, "assets", m.entry), "utf8")));
for (const [dir, m] of [[dist, manifest], [distOld, manifestOld]]) if (!styled(dir, m)) { console.error(`no stylesheet in ${dir}`); process.exit(1); }
const payloadOld = told(manifestOld);
const sigOld = sign(null, Buffer.from(payloadOld, "utf8"), createPrivateKey(readFileSync(keyPath))).toString("base64");
writeFileSync(join(dist, "update-old.json"), JSON.stringify({ payload: payloadOld, sig: sigOld }));
// What both builds have (languages, pictures, fonts: the name carries the content's hash, compared here all the same) lies
// in the package once, in assets/: 2 in the light build's list (shell.js placeOf). Its scripts name pictures and fonts by
// one folder, so every one of those goes there.
const shared = new Set(assetsOld.filter((n) => assets.includes(n) && filesOf[n].sha256 === filesOfOld[n].sha256));
const moved = assetsOld.filter((n) => !shared.has(n) && !/\.(js|chunk)$/.test(n));
if (moved.some((n) => assets.includes(n))) { console.error(`two files under one name: ${moved.join(", ")}`); process.exit(1); }
const embeddedOld = { ...manifestOld, assets: "assets/", files: Object.fromEntries(assetsOld.map((n) => [n, shared.has(n) || moved.includes(n) ? 2 : 1])) };
const shellHtml = `<!doctype html>
<html lang="ru">
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=1920, initial-scale=1" />
    <title>SkMate IPTV</title>
  </head>
  <body>
    <div id="app"></div>
    <script>window.__SKMATE_EMBEDDED__=${JSON.stringify(embedded)};window.__SKMATE_EMBEDDED_OLD__=${JSON.stringify(embeddedOld)};</script>
    <script src="nacl.min.js"></script>
    <script src="shell.js"></script>
  </body>
</html>
`;
const shellJs = readFileSync(join(platform, "shell/shell.js"));
// TweetNaCl 1.0.3 (public domain): the shell's Ed25519 check of update.json.
const naclJs = readFileSync(join(web, "node_modules/tweetnacl/nacl-fast.min.js"));

rmSync(out, { recursive: true, force: true });
mkdirSync(out, { recursive: true });
const app_ = files(dist);
// The bundled fonts (Plus Jakarta Sans, Roboto Cyrillic) are SIL OFL 1.1: their licence travels with every package.
const fonts = join(web, "packages/ui/src/fonts");
for (const name of readdirSync(fonts).filter((n) => n.startsWith("OFL-"))) app_[`licenses/${name}`] = readFileSync(join(fonts, name));
const zip = (entries) => zipSync(entries, { level: 9, mtime: new Date("2026-01-01T00:00:00Z") });

writeFileSync(join(out, `SkMate-IPTV-web-v${version}.zip`), zip(app_));

// On a TV the shell starts the legacy builds and nothing else: the modern scripts, the site's own pages (add/ for the
// phone, mcp/) and the signed lists of the site stay out of its packages.
const tv = Object.fromEntries(Object.entries(app_).filter(([k]) => k === "version.json" || k === "licenses.txt" || k.startsWith("licenses/")));
for (const n of assets) tv[`assets/${n}`] = app_[`assets/${n}`];
for (const n of moved) tv[`assets/${n}`] = readFileSync(join(distOld, "assets", n));
for (const n of assetsOld) if (embeddedOld.files[n] === 1) tv[`old/assets/${n}`] = readFileSync(join(distOld, "assets", n));
// Every file the shell will look for is where it will look.
for (const e of [embedded, embeddedOld]) for (const n in e.files) if (!tv[(e.files[n] === 2 ? e.assets : e.path) + n]) { console.error(`not packed: ${n}`); process.exit(1); }

// Tizen 2.4 and newer in one package: the light build inside covers 2.4 and 3.0.
const config = readFileSync(join(platform, "tizen/config.xml"), "utf8").replace(/(<widget[^>]*\sversion=")[^"]*/, `$1${version}`)
  .replace(/required_version="[^"]*"/, 'required_version="2.4"');
const wgt = {
  ...tv,
  // Samsung's webapis (AVPlay: the sound of a raw stream, #822), only in the Tizen package.
  "index.html": new TextEncoder().encode(shellHtml.replace('<script src="nacl.min.js">', '<script src="$WEBAPIS/webapis/webapis.js"></script>\n    <script src="nacl.min.js">')),
  "shell.js": shellJs,
  "nacl.min.js": naclJs,
  "config.xml": new TextEncoder().encode(config),
  "icon.png": readFileSync(join(platform, "icon-tizen.png")),
};
writeFileSync(join(out, `SkMate-IPTV-tizen-v${version}.wgt`), zip(wgt));
// The same app under the same id, with the service: installs over the ordinary one, and that one over it.
const bytes = (s) => new TextEncoder().encode(s);
writeFileSync(join(out, `SkMate-IPTV-tizen-wifi-v${version}.wgt`), zip({ ...wgt, "config.xml": bytes(qrConfig(config)), [SERVICE_FILE]: bytes(qrService()), [PREVIEW_FILE]: bytes(previewService()), [WIDE_ICON]: readFileSync(join(platform, "icon-tizen-wide.png")),
  // The app draws the row on the home screen only where the package has the service for it.
  "index.html": bytes(new TextDecoder().decode(wgt["index.html"]).replace("<script>window.__SKMATE_EMBEDDED__=", "<script>window.__SKMATE_HOME_ROW__=true;window.__SKMATE_EMBEDDED__=")) }));

const webos = join(out, "webos");
for (const [name, data] of Object.entries(tv)) { mkdirSync(dirname(join(webos, name)), { recursive: true }); writeFileSync(join(webos, name), data); }
writeFileSync(join(webos, "index.html"), shellHtml);
writeFileSync(join(webos, "shell.js"), shellJs);
writeFileSync(join(webos, "nacl.min.js"), naclJs);
const info = JSON.parse(readFileSync(join(platform, "webos/appinfo.json"), "utf8"));
writeFileSync(join(webos, "appinfo.json"), JSON.stringify({ ...info, version }, null, 2) + "\n");
cpSync(join(platform, "icon.png"), join(webos, "icon.png"));
cpSync(join(platform, "icon-large.png"), join(webos, "icon-large.png"));
cpSync(join(platform, "splash.png"), join(webos, "splash.png"));

// The service beside the app. Without it in the .ipk the app still works: its QR then goes through the internet.
const service = join(out, "webos-service");
mkdirSync(service, { recursive: true });
for (const name of ["main.js", "server.js", "package.json", "services.json"]) cpSync(join(platform, "webos/service", name), join(service, name));
writeFileSync(join(service, "page.html"), lanPage());

console.log(`packed v${version} into ${relative(process.cwd(), out) || out}\nLG: ares-package --no-minify release/webos release/webos-service -o release`);
