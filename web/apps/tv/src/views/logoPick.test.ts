import { describe, expect, it } from "vitest";
import { pickLogo } from "./logoPick";

describe("the logo a row tries", () => {
  it("is the playlist's own, then the guide's when the own one did not load", () => {
    expect(pickLogo("http://a/own.png", "http://b/guide.png", [])).toBe("http://a/own.png");
    expect(pickLogo("http://a/own.png", "http://b/guide.png", ["http://a/own.png"])).toBe("http://b/guide.png");
    expect(pickLogo(undefined, "http://b/guide.png", [])).toBe("http://b/guide.png");
  });
  it("stays on a failed one when every logo failed, so the badge shows", () => {
    expect(pickLogo("o", "g", ["o", "g"])).toBe("o");
    expect(pickLogo("o", undefined, ["o"])).toBe("o");
    expect(pickLogo(undefined, undefined, [])).toBeUndefined();
  });
});
