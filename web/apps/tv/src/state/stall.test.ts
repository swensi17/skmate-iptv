import { describe, expect, it } from "vitest";
import { stallWait } from "./stall";

describe("a frozen picture", () => {
  it("is opened again every time, each time after a longer wait, up to a minute", () => {
    expect([0, 1, 2, 3, 50].map(stallWait)).toEqual([15_000, 30_000, 60_000, 60_000, 60_000]);
  });
});
