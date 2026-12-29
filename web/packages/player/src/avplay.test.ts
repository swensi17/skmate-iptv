import { describe, expect, it } from "vitest";
import { agentOf, avFacts, AvPlayEngine, avTrackOption, defaultEngines } from "./index";

describe("AVPlay tracks (#822)", () => {
  it("reads the language from extra_info", () => {
    expect(avTrackOption({ index: 3, type: "AUDIO", extra_info: '{"fourCC":"AC3","language":"rus"}' }, 0, true)).toEqual({ id: 3, label: "", lang: "rus", selected: true, codec: "AC3" });
    expect(avTrackOption({ index: 4, type: "AUDIO", extra_info: "{language: eng, bit_rate: 1}" }, 1, false).lang).toBe("eng");
    // The language is told by its name, not by the code in the place of a name (#6017).
    expect(avTrackOption({ index: 4, type: "AUDIO", extra_info: '{"language":"und"}' }, 1, false)).toEqual({ id: 4, label: "2", lang: "", selected: false });
    expect(avTrackOption({ index: 5, type: "AUDIO", extra_info: "" }, 2, false).label).toBe("3");
  });
  it("goes first when asked for, with the TV's decoder behind it; on Auto it is the last resort", () => {
    expect(defaultEngines({ preference: "avplay" }).map((e) => e.id)).toEqual(["avplay", "native", "hlsjs", "mpegts"]);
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

describe("the hidden video speaks for Samsung's player (#2711)", () => {
  it("pauses, plays, tells the place and seeks through it, and lets go on stop", async () => {
    const g = globalThis as { window?: unknown; document?: unknown };
    const before = [g.window, g.document];
    let state = "IDLE"; let at = 0; const seeks: number[] = [];
    const av = {
      open() { state = "READY"; }, close() { state = "NONE"; }, stop() { state = "IDLE"; },
      play() { state = "PLAYING"; }, pause() { state = "PAUSED"; },
      prepareAsync(ok: () => void) { ok(); },
      seekTo(ms: number) { seeks.push(ms); at = ms; },
      getCurrentTime: () => at, getDuration: () => 3_600_000, getState: () => state,
      setListener() {}, setDisplayRect() {}, setDisplayMethod() {}, getTotalTrackInfo: () => [],
      setSelectTrack() {},
    };
    const events: string[] = [];
    const host = { insertBefore() {} };
    const video = { parentElement: host, style: {} as Record<string, string>, getBoundingClientRect: () => ({ left: 0, top: 0, width: 1920, height: 1080 }),
      dispatchEvent: (e: { type: string }) => { events.push(e.type); return true; } } as unknown as HTMLVideoElement;
    g.window = { webapis: { avplay: av }, tizen: {}, innerWidth: 1920 };
    g.document = { createElement: () => ({ setAttribute() {}, style: {}, parentElement: null }) };
    const getComputed = (globalThis as { getComputedStyle?: unknown }).getComputedStyle;
    (globalThis as { getComputedStyle?: unknown }).getComputedStyle = () => ({ objectFit: "contain" });
    try {
      const e = new AvPlayEngine();
      await e.start(video, { url: "http://x/arch.ts" });
      at = 125_000;
      expect(video.currentTime).toBe(125);
      expect(video.duration).toBe(3600);
      expect(video.paused).toBe(false);
      video.pause();
      expect(state).toBe("PAUSED");
      expect(video.paused).toBe(true);
      void video.play();
      expect(state).toBe("PLAYING");
      video.currentTime = 30;
      expect(seeks).toContain(30_000);
      expect(events).toEqual(["loadedmetadata", "playing", "pause", "play"]);
      e.stop();
      expect(Object.prototype.hasOwnProperty.call(video, "currentTime")).toBe(false);
      expect(Object.prototype.hasOwnProperty.call(video, "pause")).toBe(false);
    } finally {
      [g.window, g.document] = before;
      (globalThis as { getComputedStyle?: unknown }).getComputedStyle = getComputed;
    }
  });
});

describe("a channel left while Samsung's player was still opening it", () => {
  it("opens nothing, and plays nothing when the old prepare answers late", async () => {
    const g = globalThis as { window?: unknown; document?: unknown };
    const before = [g.window, g.document];
    const calls: string[] = [];
    let ready: () => void = () => undefined;
    const av = {
      open(u: string) { calls.push(`open ${u}`); }, close() {}, stop() {}, play() { calls.push("play"); },
      prepareAsync(ok: () => void) { ready = ok; }, setListener() {}, setDisplayRect() {}, setDisplayMethod() {},
    };
    const host = { insertBefore() { calls.push("object"); } };
    const video = { parentElement: host, style: {} as Record<string, string>, getBoundingClientRect: () => ({ left: 0, top: 0, width: 1, height: 1 }) } as unknown as HTMLVideoElement;
    g.window = { webapis: { avplay: av }, tizen: {}, innerWidth: 1920 };
    g.document = { createElement: () => ({ setAttribute() {}, style: {}, parentElement: null }) };
    try {
      const gone = new AvPlayEngine();
      const first = gone.start(video, { url: "http://x/a.ts" });
      gone.stop(); // left before the TV's player had even loaded
      await expect(first).rejects.toThrow();
      expect(calls).toEqual([]);

      const late = new AvPlayEngine();
      const second = late.start(video, { url: "http://x/b.ts" });
      await Promise.resolve(); await Promise.resolve();
      expect(calls).toContain("open http://x/b.ts");
      late.stop(); // left while preparing
      ready();
      await expect(second).rejects.toThrow();
      expect(calls).not.toContain("play");
    } finally {
      [g.window, g.document] = before as [unknown, unknown];
    }
  });
});

describe("what Samsung's player tells of the stream (#5843)", () => {
  it("the codec, the lines, the sound's channels and the rate", () => {
    expect(avFacts([
      { index: 0, type: "VIDEO", extra_info: '{"fourCC":"HEVC","Width":"3840","Height":"2160","Bit_rate":"16000000"}' },
      { index: 1, type: "AUDIO", extra_info: '{"fourCC":"AC3","language":"rus","channels":"6","bit_rate":"384000"}' },
    ])).toEqual({ codec: "HEVC", height: 2160, channels: 6, kbps: 16000 });
  });
  it("nothing is made up where the TV says nothing", () => {
    expect(avFacts([{ index: 0, type: "VIDEO", extra_info: '{"Width":"0","Height":"0"}' }])).toBeNull();
    expect(avFacts(undefined)).toBeNull();
    expect(avFacts([{ index: 0, type: "VIDEO", extra_info: "{fourCC: H264, Height: 576, Bit_rate: 0}" }])).toEqual({ codec: "H264", height: 576, channels: null, kbps: null });
  });
});
