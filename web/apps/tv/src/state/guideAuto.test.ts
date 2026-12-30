import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Channel } from "@skmate/core";
import type { Settings } from "./settings";
import { testDocument, type TestNode } from "../testDom";

/** Settings › guide update, on the hook itself: the clock, the timers, the page hidden and the servers are the test's. */
const HOUR = 3_600_000, MIN = 60_000;
const NOW = Date.UTC(2026, 11, 28, 12);
const stamp = (ms: number) => `${new Date(ms).toISOString().replace(/[-:T]/g, "").slice(0, 14)} +0000`;
const guideOf = (ids: string[]) => `<?xml version="1.0"?><tv>${ids.map((id) => `<channel id="${id}"><display-name>${id}</display-name></channel>`).join("")}${ids.map((id) =>
  Array.from({ length: 60 }, (_, i) => { const at = Date.now() + (i - 3) * HOUR; return `<programme channel="${id}" start="${stamp(at)}" stop="${stamp(at + HOUR)}"><title>P${i}</title></programme>`; }).join("")).join("")}</tv>`;
const channel = (id: string) => ({ id, name: id, tvgId: id, url: `http://x/${id}` }) as unknown as Channel;
const channels = ["one", "two", "three", "four"].map(channel);
const A = "http://a.example/guide.xml", B = "http://b.example/guide.xml";

