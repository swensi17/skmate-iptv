import { describe, expect, it } from "vitest";
import { rowNeed, textFit, textScale } from "./rowFit";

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
});
