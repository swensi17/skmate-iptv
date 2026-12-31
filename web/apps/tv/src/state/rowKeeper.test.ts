import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AIR, createRowKeeper, REST_MS } from "./rowKeeper";

const HIGH = 400, WINDOW = 1000;

/** Forty rows of one height on a page; [to] scrolls and makes what comes near, as the library does. */
function library(keep: number) {
  let held = false, takes = 0;
  const page = { scrollTop: 0, getBoundingClientRect: () => ({ top: 0, bottom: WINDOW }) } as unknown as HTMLElement;
  const keeper = createRowKeeper(() => keep, () => held), made = new Set<number>(), times: number[] = Array.from({ length: 40 }, () => 0);
  const rows = Array.from({ length: 40 }, (_, i) => ({ getBoundingClientRect: () => ({ top: i * HIGH - page.scrollTop, bottom: (i + 1) * HIGH - page.scrollTop }) }) as unknown as HTMLElement);
  const to = (row: number) => {
    page.scrollTop = row * HIGH;
    rows.forEach((el, i) => { const r = el.getBoundingClientRect(); if (made.has(i) || r.bottom < -700 || r.top > WINDOW + 700) return; made.add(i); times[i]!++; keeper.add(el, page, () => { takes++; made.delete(i); return true; }); });
  };
  return { to, made, times, taken: () => takes, hold: (v: boolean) => { held = v; } };
}
/** From row [a] to row [b], a step each 100 ms, as a held arrow goes. */
const run = (x: ReturnType<typeof library>, a: number, b: number) => { x.hold(true); for (let i = a; i !== b; i += Math.sign(b - a)) { x.to(i); vi.advanceTimersByTime(100); } x.to(b); x.hold(false); };
const rest = () => vi.advanceTimersByTime(REST_MS * 3 + 4000);

describe("the rows of the library that are kept made", () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.useRealTimers(); });

  it("are not made again on the way back", () => {
    const x = library(24);
    run(x, 0, 16); rest(); run(x, 16, 0); rest(); run(x, 0, 16);
    expect(Math.max(...x.times)).toBe(1);
  });
  it("go only once the page stands: never under a held arrow, nor between two presses", () => {
    const x = library(8);
    run(x, 0, 30);
    expect(x.taken()).toBe(0);
    for (let i = 29; i > 20; i--) { x.to(i); vi.advanceTimersByTime(400); }
    expect(x.taken()).toBe(0);
    rest();
    expect(x.made.size).toBeLessThanOrEqual(13);
  });
  it("next to the window always stay, the furthest go first", () => {
    const x = library(4);
    run(x, 0, 20); rest();
    const off = (i: number) => Math.max(20 * HIGH - (i + 1) * HIGH, i * HIGH - 20 * HIGH - WINDOW);
    for (let i = 0; i < 40; i++) if (x.made.has(i)) expect(off(i)).toBeLessThanOrEqual(AIR);
    x.made.forEach((i) => expect(i).toBeGreaterThan(10));
    const y = library(16);
    run(y, 0, 20); rest();
    expect(Math.min(...y.made)).toBe(Math.max(...y.made) - 15);
  });
  it("do not grow in number from round to round", () => {
    const x = library(12), size: number[] = [];
    for (let k = 0; k < 4; k++) { run(x, 0, 37); rest(); run(x, 37, 0); rest(); size.push(x.made.size); }
    expect(Math.max(...size)).toBeLessThanOrEqual(12);
  });
  it("a row that is gone by itself is forgotten", () => {
    const keeper = createRowKeeper(() => 0, () => false), page = { scrollTop: 0, getBoundingClientRect: () => ({ top: 0, bottom: WINDOW }) } as unknown as HTMLElement, free = vi.fn(() => true);
    keeper.add({ getBoundingClientRect: () => ({ top: 9000, bottom: 9400 }) } as unknown as HTMLElement, page, free)();
    rest();
    expect(free).not.toHaveBeenCalled();
  });
});
