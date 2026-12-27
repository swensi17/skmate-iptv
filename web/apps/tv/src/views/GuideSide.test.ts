import { describe, expect, it } from "vitest";
import { wholeList } from "./GuideSide";

describe("the programme column", () => {
  it("is an odd number of whole rows, with room for the first and the last one to stand in the middle", () => {
    expect(wholeList(830, 92)).toEqual({ height: 9 * 92, pad: 4 * 92 });
    expect(wholeList(800, 92)).toEqual({ height: 7 * 92, pad: 3 * 92 });
    expect(wholeList(276, 92)).toEqual({ height: 276, pad: 92 });
  });
  it("is left as it is when it is not laid out yet or too low", () => {
    expect(wholeList(0, 92)).toBeNull();
    expect(wholeList(800, 0)).toBeNull();
    expect(wholeList(200, 92)).toBeNull();
  });
});
