import { describe, expect, it } from "vitest";
import { openTimes } from "./usePlayback";

describe("the journal's line of a slow channel (#4331)", () => {
  it("says the wait and each player's share", () => {
    expect(openTimes(1000, [{ id: "native", at: 1500 }, { id: "hlsjs", at: 5500 }], 6200)).toBe("5.2s: waited 0.5, native 4.0, hlsjs 0.7");
  });
  it("no wait worth naming", () => {
    expect(openTimes(1000, [{ id: "native", at: 1003 }], 4500)).toBe("3.5s: native 3.5");
  });
});
