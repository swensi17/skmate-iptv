import { describe, expect, it } from "vitest";
import { lifeText } from "./CodeCard";

describe("lifeText", () => {
  it("says the time a code has left as m:ss, never below nought", () => {
    expect(lifeText(600)).toBe("10:00");
    expect(lifeText(581.7)).toBe("9:41");
    expect(lifeText(5)).toBe("0:05");
    expect(lifeText(-3)).toBe("0:00");
  });
});
