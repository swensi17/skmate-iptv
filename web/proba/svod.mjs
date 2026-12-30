import fs from "node:fs"; // medians of z-<tag>-<n>.json, side by side
const by = {}; for (const f of fs.readdirSync(".")) { const m = /^z-(\w+)-(\d+)\.json$/.exec(f); if (m) (by[m[1]] ??= []).push(JSON.parse(fs.readFileSync(f))); }
const tags = Object.keys(by).sort(), med = (a) => { a = a.filter((x) => typeof x === "number").sort((x, y) => x - y); return a.length ? a[a.length >> 1] : NaN; };
const names = Object.keys(by[tags[0]][0]).filter((x) => x !== "errors");
for (const n of names) for (const k of ["ms", "open", "step", "stepMax", "work", "script", "style", "layout", "nStyle", "nLayout", "long", "longMax", "longSum", "lost", "nodes"]) {
  const v = tags.map((t) => med(by[t].map((r) => r[n]?.[k]))); if (v.some((x) => !Number.isNaN(x))) console.log(`== ${n.padEnd(18)} ${k.padEnd(9)} ${v.map((x, i) => `${tags[i]} ${String(x).padStart(6)}`).join("   ")}`);
}
