// Память страницы: node mem.mjs <наборы через запятую> <повтор> <минут>. Набор: сборка:дизайн:каналов:видео[:без], все наборы идут рядом.
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs"; import { execSync } from "node:child_process";
const [sets, turn, mins] = [process.argv[2].split(","), Number(process.argv[3] || 1), Number(process.argv[4] || 1)]; fs.mkdirSync("out", { recursive: true });
const DIST = { new: "web/apps/tv/dist", was: "base/dist" }; const MB = (b) => Math.round(b / 104857.6) / 10; const out = {}; let bad = 0;
const ps = () => execSync("ps -eo pid=,ppid=,args=", { maxBuffer: 1e8 }).toString().split("\n").map((l) => /^\s*(\d+)\s+(\d+)\s+(.*)$/.exec(l)).filter(Boolean).map((m) => ({ pid: +m[1], up: +m[2], a: m[3] }));
const roll = (pid) => { const t = fs.readFileSync(`/proc/${pid}/smaps_rollup`, "utf8"); const g = (k) => Number(new RegExp(`^${k}:\\s+(\\d+)`, "m").exec(t)?.[1] ?? 0) * 1024; return { pss: MB(g("Pss")), own: MB(g("Private_Dirty") + g("Private_Clean")), anon: MB(g("Pss_Anon")) }; };
async function one(set) {
  const [b, design, n, video, no = ""] = set.split(":"); const TV = await provider(Number(n), no);
  const a = await open({ dist: DIST[b], block: /views/.test(no) ? /(SettingsSheet|SearchView|VodView|VodDetails|VodPlayer|SportView|MultiviewScreen)-/ : null, seed: seed(TV.url, { design, ...(/buf(\d+)/.test(no) ? { buffer: Number(/buf(\d+)/.exec(no)[1]) } : {}) }, /hls/.test(no) ? `S("skmate.hlsfirst","1");` : ""), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] });
  const res = { set, turn }; try {
    const all = ps(); const root = await a.pid(); const kids = new Set([root]); for (let i = 0; i < 4; i++) for (const p of all) if (kids.has(p.up)) kids.add(p.pid);
    const page = [...kids].filter((p) => /--type=renderer/.test(all.find((x) => x.pid === p)?.a ?? "")).map((p) => ({ p, m: roll(p).pss })).sort((x, y) => y.m - x.m)[0].p; const gpu = [...kids].find((p) => /--type=gpu-process/.test(all.find((x) => x.pid === p)?.a ?? ""));
    await sleep(15000); const drm = design === "drm";
    if (video === "1") {
      if (!drm) for (let i = 0; i < 4 && !/Канал \d/.test(await a.ev("document.activeElement.textContent||''")); i++) { await a.key("ArrowRight"); await sleep(600); }
      await a.key("Enter"); await sleep(3000); if (!drm) { await a.key("Enter"); await sleep(1500); }
    }
    if (/prog/.test(no)) { // «Программа» одного канала с архивом: открыть, дождаться передач, закрыть
      await a.key("ArrowDown"); await sleep(300); await a.key("ArrowDown"); await sleep(300); await a.key("ArrowDown"); await sleep(500);
      for (const type of ["rawKeyDown", "keyUp"]) await a.send("Input.dispatchKeyEvent", { type, key: "Unidentified", windowsVirtualKeyCode: 403 }); await sleep(6000);
      res.prog = await a.ev(`document.querySelector(".drm").innerText.slice(0,300)`); console.log(set, "PROG", JSON.stringify(res.prog)); await a.shot(`out/${set.replace(/:/g, "-")}-prog.jpg`); if (!/Программа/.test(res.prog)) { bad++; res.BAD = "программа не открылась"; }
      await a.key("Escape"); await sleep(1000);
    }
    const probe = async (at) => {
      const raw = roll(page), g0 = gpu ? roll(gpu).pss : 0; await a.send("HeapProfiler.collectGarbage"); await sleep(1500); await a.send("HeapProfiler.collectGarbage"); await sleep(1500);
      const h = await a.send("Runtime.getHeapUsage"), d = await a.send("Memory.getDOMCounters");
      res[at] = { ...raw, gpu: g0, after: roll(page).pss, js: MB(h.usedSize), jsAll: MB(h.totalSize), blink: MB(h.embedderHeapUsedSize ?? 0), store: MB(h.backingStorageSize ?? 0), nodes: d.nodes, listeners: d.jsEventListeners, playing: await a.ev(`[].some.call(document.querySelectorAll("video"),function(v){return v.currentTime>1&&!v.paused})`), buffered: await a.ev(`(function(){var v=document.querySelector("video");if(!v||!v.buffered.length)return null;var b=v.buffered;return [Math.round(v.currentTime-b.start(0)),Math.round(b.end(b.length-1)-v.currentTime)]})()`), src: await a.ev(`(document.querySelector("video")||{}).currentSrc||""`), where: await a.ev(`document.querySelector(".drm")?"lite":"full"`) };
      if ((video === "1") !== res[at].playing || (drm ? "lite" : "full") !== res[at].where) { bad++; res[at].BAD = true; }
      console.log(JSON.stringify({ set, turn, at, ...res[at] }));
    };
    const t0 = Date.now(); await sleep(60000); await probe("1");
    if (turn === 1) {
      await a.shot(`out/${set.replace(/:/g, "-")}.jpg`);
      // из чего состоит: дамп самого Chrome и снимок кучи
      a.trace.length = 0; a.trace.done = false; await a.send("Tracing.start", { traceConfig: { includedCategories: ["disabled-by-default-memory-infra"], excludedCategories: ["*"], memoryDumpConfig: { triggers: [] } }, transferMode: "ReportEvents" });
      await a.send("Tracing.requestMemoryDump", { levelOfDetail: "detailed" }); await a.send("Tracing.end"); for (let i = 0; i < 100 && !a.trace.done; i++) await sleep(100);
      const parts = {}; for (const e of a.trace) if (e.pid === page || a.trace.length < 3) for (const [k, v] of Object.entries(e.args?.dumps?.allocators ?? {})) if (k.split("/").length <= 2) { const s = parseInt(v.attrs?.effective_size?.value ?? v.attrs?.size?.value ?? "0", 16); if (s > 200000) parts[k] = MB(s); }
      res.parts = parts;
      const src = JSON.parse(await a.ev(`JSON.stringify(performance.getEntriesByType("resource").filter(function(e){return /\\.(js|css|woff2)/.test(e.name)}).map(function(e){return [e.name.split("/").pop(),e.decodedBodySize]}))`)); res.files = src;
      await a.snapshot(`out/${set.replace(/:/g, "-")}.heap`); res.heap = heap(`out/${set.replace(/:/g, "-")}.heap`); fs.rmSync(`out/${set.replace(/:/g, "-")}.heap`);
    }
    if (mins > 1) { await sleep(Math.max(0, mins * 60000 - (Date.now() - t0))); await probe(String(mins)); }
  } catch (e) { bad++; res.error = e.stack; console.log(set, "FAIL", e.message); } finally { await a.close(); TV.close(); } out[set] = res;
}
// Снимок кучи: размер по видам, по конструкторам и самые длинные строки
function heap(f) {
  const s = JSON.parse(fs.readFileSync(f, "utf8")), m = s.snapshot.meta, F = m.node_fields, W = F.length, T = m.node_types[0], [t, n, z] = [F.indexOf("type"), F.indexOf("name"), F.indexOf("self_size")]; const kinds = {}, by = {}, strs = [];
  for (let i = 0; i < s.nodes.length; i += W) { const k = T[s.nodes[i + t]], size = s.nodes[i + z], name = s.strings[s.nodes[i + n]] ?? ""; kinds[k] = (kinds[k] ?? 0) + size; if (k !== "string") { const q = `${k} ${name.slice(0, 60)}`; (by[q] = by[q] ?? [0, 0])[0] += size; by[q][1]++; } if (size > 20000 && k.includes("string")) strs.push([MB(size), name.slice(0, 90)]); }
  return { kinds: Object.fromEntries(Object.entries(kinds).map(([k, v]) => [k, MB(v)])), top: Object.entries(by).sort((a, b) => b[1][0] - a[1][0]).slice(0, 40).map(([k, v]) => [k, MB(v[0]), v[1]]), strs: strs.sort((a, b) => b[0] - a[0]).slice(0, 25) };
}
await Promise.all(sets.map((s, i) => sleep(i * 1500).then(() => one(s)))); fs.writeFileSync(`out/mem-${turn}-${sets[0].replace(/:/g, "-")}.json`, JSON.stringify(out)); process.exit(bad ? 1 : 0);
