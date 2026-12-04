import { describe, expect, it } from "vitest";
import { agentOf, AvPlayEngine, avTrackOption, defaultEngines } from "./index";

describe("AVPlay tracks (#822)", () => {
  it("reads the language from extra_info", () => {
    expect(avTrackOption({ index: 3, type: "AUDIO", extra_info: '{"fourCC":"AC3","language":"rus"}' }, 0, true)).toEqual({ id: 3, label: "rus", lang: "rus", selected: true });
    expect(avTrackOption({ index: 4, type: "AUDIO", extra_info: "{language: eng, bit_rate: 1}" }, 1, false).lang).toBe("eng");
    expect(avTrackOption({ index: 5, type: "AUDIO", extra_info: "" }, 2, false).label).toBe("3");
  });
  it("goes first when asked for, with the TV's decoder behind it; on Auto it is the last resort", () => {
    expect(defaultEngines({ preference: "avplay" }).map((e) => e.id)).toEqual(["avplay", "native"]);
    expect(defaultEngines().map((e) => e.id).pop()).toBe("avplay");
  });
});

describe("a User-Agent the playlist or the settings ask for", () => {
  it("is read from the headers in any case", () => {
    expect(agentOf({ "user-agent": " VLC/3 " })).toBe("VLC/3");
    expect(agentOf({ Referer: "http://x" })).toBeNull();
    expect(agentOf(undefined)).toBeNull();
  });

  it("sends the stream to Samsung's own player first, which alone can send it", () => {
    expect(defaultEngines({ agentFirst: true }).map((e) => e.id)).toEqual(["avplay", "native", "hlsjs", "mpegts"]);
  });

  it("is taken by Samsung's player only on a Tizen, and with no other header", () => {
    const g = globalThis as { window?: unknown };
    const before = g.window;
    g.window = { tizen: {} };
    try {
      expect(new AvPlayEngine().supports({ url: "http://x/a.m3u8", headers: { "User-Agent": "VLC" } })).toBe(true);
      expect(new AvPlayEngine().supports({ url: "http://x/a.m3u8", headers: { "User-Agent": "VLC", Referer: "http://x" } })).toBe(false);
    } finally {
      g.window = before;
    }
    expect(new AvPlayEngine().supports({ url: "http://x/a.m3u8", headers: { "User-Agent": "VLC" } })).toBe(false);
  });
});
