import { describe, expect, it } from "vitest";
import { holdRows, keepRowsWhole, shares, startOf, type Span } from "./wholeRows";

/** Rows of the heights the settings have: one line, two and three lines, a heading between. */
const heights = [92, 92, 120, 92, 40, 146, 92, 120, 174, 92, 40, 92, 92, 146, 92, 92];
const rows: Span[] = [];
heights.reduce((top, h) => { rows.push({ top, bottom: top + h }); return top + h; }, 12);
const starts = [0, ...rows.map((r) => r.top)];

describe("a list of rows of different heights (#5012, #5028)", () => {
  for (const view of [500, 640, 733]) {
    it(`begins with a whole row at every press, down and back up (${view})`, () => {
      let scroll = 0;
      const walk = (at: number) => {
        scroll = startOf(rows, at, scroll, view);
        expect(starts).toContain(scroll);
        expect((rows[at] as Span).top).toBeGreaterThanOrEqual(scroll);
        expect((rows[at] as Span).bottom).toBeLessThanOrEqual(scroll + view);
      };
      for (let i = 0; i < rows.length; i++) walk(i);
      for (let i = rows.length - 1; i >= 0; i--) walk(i);
      expect(scroll).toBe(0);
    });
  }
  it("shows the next row before it is reached", () => {
    let scroll = 0;
    for (let i = 0; i + 1 < rows.length; i++) { scroll = startOf(rows, i, scroll, 640); expect((rows[i + 1] as Span).bottom).toBeLessThanOrEqual(scroll + 640); }
  });
  it("stands still while the neighbours are in sight", () => {
    expect(startOf(rows, 2, 0, 640)).toBe(0);
    expect(startOf(rows, 3, (rows[1] as Span).top, 640)).toBe((rows[1] as Span).top);
  });
});

describe("the end of a list", () => {
  const of = (h: number[], fixed: number[] = []) => h.map((x, i) => ({ h: x, grows: !fixed.includes(i) }));
  /** The rows in sight at the very end, and what is empty over the first of them. */
  const gap = (h: number[], add: number[], room: number) => { let sum = 0; for (let i = h.length - 1; i >= 0 && sum + h[i]! + add[i]! <= room; i--) sum += h[i]! + add[i]!; return room - sum; };
  it("has no empty stripe, whatever the rows and the room", () => {
    for (const room of [620, 733, 902, 966]) for (const h of [Array(20).fill(80), Array(14).fill(92), heights]) {
      const add = shares(of(h, h === heights ? [4, 10] : []), room);
      expect(gap(h, add, room)).toBe(0);
      if (h === heights) { expect(add[4]).toBe(0); expect(add[10]).toBe(0); }
      expect(Math.max(...add) - Math.min(...add.filter((n) => n > 0))).toBeLessThanOrEqual(1); // none looks different
    }
  });
  it("leaves a list that is all in sight as it is", () => { expect(shares(of([80, 80, 80]), 500)).toEqual([0, 0, 0]); });
});

describe("a press on a row", () => {
  it("does not move the list under the finger, or the press would be lost", () => {
    const untouched = {} as HTMLElement;
    holdRows(true);
    expect(() => keepRowsWhole(untouched, untouched)).not.toThrow();
    holdRows(false);
    expect(() => keepRowsWhole(untouched, untouched)).toThrow();
  });
});