describe("the guide renewed by itself (#5548)", () => {
  let root: TestNode;
  let asked: string[] = [];
  let answer: (url: string) => { status: number; ids?: string[] } | null;
  /** What the servers say of their file's date (null: nothing), and which of them were asked for it alone. */
  let dated: (url: string) => string | null;
  let heads: string[] = [];
  let list = channels;
  let page: { hidden: boolean; heard: Set<() => void> };
  let guide: { data: { updatedAt: number; linked: number }; sync: (byHand?: boolean) => Promise<void> };
  const settings = (epgEvery: number, urls = [A], more: object = {}) => ({ epgAuto: false, epgShared: false, epgEvery, epgSources: urls.map((url) => ({ id: url, name: url, url })), proxy: "", epgOffsetMin: 0, guideDays: 1, catchupPerPlaylist: {}, catchupTz: "auto", catchupOffsetMin: 0, ...more }) as unknown as Settings;

  beforeEach(() => {
    vi.resetModules();
    vi.useFakeTimers({ now: NOW });
    asked = [];
    heads = [];
    list = channels;
    dated = () => null;
    answer = () => ({ status: 200, ids: channels.map((c) => c.id) });
    page = { hidden: false, heard: new Set() };
    const kept = new Map<string, string>();
    vi.stubGlobal("document", Object.assign(testDocument(), {
      get hidden() { return page.hidden; },
      addEventListener: (n: string, f: () => void) => { if (n === "visibilitychange") page.heard.add(f); },
      removeEventListener: (_: string, f: () => void) => { page.heard.delete(f); },
    }));
    vi.stubGlobal("window", globalThis);
    vi.stubGlobal("addEventListener", () => undefined);
    vi.stubGlobal("removeEventListener", () => undefined);
    vi.stubGlobal("__APP_BUILD__", "test");
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); }, key: (i: number) => [...kept.keys()][i] ?? null, get length() { return kept.size; } });
    vi.stubGlobal("fetch", async (address: string, init?: { method?: string }) => {
      const url = decodeURIComponent(address.replace(/^.*__proxy\?url=/, ""));
      (init?.method === "HEAD" ? heads : asked).push(url);
      const a = answer(url);
      if (!a) throw new TypeError("Failed to fetch");
      const bytes = new TextEncoder().encode(a.ids ? guideOf(a.ids) : "");
      return { ok: a.status === 200, status: a.status, headers: { get: (n: string) => (n === "Last-Modified" ? dated(url) : null) }, body: null, arrayBuffer: async () => bytes.buffer };
    });
    root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
  });
  afterEach(() => { vi.doUnmock("@skmate/epg"); render(null, root as unknown as Element); vi.unstubAllGlobals(); vi.useRealTimers(); });

  const pass = async (ms: number) => { for (let left = ms; left > 0; left -= MIN) { await vi.advanceTimersByTimeAsync(Math.min(left, MIN)); } for (let i = 0; i < 40; i++) await vi.advanceTimersByTimeAsync(20); };
  const open = async (s: Settings) => {
    const { useGuide } = await import("./useGuide");
    const active = { id: "1", name: "A", url: "http://p.example/a" } as never, none: string[] = [];
    const Probe = () => { guide = useGuide(list, active, none, s) as never; return null; };
    render(h(Probe, null), root as unknown as Element);
    await pass(30_000);
  };
  /** A TV whose store lasts: the same one after each start. */
  const lasting = async () => {
    const { MemoryKv } = await import("@skmate/epg");
    const store = Object.assign(new MemoryKv(), { persistent: true });
    vi.doMock("@skmate/epg", async (real) => ({ ...(await real<typeof import("@skmate/epg")>()), openGuideKv: async () => store }));
    vi.resetModules();
  };
  /** Off for [ms] and on again: the app starts anew on a TV (App.tsx, watchWake), the clock has gone on. */
  const off = async (ms: number, s: Settings) => {
    render(null, root as unknown as Element);
    vi.resetModules();
    vi.setSystemTime(Date.now() + ms);
    await open(s);
  };
  /** Another input or the TV's menu for [ms]: the page is hidden, its timers stand. */
  const away = async (ms: number) => {
    page.hidden = true; page.heard.forEach((f) => f());
    vi.setSystemTime(Date.now() + ms);
    page.hidden = false; page.heard.forEach((f) => f());
    await pass(5_000);
  };

  it("comes every N hours while the app stays open", async () => {
    await open(settings(6));
    expect([asked.length, guide.data.linked]).toEqual([1, 4]);
    await pass(5 * HOUR);
    expect(asked).toHaveLength(1);
    await pass(HOUR + 11 * MIN);
    expect(asked).toHaveLength(2);
  });
  it("comes as soon as the page is shown again, when its time passed meanwhile", async () => {
    await open(settings(6));
    await away(5 * MIN);
    expect(asked).toHaveLength(1);
    await away(7 * HOUR);
    expect(asked).toHaveLength(2);
  });
  it("comes at each start, once", async () => {
    await open(settings(-1));
    expect(asked).toHaveLength(1);
    await off(9 * HOUR, settings(-1));
    expect(asked).toHaveLength(2);
    await pass(3 * HOUR);
    expect(asked).toHaveLength(2);
  });
  it("at each start: tried again when the server answered with an error", async () => {
    await open(settings(-1));
    answer = () => ({ status: 502 });
    await off(9 * HOUR, settings(-1));
    expect(asked).toHaveLength(2);
    answer = () => ({ status: 200, ids: channels.map((c) => c.id) });
    await pass(45 * MIN);
    expect(asked).toHaveLength(3);
    expect(Date.now() - guide.data.updatedAt).toBeLessThan(HOUR);
  });
  it("never by itself when that is what was chosen", async () => {
    await open(settings(0));
    await off(9 * HOUR, settings(0));
    await pass(3 * HOUR);
    expect(asked).toHaveLength(1);
  });
  it("comes from the other sources while one asked to be left alone", async () => {
    await open(settings(3, [A, B]));
    asked = [];
    answer = (url) => (url === A ? { status: 429 } : { status: 200, ids: channels.map((c) => c.id) });
    await pass(3 * HOUR + 11 * MIN);
    expect(asked).toEqual([A, B]);
    answer = (url) => (url === A ? { status: 429 } : { status: 200, ids: channels.map((c) => c.id) });
    for (let i = 0; i < 4; i++) await pass(3 * HOUR + 11 * MIN);
    expect(asked.filter((u) => u === B).length).toBeGreaterThanOrEqual(5);
  }, 20_000);
  it("downloads the lesser ones once, not again and again, until that source may be asked", async () => {
    await open(settings(3, [A, B]));
    asked = [];
    answer = (url) => (url === A ? { status: 429 } : { status: 200, ids: ["one"] });
    await pass(3 * HOUR + 11 * MIN + 50 * MIN);
    expect(asked).toEqual([A, B]);
    expect(guide.data.linked).toBe(4);
  });
  it("is not held up by a clock that ran ahead when a try failed", async () => {
    await open(settings(6));
    answer = () => ({ status: 502 });
    vi.setSystemTime(Date.now() + 400 * 24 * HOUR);
    await pass(11 * MIN);
    const tries = asked.length;
    expect(tries).toBeGreaterThan(1);
    answer = () => ({ status: 200, ids: channels.map((c) => c.id) });
    vi.setSystemTime(NOW + 8 * HOUR);
    await pass(21 * MIN);
    expect(asked.length).toBeGreaterThan(tries);
  });
  it("comes within seconds of a start without a network", async () => {
    await open(settings(-1));
    answer = () => null;
    await off(9 * HOUR, settings(-1));
    const tries = asked.length;
    answer = () => ({ status: 200, ids: channels.map((c) => c.id) });
    await pass(MIN);
    expect(asked.length).toBeGreaterThan(tries);
    expect(Date.now() - guide.data.updatedAt).toBeLessThan(2 * MIN);
  });
  it("is not downloaded at a start when the servers have the same files still", async () => {
    await lasting();
    dated = () => "Mon, 28 Dec 2026 03:00:00 GMT";
    answer = (url) => ({ status: 200, ids: url === A ? ["one"] : channels.map((c) => c.id) });
    await open(settings(-1, [A, B]));
    await off(9 * HOUR, settings(-1, [A, B]));
    expect([asked.length, heads.length]).toEqual([2, 2]);
    expect(guide.data.linked).toBe(4);
    dated = () => "Tue, 29 Dec 2026 03:00:00 GMT";
    await off(9 * HOUR, settings(-1, [A, B]));
    expect(asked.length).toBeGreaterThan(2);
  });
  it("is downloaded at a start when the server gives its file no date", async () => {
    await lasting();
    await open(settings(-1));
    await off(9 * HOUR, settings(-1));
    expect(heads).toEqual([]); // no date from the server: nothing to compare
    expect(asked).toHaveLength(2);
  });
  it("leaves the start to the channels: with a guide on screen a newer one comes later", async () => {
    await open(settings(-1));
    render(null, root as unknown as Element);
    vi.resetModules();
    vi.setSystemTime(Date.now() + 9 * HOUR);
    const { useGuide } = await import("./useGuide");
    const active = { id: "1", name: "A", url: "http://p.example/a" } as never, none: string[] = [], s = settings(-1);
    const Probe = () => { guide = useGuide(list, active, none, s) as never; return null; };
    render(h(Probe, null), root as unknown as Element);
    await vi.advanceTimersByTimeAsync(15_000);
    expect([asked.length, guide.data.linked]).toEqual([1, 4]);
    await vi.advanceTimersByTimeAsync(10_000);
    expect(asked).toHaveLength(2);
  });
  it("does not wait for the start to be over when all that is kept is in the past", async () => {
    await lasting();
    await open(settings(6));
    render(null, root as unknown as Element);
    vi.resetModules();
    vi.setSystemTime(Date.now() + 5 * 24 * HOUR);
    const { useGuide } = await import("./useGuide");
    const active = { id: "1", name: "A", url: "http://p.example/a" } as never, none: string[] = [], s = settings(6);
    const Probe = () => { guide = useGuide(list, active, none, s) as never; return null; };
    render(h(Probe, null), root as unknown as Element);
    await vi.advanceTimersByTimeAsync(3_000);
    expect([asked.length, guide.data.linked]).toEqual([2, 4]);
  });
  it("one of two turned off is not read, and turning it off downloads nothing", async () => {
    await lasting();
    answer = (url) => ({ status: 200, ids: url === A ? ["one"] : channels.map((c) => c.id) });
    await open(settings(12, [A, B]));
    expect(asked).toEqual([A, B]);
    await off(MIN, settings(12, [A, B], { epgOff: ["b.example/guide.xml"] }));
    expect(asked).toHaveLength(2);
    await off(13 * HOUR, settings(12, [A, B], { epgOff: ["b.example/guide.xml"] }));
    expect(asked.slice(2)).toEqual([A]);
  });
  it("keeps what it has, at the next starts too, when a source was down and the rest knew less", async () => {
    await lasting();
    answer = (url) => ({ status: 200, ids: url === A ? ["one"] : channels.map((c) => c.id) });
    await open(settings(-1, [A, B]));
    answer = (url) => (url === A ? { status: 200, ids: ["one"] } : { status: 502 });
    await off(9 * HOUR, settings(-1, [A, B]));
    expect([asked.length, guide.data.linked]).toEqual([4, 4]);
    await off(HOUR, settings(-1, [A, B]));
    expect(asked).toHaveLength(4);
    await off(3 * HOUR, settings(-1, [A, B]));
    expect(asked).toHaveLength(6);
  });
  it("films ask for no guide: the next source is read for channels alone", async () => {
    list = channels.concat({ id: "film", name: "A film", url: "http://x/f.mp4", media: "movie" } as unknown as Channel);
    await open(settings(12, [A, B]));
    expect(asked).toEqual([A]);
  });
});
