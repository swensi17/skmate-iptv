import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";
import type { Programme } from "@skmate/epg";
import { archiveLines, hasLines, windowOf, withHours } from "./dayLines";
import { cursorRow } from "./guideCursor";

const H = 3_600_000;
const midnight = new Date(2026, 11, 22).getTime();
const p = (from: number, to: number, title = "x"): Programme => ({ start: midnight + from * H, stop: midnight + to * H, title });
const at = (l: Programme[]) => l.map((x) => [(x.start - midnight) / H, (x.stop - midnight) / H, x.title]);

describe("hasLines", () => {
  const c = { id: "a", name: "A", url: "http://h/a/index.m3u8", group: "" };
  it("a channel without a guide is walked into when it keeps an archive (#4747)", () => {
    expect(hasLines({ ...c, catchupDays: 3, catchupType: "shift" }, [])).toBe(true);
    expect(hasLines(c, [])).toBe(false);
    expect(hasLines(c, [p(0, 1)])).toBe(true);
  });
});

describe("withHours", () => {
  it("a day the guide has nothing for: its hours", () => {
    const l = withHours([], midnight, midnight + 24 * H, "rec");
    expect(l).toHaveLength(24);
    expect(at(l)[14]).toEqual([14, 15, "rec"]);
  });

  it("fills only the holes, from the programme before to the one after, with no gap and no overlap", () => {
    const l = withHours([p(1, 2.5), p(6.2, 8)], midnight, midnight + 10 * H, "rec");
    expect(at(l)).toEqual([[0, 1, "rec"], [1, 2.5, "x"], [2.5, 3, "rec"], [3, 4, "rec"], [4, 5, "rec"], [5, 6.2, "rec"], [6.2, 8, "x"], [8, 9, "rec"], [9, 10, "rec"]]);
    for (let i = 1; i < l.length; i++) expect(l[i]!.start).toBe(l[i - 1]!.stop);
  });

  it("a hole shorter than an hour stays, and nothing is added past the end asked for", () => {
    expect(at(withHours([p(0, 1), p(1.9, 5)], midnight, midnight + 4 * H, "rec"))).toEqual([[0, 1, "x"], [1.9, 5, "x"]]);
  });
});

describe("archiveLines", () => {
  const now = midnight + 20 * H + 5 * 60_000;
  const ch = { id: "1", name: "One", url: "http://tv.example/one/index.m3u8?token=t", group: "", catchupDays: 7, catchupType: "flussonic" };
  const yes = () => true;
  const span: [number, number] = [midnight - 72 * H, midnight - 48 * H];
  // The address of an archive is made against the clock: on another day these hours are out of its reach.
  beforeAll(() => { vi.useFakeTimers({ now }); });
  afterAll(() => { vi.useRealTimers(); });

  it("a day of the archive the guide has nothing for can be watched by the hour", () => {
    expect(archiveLines(ch, [p(0, 5)], ...span, now, yes, "rec")).toHaveLength(24);
  });

  it("nothing is made up while the guide is still being read, without an archive, or after now", () => {
    expect(archiveLines(ch, [], ...span, now, () => false, "rec")).toEqual([]);
    expect(archiveLines({ ...ch, catchupDays: 0 }, [], ...span, now, yes, "rec")).toEqual([]);
    const today = archiveLines(ch, [], midnight, midnight + 24 * H, now, yes, "rec");
    expect(today[today.length - 1]!.stop).toBe(now);
  });

  it("the hours known already stay while the day before is being read", () => {
    const from = midnight - 48 * H;
    const l = archiveLines(ch, [], from, midnight, now, (a) => a >= midnight - 24 * H, "rec");
    expect(l).toHaveLength(24);
    expect(l[0]!.start).toBe(midnight - 24 * H);
  });

  it("starts at the first full hour the archive still has", () => {
    const l = archiveLines(ch, [], midnight - 8 * 24 * H, midnight - 6 * 24 * H, now, yes, "rec");
    expect(at(l)[0]!.slice(0, 2)).toEqual([-7 * 24 + 21, -7 * 24 + 22]);
  });
});

describe("windowOf", () => {
  it("one programme per start: ▲ and ▼ pass a pair that starts together", () => {
    const l = windowOf([p(0, 1), p(1, 2, "a"), p(1, 2, "b"), p(2, 2, "none"), p(2, 3)], midnight, midnight + 5 * H);
    expect(at(l)).toEqual([[0, 1, "x"], [1, 2, "a"], [2, 3, "x"]]);
    const starts = l.map((x) => x.start);
    let cur = { i: 2, start: starts[2] as number };
    const seen = [];
    for (let n = 0; n < 2; n++) { const i = cursorRow(starts, cur) - 1; cur = { i, start: starts[i] as number }; seen.push(i); }
    expect(seen).toEqual([1, 0]);
  });
});
