import { afterEach, describe, expect, it } from "vitest";
import { bubbleAt, bubbleFrom, bubbleSeen, bubbleShift } from "./lookBubble";
import { looksFor } from "./guideLook";

const wide = looksFor(false), narrow = looksFor(true);
afterEach(() => bubbleSeen(null));

describe("the bubble of the looks' switch", () => {
  it("is under the remote, and on the look in use without it", () => {
    expect(bubbleAt(wide, "list", null)).toBe(1);
    expect(bubbleAt(wide, "list", "grid")).toBe(3);
    expect(bubbleAt(narrow, "grid", null)).toBe(2);
  });
  it("stays inside when the look in use is not offered here", () => {
    expect(bubbleAt(narrow, "columns", null)).toBe(0);
    expect(bubbleAt(narrow, "list", "columns")).toBe(1);
  });
  it("starts on the next screen from where it was seen", () => {
    expect(bubbleFrom(wide, "grid")).toBe("grid");
    bubbleSeen("list");
    expect(bubbleFrom(wide, "grid")).toBe("list");
    bubbleSeen("columns");
    expect(bubbleFrom(narrow, "grid")).toBe("grid");
  });
  it("goes the other way from right to left", () => {
    expect(bubbleShift(2, false)).toBe("translateX(200%)");
    expect(bubbleShift(2, true)).toBe("translateX(-200%)");
    expect(bubbleShift(0, true)).toBe("translateX(0%)");
  });
});
