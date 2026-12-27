import { describe, expect, it } from "vitest";
import { wholeList } from "./GuideSide";

describe("the programme column", () => {
  it("is a whole number of rows that fill it, with nothing cut and nothing empty", () => {
    for (const [room, row] of [[830, 92], [800, 92], [871, 92], [276, 92], [700, 118]] as const) {
      const w = wholeList(room, row)!;
      expect(w.row).toBeGreaterThanOrEqual(row);
      expect(w.height % w.row).toBe(0);
      expect(w.height).toBeLessThanOrEqual(room);
      expect(room - w.height).toBeLessThanOrEqual(12);
    }
  });
  it("is left as it is when it is not laid out yet or too low", () => {
    expect(wholeList(0, 92)).toBeNull();
    expect(wholeList(800, 0)).toBeNull();
    expect(wholeList(200, 92)).toBeNull();
  });
});
