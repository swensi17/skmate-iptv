import { describe, expect, it } from "vitest";
import { markScale, rowNeed, rowZoom, textFit, textScale, tileText } from "./rowFit";

describe("channel row height", () => {
  it("keeps the usual 92 at the usual text size", () => {
    expect(rowNeed(textScale(100))).toBeLessThanOrEqual(92);
  });
  it("grows for the largest text", () => {
    expect(rowNeed(textScale(140))).toBeGreaterThan(100);
  });
  it("shrinks the text of a row that may not grow", () => {
    const k = textScale(140);
    expect(rowNeed(k * textFit(80, k))).toBeLessThanOrEqual(80);
  });
  it("keeps the number and the tag of a short row near its name", () => {
    expect(markScale(textScale(100), 0.75, 0.75)).toBe(textScale(100));
    expect(markScale(textScale(140), textFit(69, textScale(140)), 0.75)).toBeLessThan(1.2);
  });
  it("draws a counted row smaller as a whole, the name alone where two lines have no room (#5976)", () => {
    for (const rows of [5, 7, 10, 15, 20]) for (const size of [60, 100, 140]) {
      const pitch = Math.floor(881 / rows), k = textScale(size), { zoom, tight } = rowZoom(pitch, k);
      expect(zoom * (tight ? 26 * 1.3 * k : rowNeed(k)), `${rows} rows at ${size} %`).toBeLessThanOrEqual(pitch);
      expect(tight).toBe(rows >= 15);
    }
    expect(rowZoom(97, textScale(100)).zoom).toBeCloseTo(1.05, 1);
  });
  it("keeps the text of a tile inside the tile", () => {
    expect(tileText(184, 1, 100)).toBe(1);
    expect(tileText(184, 1, 140)).toBe(1.4);
    expect(22 + 94 * 0.6 + 43.3 * 0.6 * tileText(110, 0.6, 140)).toBeLessThanOrEqual(110);
  });
});
