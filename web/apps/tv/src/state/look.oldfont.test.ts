import { describe, expect, it } from "vitest";
import { timesPx } from "./look";

describe("font sizes of the light build (Tizen 2.4, no var())", () => {
  it("scales a plain size and the size inside a font shorthand", () => {
    expect(timesPx("20px", 1.3)).toBe("26px");
    expect(timesPx("600 20px/1.2 Jakarta, sans-serif", 1.25)).toBe("600 25px/1.2 Jakarta, sans-serif");
  });
});
