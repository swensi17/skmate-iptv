import { afterEach, describe, expect, it, vi } from "vitest";
import { gzipSync } from "fflate";
import type { Channel } from "@skmate/core";
import { GuideData, serveGuideWorker, syncGuides, syncGuidesOn, WorkerLost, type GuideSink, type Port, type Programme, type SyncOptions, type WorkerLike } from "./index";

/** A worker in the same thread: messages are copied and arrive later, as from a real one. */
function fakeWorker(serve: (p: Port) => void = serveGuideWorker): WorkerLike & { ended: boolean } {
  const inner: Port = { onmessage: null, postMessage: (m) => { const c = structuredClone(m); setTimeout(() => { if (!outer.ended) outer.onmessage?.({ data: c }); }, 0); } };
  const outer: WorkerLike & { ended: boolean } = {
    ended: false, onerror: null, onmessage: null, terminate() { this.ended = true; },
    postMessage: (m, transfer) => { const c = structuredClone(m, transfer ? { transfer } : undefined); setTimeout(() => inner.onmessage?.({ data: c }), 0); },
  };
  setTimeout(() => serve(inner), 0);
  return outer;
}

const now = Date.UTC(2026, 11, 22, 12);
const stamp = (t: number) => new Date(t).toISOString().replace(/[-:T]/g, "").slice(0, 14);
const channels = Array.from({ length: 60 }, (_, i): Channel => ({
  id: `c${i}`, name: `Канал ${i} HD`, url: `http://user:pass@s/${i}`, group: "", ...(i % 3 === 0 ? { tvgId: `g${i}` } : {}), ...(i % 5 === 0 ? { catchupDays: 3 } : {}),
}));
const guide = (from: number, to: number) => {
  let x = "<tv>";
  for (let i = from; i < to; i++) x += `<channel id="g${i}"><display-name>Канал ${i}</display-name><icon src="http://l/${i}.png"/></channel>`;
  for (let i = from; i < to; i++) for (let h = -80; h < 40; h++) x += `<programme channel="g${i}" start="${stamp(now + h * 3_600_000)}" stop="${stamp(now + (h + 1) * 3_600_000)}"><title>Передача ${h}</title><desc>О передаче ${h}</desc></programme>`;
  return new TextEncoder().encode(`${x}</tv>`);
};
const files: Record<string, Uint8Array> = { "http://g/a.xml.gz": gzipSync(guide(0, 35)), "http://g/b.xml": guide(30, 70) };
const sources = [{ id: "a", name: "A", url: "http://g/a.xml.gz" }, { id: "x", name: "X", url: "http://g/none" }, { id: "b", name: "B", url: "http://g/b.xml" }];

class Sink implements GuideSink {
  all: Array<[string, Programme]> = [];
  private since = 0;
  flushes = 0;
  add(id: string, p: Programme) { this.all.push([id, p]); this.since++; }
  get full() { return this.since >= 500; }
  async flush() { this.flushes++; this.since = 0; }
}

function order(sink: GuideSink, log: string[] = [], extra: Partial<SyncOptions> = {}): SyncOptions & { sink: GuideSink } {
  return {
    sources, channels, now, sink, aheadMs: 86_400_000, pastMs: 4 * 86_400_000, shortPastMs: 6 * 3_600_000, pastFor: (c) => (c.catchupDays ?? 0) * 86_400_000,
    open: async (url) => (files[url] ? new Response(files[url] as BodyInit) : new Response("", { status: 404 })),
    onProgress: (s, stage) => log.push(`${s.id} ${stage}`), onLinked: (d) => { log.push(`linked ${d.links.size}`); }, onSource: (d) => { log.push(`source ${d.links.size}`); }, ...extra,
  };
}

