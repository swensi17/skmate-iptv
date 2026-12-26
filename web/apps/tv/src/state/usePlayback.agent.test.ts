import { describe, expect, it } from "vitest";
import { pageInWindow, withAgent } from "./usePlayback";

describe("the User-Agent chosen in the settings", () => {
  it("goes where the playlist names none, and the playlist's wins", () => {
    expect(withAgent(undefined, "VLC")).toEqual({ "User-Agent": "VLC" });
    expect(withAgent({ Referer: "r" }, "VLC")).toEqual({ Referer: "r", "User-Agent": "VLC" });
    expect(withAgent({ "user-agent": "Own" }, "VLC")).toEqual({ "user-agent": "Own" });
    expect(withAgent(undefined, "")).toBeUndefined();
  });
});

describe("a small window with Samsung's own player chosen (#5312)", () => {
  const here = (o: Partial<Parameters<typeof pageInWindow>[0]>, headers?: Record<string, string>, tv: Parameters<typeof pageInWindow>[2] = "tizen") => pageInWindow({ small: true, engine: "avplay", ...o }, headers, tv);
  it("is left to the page's players, the whole screen is not", () => {
    expect(here({})).toBe(true);
    expect(here({ small: false })).toBe(false);
  });
  it("another choice and another TV stay as they are", () => {
    for (const engine of ["auto", "native", "hls", "mpegts"] as const) expect(here({ engine })).toBe(false);
    expect(here({}, undefined, "webos")).toBe(false);
  });
  it("a stream that asks for a User-Agent keeps the one player that sends it", () => {
    expect(here({}, { "User-Agent": "VLC" })).toBe(false);
    expect(here({ userAgent: "VLC" })).toBe(false);
  });
});
