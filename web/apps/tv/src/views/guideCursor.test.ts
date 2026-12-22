import { describe, expect, it } from "vitest";
import { cursorRow } from "./guideCursor";

const H = 3_600_000;
const midnight = new Date(2026, 11, 22).getTime();
/** A programme an hour long, [n] hours from midnight on. */
const at = (n: number) => midnight + n * H;
const hours = (from: number, to: number) => Array.from({ length: to - from }, (_, k) => at(from + k));

describe("the programme's cursor over midnight", () => {
  it("▲ from the day's first programme stays on the last one of the day before while that day is read in", () => {
    const today = hours(-1, 24); // of yesterday only what was in memory
    const row = cursorRow(today, { i: 1, start: at(0) }) - 1;
    const cur = { i: row, start: today[row] as number };
    expect(cur.start).toBe(at(-1));
    for (const loaded of [hours(-1, 48), hours(-24, 48), hours(-48, 24)]) expect(loaded[cursorRow(loaded, cur)]).toBe(at(-1));
  });

  it("walks a week back one programme at a time, the window moving under it", () => {
    let cur = { i: 0, start: at(12) };
    for (let n = 11; n > -150; n--) {
      const day = Math.floor(n / 24) * 24;
      const before = hours(day, day + 48); // the day before is not there yet
      const window = before[0] === cur.start ? hours(day - 24, day + 48) : before;
      const row = cursorRow(window, cur) - (window.includes(cur.start) ? 1 : 0);
      cur = { i: row, start: window[Math.max(0, row)] as number };
      expect(cur.start).toBe(at(n));
    }
  });

  it("▼ over midnight, rows above dropping out of the window", () => {
    const cur = { i: 47, start: at(0) };
    expect(hours(-1, 40)[cursorRow(hours(-1, 40), cur)]).toBe(at(0));
  });

  it("a guide shifted while it is open: the programme on at that moment", () => {
    const shifted = hours(-24, 24).map((x) => x + 20 * 60_000);
    expect(shifted[cursorRow(shifted, { i: 3, start: at(5) })]).toBe(at(4) + 20 * 60_000);
  });

  it("no programme known yet: the row, inside the list", () => {
    expect(cursorRow(hours(0, 5), { i: 9, start: null })).toBe(4);
    expect(cursorRow([], { i: 3, start: null })).toBe(0);
    expect(cursorRow([], { i: 3, start: at(1) })).toBe(0);
  });
});
