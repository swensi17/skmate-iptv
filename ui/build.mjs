// Экраны берутся из ветки `lg-tizen` на коммите из файла WEB, поверх ложатся правки из `patches`: node ui/build.mjs
import { execSync } from "node:child_process";
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
// Не ui/web: для Windows это то же имя, что у файла WEB.
const [web, dist] = [join(here, "../target/web"), join(here, "dist")];
const run = (cmd, cwd) => execSync(cmd, { cwd, stdio: "inherit" });
// Выпуск, с которым выходят эти экраны: в ветке номер ставят позже, а программа сравнивает с ним выпуски на GitHub.
const screens = "2.9.35";
const commit = readFileSync(join(here, "WEB"), "utf8").trim();

if (!existsSync(join(web, ".git"))) {
  mkdirSync(web, { recursive: true });
  run(`git init -q "${web}"`, here);
  run("git config core.autocrlf false", web);
}
run(`git fetch -q --depth 1 https://github.com/swensi17/skmate-iptv.git ${commit}`, web);
run("git checkout -q -f FETCH_HEAD", web);
run("git clean -qfd", web);
for (const p of readdirSync(join(here, "patches")).filter((f) => f.endsWith(".patch")).sort()) run(`git apply --whitespace=nowarn "${join(here, "patches", p)}"`, web);

const about = join(web, "web/apps/tv/package.json");
writeFileSync(about, readFileSync(about, "utf8").replace(/"version": "[^"]+"/, `"version": "${screens}"`));

run("npm ci --no-audit --no-fund", join(web, "web"));
run("npm run build", join(web, "web"));
rmSync(dist, { recursive: true, force: true });
// Сборка для старых телевизоров на компьютере не нужна.
cpSync(join(web, "web/apps/tv/dist"), dist, { recursive: true, filter: (f) => !/\.map$|-legacy-[\w-]+\.(js|chunk)$/.test(f) });
