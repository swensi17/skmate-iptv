import { describe, expect, it } from "vitest";
import vm from "node:vm";
import { fileURLToPath } from "node:url";
import { build, loadConfigFromFile } from "vite";
import { parse } from "acorn";
import { syncGuides, syncGuidesOn } from "../../../packages/epg/src/index";

/** The worker's file as the ordinary build makes it: from the app's own config, with the target the legacy plugin sets. */
async function built() {
  const root = fileURLToPath(new URL("..", import.meta.url));
  const own = await loadConfigFromFile({ command: "build", mode: "production" }, `${root}vite.config.ts`);
  const out = await build({
    configFile: false, logLevel: "error", root, worker: own.config.worker, build: { write: false, target: "chrome64", rollupOptions: { input: "virtual:entry" } },
    plugins: [{ name: "entry", resolveId: (id) => (id === "virtual:entry" ? id : null), load: (id) => (id === "virtual:entry" ? 'import W from "@skmate/epg/src/guide.worker?worker&inline"; new W();' : null) }],
  });
  const text = /"([A-Za-z0-9+/=]{4000,})"/.exec(out.output[0].code)?.[1];
  return Buffer.from(text, "base64").toString("utf8");
}

/** The code on a thread like that of Chromium 53: Object without what came with 54. */
function start(code) {
  let ended = false;
  const outer = {
    onmessage: null, onerror: null, terminate() { ended = true; },
    postMessage: (m, transfer) => { const data = structuredClone(m, transfer ? { transfer } : undefined); setTimeout(() => self.onmessage?.({ data }), 0); },
  };
  const self = {
    onmessage: null, importScripts() {}, performance, setTimeout, clearTimeout, TextDecoder, TextEncoder, console,
    postMessage: (m) => { const data = structuredClone(m); setTimeout(() => { if (!ended) outer.onmessage?.({ data }); }, 0); },
  };
  self.self = self;
  vm.createContext(self);
  vm.runInContext("delete Object.entries; delete Object.values; delete Object.getOwnPropertyDescriptors; delete Object.fromEntries; delete Array.prototype.flat; delete Array.prototype.flatMap; delete String.prototype.padStart; delete Symbol.asyncIterator;", self);
  setTimeout(() => vm.runInContext(code, self), 0);
  return outer;
}

describe("the guide's worker on Chromium 53 and 56", () => {
  it("is written in what they read, and gives the guide the page's thread gives", async () => {
    const code = await built();
    expect(() => parse(code, { ecmaVersion: 2016 })).not.toThrow();

    const now = Date.UTC(2026, 11, 31, 12), stamp = (t) => new Date(t).toISOString().replace(/[-:T]/g, "").slice(0, 14);
    let xml = "<tv>";
    for (let i = 0; i < 40; i++) xml += `<channel id="g${i}"><display-name>Канал ${i}</display-name></channel>`;
    for (let i = 0; i < 40; i++) for (let h = -2; h < 9; h++) xml += `<programme channel="g${i}" start="${stamp(now + h * 36e5)}" stop="${stamp(now + (h + 1) * 36e5)}"><title>Передача ${h}</title><desc>О ней</desc></programme>`;
    const bytes = new TextEncoder().encode(`${xml}</tv>`);
    const order = (rows) => ({
      sources: [{ id: "a", name: "A", url: "http://g/a.xml" }], channels: Array.from({ length: 60 }, (_, i) => ({ id: `c${i}`, name: `Канал ${i} HD`, url: "", group: "" })), now,
      open: async () => new Response(bytes), sink: { add: (id, p) => { rows.push([id, p.start, p.stop, p.title, p.desc]); }, full: false, flush: async () => undefined },
    });
    const there = [], here = [];
    const a = await syncGuidesOn(start(code), order(there)), b = await syncGuides(order(here));
    expect(here.length).toBeGreaterThan(300);
    expect(there).toEqual(here);
    expect(Array.from(a.data.links)).toEqual(Array.from(b.data.links));
  }, 60_000);
});
