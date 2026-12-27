// Страницы для стенда обновления: node page.mjs <папка сайта> <ключ.pem> <номер> <вид>
import { createHash, createPrivateKey, generateKeyPairSync, sign } from "node:crypto"; import fs from "node:fs";
const [, , site, pem, n, kind] = process.argv; const page = Number(n);
const own = fs.readFileSync("app/src/main/assets/drm/drm.js", "utf8");
const mark = `;(function(){var d=document.createElement("div");d.textContent="PAGE ${n}";d.style.cssText="position:fixed;right:60px;top:30px;font:bold 60px sans-serif;color:#fff;background:#00f;z-index:99999";document.body.appendChild(d)})();`;
const inline = `;(function(){var i=new Image();var s=document.createElement("script");s.textContent="document.title='INLINE'";document.body.appendChild(s);fetch&&fetch("https://skmate.uz/").then(function(){console.log("SKMATE net open")},function(){console.log("SKMATE net shut")});setTimeout(function(){console.log("SKMATE inline "+(document.title==="INLINE"?"ran":"shut"))},500)})();`;
let js = own + mark + inline;
if (kind === "throws") js = `throw new Error("broken page");` + own;
if (kind === "plain") js = own;
if (kind === "silent") js = "var nothing=1;";
if (kind === "late") js = own + mark + `;setTimeout(function(){throw new Error("broken later")},15000);`;
const key = kind === "stranger" ? generateKeyPairSync("ec", { namedCurve: "prime256v1" }).privateKey : createPrivateKey(fs.readFileSync(pem));
const b = Buffer.from(js); const bridge = kind === "bridge" ? { min: 2, max: 2 } : { min: 1, max: 1 };
const payload = JSON.stringify({ what: "lite-android", page, bridge, files: { "drm.js": { size: b.length, sha256: createHash("sha256").update(b).digest("hex") } } });
fs.mkdirSync(`${site}/${n}`, { recursive: true });
fs.writeFileSync(`${site}/${n}/drm.js`, kind === "damaged" ? Buffer.concat([b.subarray(0, b.length - 1), Buffer.from("x")]) : b);
fs.writeFileSync(`${site}/page.json`, JSON.stringify({ payload, sig: sign("sha256", Buffer.from(payload), key).toString("base64") }));
