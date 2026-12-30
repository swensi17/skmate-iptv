/*
 * Копия медиатеки для skmate.uz: провайдеры в России закрывают сервер целиком, а сайт там открывается.
 *   node scripts/zal.mjs <папка zal>
 * kino/  то, что приложение спрашивает у /skmate/tv/kino/: version, v1.json, known.json, страницы каналов
 * logo/  знаки студий и постеры, сделанные сервером
 * p/w342/  постеры и кадры фильмов каталога, только этот размер
 * Запросы не чаще десяти в секунду. Картинка, что уже лежит в папке, второй раз не качается, лишняя удаляется.
 */
import { mkdir, readdir, readFile, rename, rm, stat, writeFile } from "node:fs/promises";
import { join, resolve } from "node:path";

const TV = "https://nutrokstore.xyz/skmate/tv/", PICTURES = "https://nutrokstore.xyz/skmate/tmdb/w342/";
const MOST = 80 * 1024 * 1024, GAP_MS = 110, PAGE = 60;
/** Больше ничего у каталога нет: новое поле сначала смотрит человек. */
const TOP = ["v", "places", "studios", "sets", "films", "since", "top", "tubes", "rows", "hid", "names"];
const FILM = ["id", "k", "n", "y", "g", "c", "m", "r", "v", "h", "p", "b", "d", "s", "w", "o", "x", "yt", "u", "l", "rt", "rp"];
const TUBE = ["id", "n", "p", "c", "g", "f", "v", "rt", "rp", "rn", "rv", "rvt", "rvp"];

const out = resolve(process.argv[2] ?? "zal");
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
let last = 0;
async function get(url) {
  for (let n = 0; ; n++) {
    await wait(Math.max(0, last + GAP_MS - Date.now()));
    last = Date.now();
    try {
      const r = await fetch(url, { signal: AbortSignal.timeout(40_000) });
      if (r.status === 404) return null;
      if (r.ok) return Buffer.from(await r.arrayBuffer());
      throw new Error(`HTTP ${r.status}`);
    } catch (e) { if (n >= 3) throw new Error(`${url}: ${e.message}`); await wait(2_000 * (n + 1)); }
  }
}
const must = async (url) => { const got = await get(url); if (!got) throw new Error(`${url}: нет файла`); return got; };
const only = (what, x, known) => { const odd = Object.keys(x).filter((k) => !known.includes(k)); if (odd.length) throw new Error(`${what}: незнакомые поля ${odd.join(", ")}`); };

/** Все файлы каталога одной версии: сменилась посреди работы, читаем сначала. */
async function catalog() {
  for (let n = 0; n < 4; n++) {
    const files = new Map(), version = await must(`${TV}kino/version`), { v } = JSON.parse(version.toString());
    files.set("version", version);
    for (const name of ["v1.json", "known.json"]) files.set(name, await must(`${TV}kino/${name}?v=${v}`));
    const hall = JSON.parse(files.get("v1.json").toString());
    only("каталог", hall, TOP);
    hall.films.forEach((f) => only(f.id, f, FILM));
    for (const t of hall.tubes ?? []) {
      only(t.id, t, TUBE);
      if (!t.c) continue;
      for (const page of ["all", ...Array.from({ length: Math.ceil(t.c / PAGE) }, (_, i) => i)]) {
        const name = `tube-${t.id}-${page}.json`, body = await must(`${TV}kino/${name}?v=${v}`);
        only(name, JSON.parse(body.toString()), ["c", "v", "rt", "rp"]);
        files.set(name, body);
      }
    }
    if (JSON.parse((await must(`${TV}kino/version`)).toString()).v === v) return { files, hall };
    console.log("каталог сменился, читаю сначала");
  }
  throw new Error("каталог всё время меняется");
}

const size = (path) => stat(path).then((x) => x.size, () => 0);
/** Файл встаёт на место целым. */
async function put(path, body) { await writeFile(`${path}.tmp`, body); await rename(`${path}.tmp`, path); }
async function clean(dir, keep) { let n = 0; for (const x of await readdir(dir)) if (!keep.has(x)) { await rm(join(dir, x)); n++; } return n; }

const dirs = { kino: join(out, "kino"), logo: join(out, "logo"), p: join(out, "p", "w342") };
for (const d of Object.values(dirs)) await mkdir(d, { recursive: true });
const { files, hall } = await catalog();
let total = 0;
for (const [name, body] of files) { await put(join(dirs.kino, name), body); total += body.length; }
await clean(dirs.kino, files);

const logos = new Set((hall.studios ?? []).filter((x) => x[2]).map((x) => `kn-${x[0]}.png`));
const posters = new Set(), stills = new Set();
for (const f of hall.films) for (const [path, to] of [[f.p, posters], [f.b, stills]]) {
  const own = /\/tv\/logo\/(kino-[\w-]+\.(?:jpg|png|webp))$/.exec(path ?? ""), tmdb = /^\/([A-Za-z0-9]{8,64}\.(?:jpg|png))$/.exec(path ?? "");
  if (own) logos.add(own[1]); else if (tmdb) to.add(tmdb[1]);
}
const lost = [], kept = new Set();
let fresh = 0, over = 0;
/** Сначала постеры, кадры широких карточек на оставшееся место. */
async function picture(dir, from, name) {
  const path = join(dir, name), had = await size(path);
  if (had) { total += had; kept.add(name); return; }
  if (total >= MOST) { over++; return; }
  const body = await get(from + name);
  const kind = body && (body.subarray(0, 3).toString("hex") === "ffd8ff" || body.subarray(1, 4).toString() === "PNG" || body.subarray(8, 12).toString() === "WEBP");
  if (!kind) { lost.push(name); return; }
  if (total + body.length > MOST) { over++; return; }
  await put(path, body);
  total += body.length; kept.add(name);
  if (++fresh % 200 === 0) console.log(`картинок скачано ${fresh}, всего ${(total / 1048576).toFixed(1)} МБ`);
}
for (const x of logos) await picture(dirs.logo, `${TV}logo/`, x);
for (const x of posters) await picture(dirs.p, PICTURES, x);
for (const x of stills) if (!posters.has(x)) await picture(dirs.p, PICTURES, x);
const gone = await clean(dirs.logo, kept) + await clean(dirs.p, kept);
console.log(`${out}\nфайлов каталога ${files.size}, знаков ${logos.size}, постеров ${posters.size}, кадров ${stills.size}\nскачано ${fresh}, удалено лишних ${gone}, не нашлось ${lost.length}, не вошло ${over}\nразмер ${(total / 1048576).toFixed(1)} МБ`);
if (lost.length) console.log(lost.slice(0, 20).join("\n"));
