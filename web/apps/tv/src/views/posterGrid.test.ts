import { describe, expect, it } from "vitest";
import { posterGrid, wholeRows } from "./posterGrid";

describe("the posters on a phone and a tablet", () => {
  it("three to a row upright, more on a wide screen, never wider than the screen", () => {
    expect(posterGrid(366, 1.08).perRow).toBe(3);
    expect(posterGrid(744, 1.08).perRow).toBe(6);
    expect(posterGrid(300, 1.08).perRow).toBe(2);
    expect(posterGrid(2000, 1.08).perRow).toBe(8);
  });
  it("a poster keeps 2:3 and larger text makes the row taller, not the poster", () => {
    const a = posterGrid(366, 1.08), b = posterGrid(366, 1.5);
    expect(a.posterH).toBe(173);
    expect(b.posterH).toBe(a.posterH);
    expect(b.rowH).toBeGreaterThan(a.rowH);
  });
});

describe("wholeRows", () => {
  it("only whole rows stand in the list, whatever its height", () => {
    for (const h of [330, 500, 768, 1100]) for (const row of [232, 254, 320]) { const r = wholeRows(row, h); expect(h - Math.floor(h / r) * r).toBeLessThan(Math.floor(h / r) + 1); expect(r).toBeGreaterThanOrEqual(row); }
    expect(wholeRows(400, 300)).toBe(400);
  });
});
