import { describe, expect, it } from "vitest";
import { zapSettle } from "./usePlayback";

describe("zapSettle", () => {
  it("opens a channel after a rest at once, and waits within a zapping run", () => {
    expect(zapSettle(5000, false)).toBe(0);
    expect(zapSettle(5000, true)).toBe(0);
    expect(zapSettle(300, false)).toBe(250);
    expect(zapSettle(900, false)).toBe(0);
  });
  it("waits longer on Samsung", () => {
    expect(zapSettle(300, true)).toBe(500);
    expect(zapSettle(900, true)).toBe(500);
  });
});
