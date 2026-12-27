// Подписывает страницу Lite для Android и раскладывает файлы для https://skmate.uz/lite/android/
//   node packages/drm/sign-android.mjs --new-key <файл>            новая пара: закрытый ключ в файл, открытый на экран (LITE_KEY в app/build.gradle.kts)
//   node packages/drm/sign-android.mjs --key <файл> --out <папка> [--bridge 1-2]
// Номер страницы и моста: src/android/page.json. Номер поднимать на каждую выкладку: приложение не берёт прежний и меньший.
// ECDSA P-256, а не Ed25519 оболочки ТВ: Android знает Ed25519 только с 13-й версии.
import { createHash, createPrivateKey, createPublicKey, generateKeyPairSync, sign, verify } from "node:crypto";
import { spawnSync } from "node:child_process"; import fs from "node:fs"; import path from "node:path"; import { fileURLToPath } from "node:url";
const here = path.dirname(fileURLToPath(import.meta.url));
const arg = (name) => { const i = process.argv.indexOf(name); return i < 0 ? undefined : process.argv[i + 1]; };
const stop = (why) => { console.error(why); process.exit(1); };
const open = (key) => createPublicKey(key).export({ type: "spki", format: "der" }).toString("base64");

const fresh = arg("--new-key");
if (fresh) {
  const { privateKey } = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  fs.writeFileSync(fresh, privateKey.export({ type: "pkcs8", format: "pem" }), { flag: "wx", mode: 0o600 });
  console.log(open(privateKey));
  process.exit(0);
}

const keyPath = arg("--key"), out = arg("--out");
if (!keyPath || !out) stop("нужны --key <файл> и --out <папка>");
const key = createPrivateKey(fs.readFileSync(keyPath));
if (key.asymmetricKeyType !== "ec" || key.asymmetricKeyDetails?.namedCurve !== "prime256v1") stop("нужен ключ ECDSA P-256: сделать его можно через --new-key");
const { page, bridge } = JSON.parse(fs.readFileSync(path.join(here, "src/android/page.json"), "utf8"));
const [min, max = min] = (arg("--bridge") ?? String(bridge)).split("-").map(Number);
if (!(min >= 1 && min <= bridge && bridge <= max)) stop(`мост страницы ${bridge} вне ${min}-${max}`);

const dir = path.join(out, String(page));
if (fs.existsSync(dir)) stop(`${dir} уже есть: поднимите номер в src/android/page.json`);
if (spawnSync(process.execPath, [path.join(here, "build-android.mjs"), dir], { stdio: "inherit" }).status !== 0) stop("страница не собралась");
for (const f of ["index.html", "page.json"]) fs.unlinkSync(path.join(dir, f)); // рамка и её запреты всегда из приложения
const js = fs.readFileSync(path.join(dir, "drm.js"));
const payload = JSON.stringify({ what: "lite-android", page, bridge: { min, max }, files: { "drm.js": { size: js.length, sha256: createHash("sha256").update(js).digest("hex") } } });
const sig = sign("sha256", Buffer.from(payload, "utf8"), key);
if (!verify("sha256", Buffer.from(payload, "utf8"), createPublicKey(key), sig)) stop("подпись не сошлась");
fs.writeFileSync(path.join(out, "page.json"), JSON.stringify({ payload, sig: sig.toString("base64") }));
console.log(`страница ${page}, мост ${min}-${max}, drm.js ${js.length} байт\nоткрытый ключ: ${open(key)}`);
