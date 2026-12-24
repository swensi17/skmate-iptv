import { describe, expect, it } from "vitest";
import { infoClockPlace } from "./PlayerChrome";

const at = (place: number, clockCorner = 0, playerClock = false, infoClock = true) => infoClockPlace({ infoClock, infoClockPlace: place, playerClock, clockCorner });

describe("the clock and date beside the info (#4684)", () => {
  it("stands where it was put, right top for a value not known", () => {
    expect([0, 1, 2].map((p) => at(p))).toEqual([0, 1, 2]);
    expect([3, -1, NaN].map((p) => at(p))).toEqual([0, 0, 0]);
    expect(at(1, 0, false, false)).toBeNull();
  });
  it("gives way to the clock over the picture in the same top corner only", () => {
    expect([0, 1, 2, 3].map((c) => at(0, c, true))).toEqual([null, 0, 0, 0]);
    expect([0, 1, 2, 3].map((c) => at(1, c, true))).toEqual([1, null, 1, 1]);
    // At the bottom right it stands above the info, clear of the other one.
    expect([0, 1, 2, 3].map((c) => at(2, c, true))).toEqual([2, 2, 2, 2]);
  });
});
