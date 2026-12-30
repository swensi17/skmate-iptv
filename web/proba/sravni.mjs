import fs from "node:fs"; const [a, b] = process.argv.slice(2, 4).map((f) => JSON.parse(fs.readFileSync(f, "utf8")));
for (const s of Object.keys(b)) { const x = a[s], y = b[s]; if (!x || !y) { console.log(`== стили ${s}: нечего сравнить (до ${!!x}, после ${!!y})`); continue; }
  const both = Object.keys(y).filter((k) => x[k]), d = []; for (const k of both) for (const p in y[k]) if (x[k][p] !== y[k][p]) d.push(`${k} {${p}: ${x[k][p]} -> ${y[k][p]}}`);
  console.log(`== стили ${s}: общих элементов ${both.length} из ${Object.keys(x).length}/${Object.keys(y).length}, отличий ${d.length}`); d.slice(0, 25).forEach((l) => console.log("     " + l.slice(0, 260))); }
