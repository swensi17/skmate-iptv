import { readFileSync } from "node:fs";
const code = readFileSync(process.argv[2], "utf8");
const ok = (n, c) => { console.log(c ? "ok" : "ПЛОХО", n); if (!c) process.exitCode = 1; };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const file = { n: 0, set: {} }; let broken = false, writes = 0;
class Storage { getItem(k) { return Object.hasOwn(this, k) ? this[k] : null; } setItem(k, v) { this[k] = String(v); } removeItem(k) { delete this[k]; } clear() { for (const k of Object.keys(this)) delete this[k]; } }
const P = { ...Object.fromEntries(["getItem", "setItem", "removeItem", "clear"].map((k) => [k, Storage.prototype[k]])) };
/** Страница с таким localStorage. */
function page(items) {
  Object.assign(Storage.prototype, P);
  const s = Object.assign(new Storage(), items);
  globalThis.Storage = Storage; Object.defineProperty(globalThis, "localStorage", { value: s, configurable: true });
  globalThis.location = { hostname: "tauri.localhost" }; globalThis.addEventListener = () => {};
  globalThis.XMLHttpRequest = class { open(m, u, a) { if (a !== false) throw 1; } send() { this.responseText = JSON.stringify(file); } };
  globalThis.window = { fetch() {}, skmateHost: { ask: async (c, { change }) => { await sleep(5); if (broken) throw new Error("диск"); writes++; const x = JSON.parse(JSON.stringify(change)); file.n = Math.max(file.n, x.n); for (const [k, v] of Object.entries(x.set)) if (v === null) delete file.set[k]; else file.set[k] = v; } } };
  new Function(code)(); return s;
}
const data = (s) => JSON.stringify(Object.entries(s).filter(([k]) => k !== "desk.n").sort());
const file_ = () => JSON.stringify(Object.entries(file.set).sort());
let s = page({ старое: "1" }); await sleep(300); ok("первый запуск переносит всё", file_() === data(s) && file.n === 1);
s.setItem("a", "1"); s.setItem("b", "2"); s.setItem("a", "3"); s.removeItem("старое"); await sleep(300);
ok("правки в файле одной записью", file_() === '[["a","3"],["b","2"]]' && writes === 2);
s.setItem("a", "3"); await sleep(300); ok("то же значение не пишется", writes === 2);
const old = { ...s }; s.setItem("c", "9"); s.removeItem("b"); await sleep(300); const last = data(s);
s = page(old); ok("отставший движок догнан", data(s) === last && s.getItem("desk.n") === String(file.n));
s = page({}); ok("пустой движок восстановлен", data(s) === last);
const w = writes; await sleep(300); ok("восстановление не пишет назад", writes === w);
s = page({ ...s, a: "новее" }); await sleep(300); ok("незаписанная правка дописана", file.set.a === "новее");
broken = true; s.setItem("d", "4"); await sleep(300); broken = false; await sleep(1200); ok("после ошибки диска повтор", file.set.d === "4");
s.setItem("e", "\ud800"); s.setItem("f", "6"); await sleep(300); ok("половина символа не мешает остальным", file.set.f === "6" && !("e" in file.set));
s.setItem("skmate.cache.1", "список"); s.setItem("skmate.cache.1.at", "5"); await sleep(300); const before = { ...s };
ok("копия списка в файл не идёт", !Object.keys(file.set).some((k) => k.startsWith("skmate.cache.")));
s.removeItem("a"); await sleep(300); s = page(before); ok("удалённое не вернулось", s.getItem("a") === null && s.getItem("skmate.cache.1") === "список");
s = page({ ...s, a: "новое", "desk.n": String(file.n + 1) }); ok("старая запись не затёрла новую", s.getItem("a") === "новое"); await sleep(300);
s.clear(); await sleep(300); ok("очистка", file_() === "[]");
