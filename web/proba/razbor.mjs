// node razbor.mjs prof-*.json: что держало главный поток от нажатия до кадра. Профиль V8, метка сводит часы.
import fs from "node:fs";
for (const file of process.argv.slice(2)) {
  const { metka, gid, press, profile: p } = JSON.parse(fs.readFileSync(file)); if (!p) { console.log(file, "профиля нет"); continue; }
  const by = new Map(); const name = (n) => { const c = n.callFrame || n; return `${c.functionName || "(без имени)"}@${(c.url || "").split("/").pop().replace(/-legacy.*/, "")}:${c.lineNumber ?? ""}`; };
  if (p.head) { const go = (n, up) => { by.set(n.id, { n: name(n), up }); (n.children || []).forEach((c) => go(c, n.id)); }; go(p.head, null); }
  else { for (const n of p.nodes) by.set(n.id, { n: name(n), up: null }); for (const n of p.nodes) for (const c of n.children || []) by.get(c).up = n.id; }
  let ts = p.timestamps; if (!ts) { let t = p.startTime; ts = p.timeDeltas.map((d) => (t += d)); }
  const path = (id) => { const o = []; for (let x = by.get(id); x; x = by.get(x.up)) o.push(x.n); return o; };
  const at = p.samples.findIndex((s) => path(s).some((n) => /^p?\.?metka|^metka/.test(n))); if (at < 0) { console.log(file, "метки нет, строк", p.samples.length); continue; }
  const zero = ts[at] / 1000 - metka; console.log(`=== ${file}: нажатия ${JSON.stringify(press.map((x) => x[1]))}`);
  const worst = press.map((x, i) => [i, ...x]).filter((x) => x[2]).sort((a, b) => b[2] - a[2]).slice(0, 3); if (!worst.some((x) => x[0] === 0)) worst.push([0, ...press[0]]);
  for (const [i, t, ms] of worst) {
    const a = (t + zero) * 1000, b = (t + ms + zero) * 1000, self = {}, tot = {}; let all = 0;
    for (let k = 0; k < ts.length - 1; k++) { if (ts[k] < a || ts[k] > b) continue; const d = Math.min(ts[k + 1], b) - ts[k], w = path(p.samples[k]); all += d; self[w[0]] = (self[w[0]] || 0) + d; for (const n of new Set(w)) tot[n] = (tot[n] || 0) + d; }
    const top = (o, n) => Object.entries(o).filter(([k]) => !/^\(root\)|^\(idle\)/.test(k)).sort((x, y) => y[1] - x[1]).slice(0, n).map(([k, v]) => `${k} ${Math.round(v / 1000)}`).join(" | ");
    console.log(`-- нажатие ${i + 1}, через ${Math.round((t - gid) / 100) / 10} с после запроса гида: ${ms} мс, в профиле ${Math.round(all / 1000)}, стоял ${Math.round((self["(idle)@:0"] || self["(idle)@:-1"] || 0) / 1000)}\n   само: ${top(self, 12)}\n   вместе с вызовами: ${top(tot, 30)}`);
  }
}
