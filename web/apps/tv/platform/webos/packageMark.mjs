// What of the LG package only an install brings: the update shell and its page, the app's card and pictures. The app itself
// (assets/, old/) comes over the air. While this mark is the same, Homebrew Channel has nothing to offer a viewer whose app
// has already updated itself: it compares the package's own number and would ask for an update that changes nothing.
import { createHash } from "node:crypto";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";

const TEXTS = ["shell.js", "nacl.min.js"];
const PICTURES = ["icon.png", "icon-large.png", "splash.png"];
const lf = (s) => s.replace(/\r\n/g, "\n");

/** The mark of the unpacked package in [dir] (web/release/webos) with its service in [service] (web/release/webos-service). */
export function packageMark(dir, service) {
  const h = createHash("sha256");
  const text = (name) => lf(readFileSync(join(dir, name), "utf8"));
  // The page names the build inside: that is the app, not the package.
  h.update(text("index.html").replace(/<script>window\.__SKMATE_EMBEDDED__=.*<\/script>/, ""));
  const info = JSON.parse(text("appinfo.json"));
  delete info.version;
  h.update(JSON.stringify(info));
  for (const n of TEXTS) h.update(text(n));
  for (const n of PICTURES) h.update(readFileSync(join(dir, n)));
  if (service && existsSync(service)) for (const n of readdirSync(service).sort()) h.update(`${n}\n${lf(readFileSync(join(service, n), "utf8"))}`);
  return h.digest("hex");
}

/** Whether the package offered now ([last]: its version and mark) stays: nothing in the new one needs an install. */
export function keepsPackage(last, mark, siteBrew, force = false) {
  if (force || !last || last.mark !== mark) return false;
  const manifest = join(siteBrew, "manifest.json");
  if (!existsSync(manifest) || !existsSync(join(siteBrew, `SkMate-IPTV-webos-v${last.version}.ipk`))) return false;
  return JSON.parse(readFileSync(manifest, "utf8")).version === last.version;
}
