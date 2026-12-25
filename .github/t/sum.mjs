import fs from "node:fs"; const out = {}; const med = (l) => { const s = l.filter((x) => typeof x === "number").sort((a, b) => a - b); return s.length ? s[s.length >> 1] : NaN; };
for (const f of fs.readdirSync("in").sort()) for (const [k, l] of Object.entries(JSON.parse(fs.readFileSync("in/" + f, "utf8")))) (out[k] = out[k] || []).push(...l);
const F = ["first", "key", "key95", "worst", "late", "fps", "steps", "open", "nodes"];
console.log("| (повторов) | запуск до списка, мс | кнопка, мс | кнопка p95 | удержание: худший кадр | кадров дольше 25 мс | кадров/с | строк за 4 с | открыть список | узлов |\n|" + "---|".repeat(10));
for (const k of Object.keys(out).sort()) console.log(`| ${k} (${out[k].length}) | ${F.map((f) => Math.round(med(out[k].map((x) => x[f])))).join(" | ")} |`);
for (const k of Object.keys(out).sort()) console.log(k, JSON.stringify(out[k]));