describe("the guide on a thread of its own", () => {
  afterEach(() => { vi.unstubAllGlobals(); vi.resetModules(); });

  it("lets the remote go first: what the worker sent waits until the keys rest", async () => {
    const heard: Array<() => void> = [];
    vi.stubGlobal("document", { addEventListener: (type: string, f: () => void) => { if (type === "keydown") heard.push(f); } });
    vi.resetModules();
    const own = await import("./index");
    let pressed = -Infinity, taken = 0, early = 0;
    const sink = new Sink(), add = sink.add.bind(sink);
    sink.add = (id, p) => { taken++; if (performance.now() - pressed < 190) early++; add(id, p); };
    const press = () => { pressed = performance.now(); for (const f of heard) f(); };
    const linked: number[] = [];
    const run = own.syncGuidesOn(fakeWorker(own.serveGuideWorker), order(sink, [], { onLinked: (d) => { linked.push(d.links.size); press(); } }));
    const keys = setInterval(press, 350);
    const { data } = await run;
    clearInterval(keys);
    expect(heard).toHaveLength(1);
    expect(taken).toBeGreaterThan(1000);
    expect(early).toBe(0);
    expect(linked[0]).toBeGreaterThan(0);
    expect(data.links.size).toBe(60);
  }, 30_000);

  it("passes a big playlist and its links in small parts, each link once", async () => {
    const many = Array.from({ length: 3000 }, (_, i): Channel => ({ id: `c${i}`, name: `Канал ${i}`, url: "", group: "", tvgId: `g${i}` }));
    const xml = `<tv>${many.map((_, i) => `<channel id="g${i}"><display-name>Канал ${i}</display-name><icon src="http://l/${i}.png"/></channel>`).join("")}${many.map((_, i) => `<programme channel="g${i}" start="${stamp(now)}" stop="${stamp(now + 3_600_000)}"><title>А</title></programme>`).join("")}</tv>`;
    const sizes: number[] = [];
    let links = 0;
    const deep = (v: unknown): number => (Array.isArray(v) ? v.length + v.reduce((a: number, x) => a + deep(x), 0) : v && typeof v === "object" && !(v instanceof Uint8Array) ? Object.values(v).reduce((a: number, x) => a + deep(x), 0) : 0);
    const worker = fakeWorker((p) => serveGuideWorker({
      postMessage: (m) => { sizes.push(deep(m)); const c = m as { fn?: string; arg?: { logos: boolean; flat: string[] } }; if (c.fn === "links" && !c.arg?.logos) links += (c.arg?.flat.length ?? 0) / 2; p.postMessage(m); },
      set onmessage(f: Port["onmessage"]) { p.onmessage = (e) => { sizes.push(deep(e.data)); f?.(e); }; },
    } as Port));
    const { data } = await syncGuidesOn(worker, order(new Sink(), [], { channels: many, sources: [{ id: "a", name: "A", url: "http://g/big" }], open: async () => new Response(xml) }));
    expect(data.links.size).toBe(3000);
    expect(data.logos.size).toBe(3000);
    expect(links).toBe(3000);
    expect(Math.max(...sizes)).toBeLessThanOrEqual(2000);
  }, 30_000);

  it("gives the page the same rows, links, logos and steps as reading it there", async () => {
    const a = new Sink(), b = new Sink(), la: string[] = [], lb: string[] = [];
    const here = await syncGuides(order(a, la));
    const worker = fakeWorker();
    const there = await syncGuidesOn(worker, order(b, lb));
    expect(a.all.length).toBeGreaterThan(1000);
    expect(b.all).toEqual(a.all);
    expect(Array.from(there.data.links)).toEqual(Array.from(here.data.links));
    expect(Array.from(there.data.logos)).toEqual(Array.from(here.data.logos));
    expect(there.outcomes).toEqual(here.outcomes);
    expect(lb).toEqual(la);
    expect(b.flushes).toBeGreaterThan(1);
    expect(worker.ended).toBe(true);
  });

  it("never hands a channel's address to the worker, and leaves out descriptions nobody stores", async () => {
    const seen: string[] = [];
    const sink = new Sink();
    const worker = fakeWorker((p) => serveGuideWorker({ postMessage: (m, t) => p.postMessage(m, t), set onmessage(f: Port["onmessage"]) { p.onmessage = (e) => { seen.push(JSON.stringify(e.data)); f?.(e); }; } } as Port));
    await syncGuidesOn(worker, order(sink), { from: now, until: now + 3_600_000 });
    expect(seen.join("")).not.toContain("user:pass");
    expect(sink.all.filter(([, p]) => p.desc).every(([, p]) => p.stop > now && p.start < now + 3_600_000)).toBe(true);
    expect(sink.all.some(([, p]) => p.desc)).toBe(true);
  });

  it("sends short descriptions where only those are kept", async () => {
    const long = "слово ".repeat(400);
    const xml = `<tv><channel id="g0"><display-name>Канал 0</display-name></channel><programme channel="g0" start="${stamp(now)}" stop="${stamp(now + 3_600_000)}"><title>А</title><desc>${long}</desc></programme><programme channel="g0" start="${stamp(now + 43_200_000)}" stop="${stamp(now + 46_800_000)}"><title>Б</title><desc>${long}</desc></programme></tv>`;
    for (const brief of [true, false]) {
      const sink = new Sink();
      const open = async () => new Response(xml);
      await syncGuidesOn(fakeWorker(), order(sink, [], { sources: [{ id: "a", name: "A", url: "http://g/long" }], open }), { from: now, until: now + 86_400_000, brief });
      // What is on is sent whole: the store keeps its beginning and the rest apart (#6137).
      expect(sink.all.map(([, p]) => p.desc?.length)).toEqual([long.trim().length, brief ? 160 : long.trim().length]);
    }
  });

  it("stops when another playlist is chosen, and passes on the store's own error", async () => {
    let gone = false;
    const sink = new Sink();
    await syncGuidesOn(fakeWorker(), order(sink, [], { isCancelled: () => gone, onLinked: () => { gone = true; } }));
    expect(sink.all.length).toBeLessThan(1000);
    const full = Object.assign(new Error("full"), { name: "QuotaExceededError" });
    const bad = new Sink();
    bad.flush = async () => { throw full; };
    await expect(syncGuidesOn(fakeWorker(), order(bad))).rejects.toBe(full);
  });

  it("adds nothing more once the worker has died in the middle of a batch", async () => {
    const sink = new Sink(), worker = fakeWorker(), add = sink.add.bind(sink);
    let after = 0, dead = false;
    sink.add = (id, p) => { if (dead) after++; add(id, p); if (sink.all.length === 60) { const till = performance.now() + 20; while (performance.now() < till); setTimeout(() => { dead = true; worker.onerror?.({ message: "gone" }); }, 0); } };
    await expect(syncGuidesOn(worker, order(sink))).rejects.toBeInstanceOf(WorkerLost);
    await new Promise((ok) => setTimeout(ok, 300));
    expect(after).toBe(0);
  });

  it("says that the worker was lost when it breaks", async () => {
    const worker = fakeWorker(() => undefined);
    const run = syncGuidesOn(worker, order(new Sink()));
    worker.onerror?.({ message: "refused" });
    await expect(run).rejects.toBeInstanceOf(WorkerLost);
    expect(new GuideData().links.size).toBe(0);
  });
});
