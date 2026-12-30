// What the second Samsung package (SkMate-IPTV-tizen-wifi-vX.Y.Z.wgt) has over the ordinary one: the service that opens a page
// for a phone over the home Wi-Fi. Everything else is the same, the package's id too, so it installs over the ordinary
// one and back. The ordinary package stays without it: a service may keep a package from installing on the oldest sets.
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { lanPage } from "../lan/page.mjs";

export const SERVICE_FILE = "service/service.js";
/** The row on the home screen (src/state/homeRow.ts): a service of its own, the TV starts it by itself too. */
export const WIDE_ICON = "icon-wide.png";
export const PREVIEW_FILE = "service/preview.js";
export const previewService = () => readFileSync(fileURLToPath(new URL("service/preview.js", import.meta.url)), "utf8").replace(/\r\n/g, "\n");

/**
 * The config.xml of the package with the service, from the ordinary one:
 * - required_version 3.0: Tizen 2.4 has no web services for TV apps;
 * - feature web.service: the set must be able to run one;
 * - privilege application.launch: without it launchAppControl throws SecurityError;
 * - profile tv-samsung: the one every working package with a service declares;
 * - tizen:service: the file and the id the app launches (package id + ".Service"); no on-boot and no auto-restart, it runs
 *   only for the QR.
 */
export function qrConfig(config) {
  const put = (text, from, to) => { if (!from.test(text)) throw new Error(`config.xml: not found ${from}`); return text.replace(from, to); };
  const id = /<tizen:application[^>]*\spackage="([^"]+)"/.exec(config)?.[1];
  let out = put(config, /required_version="[^"]*"/, 'required_version="3.0"');
  out = put(out, /(\n *)(<feature name="http:\/\/tizen\.org\/feature\/screen\.size\.all"\/>)/, '$1$2$1<feature name="http://tizen.org/feature/web.service"/>');
  out = put(out, /(\n *)<tizen:profile name="tv"\/>/, `$1<tizen:privilege name="http://tizen.org/privilege/application.launch"/>$1<tizen:profile name="tv-samsung"/>` +
    // The row's service stands first: use.preview names none, and the TV is to start this one by itself, not the QR's.
    `$1<tizen:service id="${id}.Preview" auto-restart="false">$1  <tizen:content src="${PREVIEW_FILE}"/>$1  <tizen:name>SkMate Preview</tizen:name>$1  <tizen:icon src="icon.png"/>` +
    `$1  <tizen:description>The recently watched channels on the home screen</tizen:description>$1  <tizen:category name="http://tizen.org/category/service"/>$1</tizen:service>` +
    `$1<tizen:service id="${id}.Service">$1  <tizen:content src="${SERVICE_FILE}"/>$1  <tizen:name>SkMate QR</tizen:name>$1  <tizen:description>The page a phone opens over the home Wi-Fi, only while the QR is on the screen</tizen:description>$1</tizen:service>` +
    `$1<tizen:metadata key="http://samsung.com/tv/metadata/use.preview" value="bg_service"/>` +
    `$1<tizen:app-control>$1  <tizen:src name="index.html" reload="disable"/>$1  <tizen:operation name="http://samsung.com/appcontrol/operation/eden_resume"/>$1</tizen:app-control>`);
  // The home bar of 2016-2021 draws the icon 16:9 and pulls a square one wide; a set that takes the first icon gets the wide one.
  out = put(out, /(\n *)<icon src="icon\.png"\/>/, `$1<icon src="${WIDE_ICON}" width="1280" height="720"/>$1<icon src="icon.png" width="512" height="512"/>`);
  return out;
}

/** The service as one file, the page for the phone inside: no path of the TV to look anything up by. */
export function qrService() {
  const file = (p) => fileURLToPath(new URL(p, import.meta.url));
  const page = JSON.stringify(lanPage()).replace(/[\u2028\u2029]/g, (c) => (c === "\u2028" ? "\\u2028" : "\\u2029")); // line ends to an old engine
  const wrap = (name, code) => `${JSON.stringify(name)}: function (module, exports, require) {\n${code}\n}`;
  const read = (p) => readFileSync(file(p), "utf8").replace(/\r\n/g, "\n");
  // Joined by hand: both files are plain ES5, and what the TV runs is what is read here and checked by the tests.
  return `var files = {\n${[
    wrap("server", read("../webos/service/server.js")),
    wrap("page", `module.exports = ${page};`),
    wrap("service", read("service/service.js").replace('require("../../webos/service/server.js")', 'require("server")').replace('require("./page.html")', 'require("page")')),
  ].join(",\n")}\n};
var made = {};
function load(name) {
  if (!files[name]) return require(name);
  if (!made[name]) { made[name] = { exports: {} }; files[name](made[name], made[name].exports, load); }
  return made[name].exports;
}
module.exports = load("service");
`;
}
