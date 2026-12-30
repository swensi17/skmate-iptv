import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { installObservers, nearBy } from "./observers";

type Told = { isIntersecting: boolean }[];
const rect = (top: number, height = 300) => ({ top, height, bottom: top + height, left: 0, right: 100, width: 100 });

/** An engine of 2016-2017: [entry] is what its IntersectionObserverEntry knows, none for one without observers at all. */
function engine(entry?: object) {
  const on: Record<string, (() => void)[]> = {};
  const add = (t: string, f: () => void) => { (on[t] ??= []).push(f); };
  const drop = (t: string, f: () => void) => { on[t] = (on[t] ?? []).filter((x) => x !== f); };
  const w = { document: { addEventListener: add, removeEventListener: drop }, addEventListener: add, removeEventListener: drop, innerHeight: 1000, setTimeout, clearTimeout,
    ...(entry ? { IntersectionObserver: class Own {}, IntersectionObserverEntry: { prototype: entry } } : {}) };
  installObservers(w as unknown as Window);
  return { w: w as unknown as { IntersectionObserver: new (f: (e: Told) => void, o?: object) => { observe(e: object): void; disconnect(): void }; ResizeObserver: new (f: () => void) => { observe(e: object): void } }, fire: (t: string) => on[t]?.forEach((f) => f()), on };
}

beforeEach(() => { vi.useFakeTimers(); });
afterEach(() => { vi.useRealTimers(); });

describe("observers for an old engine", () => {
  it("tells of a row once it comes near the window by a scroll", () => {
    const { w, fire, on } = engine();
    const told: boolean[] = [], root = { getBoundingClientRect: () => rect(0, 900) };
    let top = 3000;
    const seen = new w.IntersectionObserver((e) => { told.push(...e.map((x) => x.isIntersecting)); }, { root, rootMargin: "700px 0px" });
    seen.observe({ getBoundingClientRect: () => rect(top) });
    vi.advanceTimersByTime(200);
    expect(told).toEqual([]);
    top = 1500; fire("scroll"); vi.advanceTimersByTime(200);
    expect(told).toEqual([true]);
    seen.disconnect();
    expect(on.scroll).toEqual([]);
  });
  it("stands in also where the entry does not say isIntersecting (Chromium 51-57), and leaves a newer engine alone", () => {
    expect(engine({}).w.IntersectionObserver.name).not.toBe("Own");
    expect(engine({ isIntersecting: true }).w.IntersectionObserver.name).toBe("Own");
  });
  it("measures a page at once and with the window", () => {
    const { w, fire } = engine(), told = vi.fn();
    new w.ResizeObserver(told).observe({});
    vi.advanceTimersByTime(1); fire("resize"); vi.advanceTimersByTime(1);
    expect(told).toHaveBeenCalledTimes(2);
  });
  it("a box that is not laid out is not near", () => {
    expect(nearBy({ ...rect(0, 0), width: 0 }, { top: 0, bottom: 900 }, 0)).toBe(false);
  });
});
