import fs from "node:fs"; // self and total time by function
for (const f of process.argv.slice(2)) { const p = JSON.parse(fs.readFileSync(f)), by = new Map(p.nodes.map((n) => [n.id, n])), self = new Map(), up = new Map(); for (const n of p.nodes) for (const c of n.children ?? []) up.set(c, n.id);
  const nm = (n) => `${n.callFrame.functionName || "(anon)"} ${n.callFrame.url.split("/").pop().slice(0, 22)}:${n.callFrame.lineNumber + 1}`, S = {}, T = {};
  p.samples.forEach((id, i) => { const d = (p.timeDeltas[i] ?? 0) / 1000; const n = by.get(id); S[nm(n)] = (S[nm(n)] ?? 0) + d; const seen = new Set(); for (let x = id; x; x = up.get(x)) { const k = nm(by.get(x)); if (!seen.has(k)) { seen.add(k); T[k] = (T[k] ?? 0) + d; } } });
  const top = (o, n) => Object.entries(o).sort((a, b) => b[1] - a[1]).slice(0, n).map(([k, v]) => `==   ${v.toFixed(0).padStart(6)} ${k}`).join("\n");
  console.log(`== ${f} SELF\n${top(S, 22)}\n== ${f} TOTAL\n${top(T, 45)}`); }
