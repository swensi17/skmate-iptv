import { describe, expect, it } from "vitest";
import { markScale, rowNeed, textFit, textScale, tileText } from "./rowFit";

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
  it("keeps the text of a tile inside the tile", () => {
    expect(tileText(184, 1, 100)).toBe(1);
    expect(tileText(184, 1, 140)).toBe(1.4);
    expect(22 + 94 * 0.6 + 43.3 * 0.6 * tileText(110, 0.6, 140)).toBeLessThanOrEqual(110);
  });
});
