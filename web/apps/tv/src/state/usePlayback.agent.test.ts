import { describe, expect, it } from "vitest";
import { withAgent } from "./usePlayback";

describe("the User-Agent chosen in the settings", () => {
  it("goes where the playlist names none, and the playlist's wins", () => {
    expect(withAgent(undefined, "VLC")).toEqual({ "User-Agent": "VLC" });
    expect(withAgent({ Referer: "r" }, "VLC")).toEqual({ Referer: "r", "User-Agent": "VLC" });
    expect(withAgent({ "user-agent": "Own" }, "VLC")).toEqual({ "user-agent": "Own" });
    expect(withAgent(undefined, "")).toBeUndefined();
  });
});
