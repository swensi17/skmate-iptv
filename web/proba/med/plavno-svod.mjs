// Медианы по прогонам: node plavno-svod.mjs b31 v32
import fs from "node:fs";
const tags = process.argv.slice(2), med = (a) => { const b = a.filter((x) => typeof x === "number").sort((x, y) => x - y); return b.length ? b[b.length >> 1] : "-"; };
const S = Object.fromEntries(tags.map((t) => [t, fs.readdirSync(".").filter((f) => f.startsWith(`p-${t}-`) && f.endsWith(".json")).map((f) => JSON.parse(fs.readFileSync(f, "utf8"))).filter((r) => r["сразу"])]));
const one = S[tags[0]][0];
for (const mode of Object.keys(one).filter((m) => m !== "память")) for (const seg of Object.keys(one[mode])) for (const k of Object.keys(one[mode][seg])) if (k !== "list" && k !== "way")
  console.log(`## ${mode} | ${seg} | ${k} | ` + tags.map((t) => { const v = S[t].map((r) => r[mode]?.[seg]?.[k]); return `${t} ${med(v)} (${v.join(" ")})`; }).join(" | "));
