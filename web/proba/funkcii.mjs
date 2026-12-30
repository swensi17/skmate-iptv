// Кто съел время: node funkcii.mjs <dist с картами> <корень web> файл.cpuprofile ...
import fs from "node:fs"; import path from "node:path"; import { createRequire } from "node:module";
const [dist, web, ...files] = process.argv.slice(2), need = createRequire(path.resolve(web, "package.json")), { TraceMap, originalPositionFor } = need("@jridgewell/trace-mapping");
const maps = new Map(), code = new Map(), find = (n) => { for (const d of ["assets", "."]) { const f = path.join(dist, d, n); if (fs.existsSync(f)) return f; } return null; };
const load = (n) => { if (maps.has(n)) return maps.get(n); const f = find(n); let m = null; if (f) { code.set(n, fs.readFileSync(f, "utf8").split("\n")); for (const g of [f + ".map", f.replace(/\.chunk$/, ".js.map")]) if (fs.existsSync(g)) { m = new TraceMap(JSON.parse(fs.readFileSync(g, "utf8"))); break; } } maps.set(n, m); return m; };
for (const file of files) {
  const p = JSON.parse(fs.readFileSync(file));
  if (p.head) { p.nodes = []; const go = (n) => { p.nodes.push({ id: n.id, callFrame: { functionName: n.functionName ?? n.callFrame?.functionName ?? "", url: n.url ?? n.callFrame?.url ?? "", lineNumber: n.callFrame?.lineNumber ?? n.lineNumber, columnNumber: n.callFrame?.columnNumber ?? n.columnNumber }, children: (n.children ?? []).map((c) => c.id) }); (n.children ?? []).forEach(go); }; go(p.head); }
  if (!p.timeDeltas && p.timestamps) p.timeDeltas = p.timestamps.map((x, i) => i ? x - p.timestamps[i - 1] : 0);
  const by = new Map(p.nodes.map((n) => [n.id, n])), up = new Map(); for (const n of p.nodes) for (const c of n.children ?? []) up.set(c, n.id);
  const memo = new Map(), who = (n) => { if (memo.has(n.id)) return memo.get(n.id); const c = n.callFrame, u = (c.url || "").split("/").pop().split("?")[0]; let r;
    if (!u) r = { k: c.functionName || "(anon)", s: c.functionName.startsWith("(") ? c.functionName : "(движок)" };
    else { const m = load(u), o = m ? originalPositionFor(m, { line: c.lineNumber + 1, column: c.columnNumber }) : null;
      if (o?.source) { const s = o.source.replace(/^.*?((apps|packages|node_modules)\/)/, "$1"), i = m.sources.indexOf(o.source), line = (m.sourcesContent?.[i] ?? "").split("\n")[o.line - 1] ?? ""; r = { k: `${o.name || c.functionName || "?"} ${s}:${o.line} «${line.trim().slice(0, 70)}»`, s }; }
      else { const l = code.get(u)?.[c.lineNumber] ?? ""; r = { k: `${c.functionName || "(anon)"} ${u}:${c.lineNumber + 1}:${c.columnNumber} «${l.slice(c.columnNumber, c.columnNumber + 90)}»`, s: "без карты: " + u.slice(0, 24) }; } }
    memo.set(n.id, r); return r; };
  const S = {}, A = {}, F = {}, B = {}; let t = 0; const t1 = [];
  // PAUZA=1: только самый долгий занятый кусок без простоя дольше 3 мс.
  if (process.env.PAUZA) { let best = [0, 0, 0], s = 0, idle = 0, len = 0, at = 0, when = 0; p.samples.forEach((id, i) => { const d = p.timeDeltas[i] / 1000; at += d; if (by.get(id).callFrame.functionName === "(idle)") { idle += d; if (idle > 3) { s = i + 1; len = 0; } } else { idle = 0; len += d; if (len > best[2]) { best = [s, i, len]; when = at; } } }); console.log(`== ${path.basename(file)} ПАУЗА ${Math.round(best[2])} мс, закончилась на ${Math.round(when)} мс от начала отрезка`); p.samples = p.samples.slice(best[0], best[1] + 1); p.timeDeltas = p.timeDeltas.slice(best[0], best[1] + 1); }
  p.samples.forEach((id, i) => { const d = (p.timeDeltas[i] ?? 0) / 1000; t += d; const n = who(by.get(id)); S[n.k] = (S[n.k] ?? 0) + d; F[n.s] = (F[n.s] ?? 0) + d; const seen = new Set(); for (let x = id; x; x = up.get(x)) { const k = who(by.get(x)).k; if (seen.has(k)) continue; seen.add(k); A[k] = (A[k] ?? 0) + d; const b = B[k] ??= { n: 0, last: -1e9, runs: [] }; if (t - b.last > 700) { b.n++; b.runs.push(Math.round(t / 100) / 10); } b.last = t; } });
  const top = (o, n, f = () => "") => Object.entries(o).sort((a, b) => b[1] - a[1]).slice(0, n).map(([k, v]) => `==   ${v.toFixed(0).padStart(6)} ${k}${f(k)}`).join("\n");
  const T = path.basename(file); console.log(`== ${T} всего ${Math.round(t)} мс\n== ${T} ПО ФАЙЛАМ\n${top(F, 40)}\n== ${T} САМИ\n${top(S, 60)}\n== ${T} С ВЛОЖЕННЫМИ (число заходов, секунды начала)\n${top(A, 110, (k) => ` [${B[k].n}: ${B[k].runs.slice(0, 12).join(" ")}]`)}`);
}
