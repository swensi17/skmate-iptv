import { describe, expect, it } from "vitest";
import { festiveSeason } from "./Festive";

describe("festiveSeason", () => {
  it("is on from 25 November to 14 January, off around it", () => {
    expect(festiveSeason(new Date(2026, 10, 24))).toBe(false);
    expect(festiveSeason(new Date(2026, 10, 25))).toBe(true);
    expect(festiveSeason(new Date(2026, 11, 31))).toBe(true);
    expect(festiveSeason(new Date(2027, 0, 14))).toBe(true);
    expect(festiveSeason(new Date(2027, 0, 15))).toBe(false);
    expect(festiveSeason(new Date(2027, 6, 1))).toBe(false);
  });
});
