import { describe, expect, it } from "vitest";
import { seenRows } from "./seenRows";

describe("the rows of a long grid", () => {
  it("cover the window with some to spare", () => {
    for (const at of [0, 333, 5000, 99_000]) {
      const { from, to } = seenRows(at, 900, 300, 400);
      expect(from * 300).toBeLessThanOrEqual(Math.max(0, at - 300));
      expect(to * 300).toBeGreaterThanOrEqual(Math.min(400 * 300, at + 900 + 300));
      expect(to - from).toBeLessThan(24);
    }
  });
  it("stay within a short list and past its end", () => {
    expect(seenRows(0, 900, 300, 2)).toEqual({ from: 0, to: 2, all: 2 });
    expect(seenRows(50_000, 900, 300, 10).to).toBe(10);
    expect(seenRows(0, 900, 300, 0)).toEqual({ from: 0, to: 0, all: 0 });
  });
});
