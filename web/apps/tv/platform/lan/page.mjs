// The page for a phone on the home Wi-Fi as one file: page.html with the style of the site's own page (public/add), the
// logo and crypto.js inside. Written into the packages by scripts/package-tv.mjs and scripts/samsung-proba.mjs.
import { readFileSync } from "node:fs";

const read = (p) => readFileSync(new URL(p, import.meta.url), "utf8").replace(/\r\n/g, "\n");

export function lanPage() {
  const style = /<style>\n([\s\S]*?)<\/style>/.exec(read("../../public/add/index.html"))?.[1];
  if (!style) throw new Error("public/add/index.html: no style");
  const logo = `data:image/png;base64,${readFileSync(new URL("../../public/add/logo.png", import.meta.url)).toString("base64")}`;
  const parts = { STYLE: `\n${style.trimEnd()}`, LOGO: logo, CRYPTO: `\n${read("crypto.js")}` };
  const html = read("page.html").replace(/\/\*(STYLE|LOGO|CRYPTO)\*\//g, (_, n) => parts[n]);
  const outside = html.replace(/<!--[\s\S]*?-->/g, "").match(/(?:src|href)="(?!data:)[^"]*"|url\([^)]*\)|@import|\bfetch\(/);
  if (outside) throw new Error(`the page asks for something outside: ${outside[0]}`);
  return html;
}
