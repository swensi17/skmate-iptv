import { describe, expect, it } from "vitest";
import { classifyFailure, LIBRARY_LOST, probeFailure, reasonForStatus, secureTwin } from "./diagnose";
import { chooseSound, type TrackOption } from "./tracks";
import { heardIn } from "./engines/hls";
import { codecName, nextFacts, ShownFps, standardFps } from "./facts";

describe("classifyFailure (PlayerErrors.classify)", () => {
  it("names the HTTP statuses the error screen explains", () => {
    expect(classifyFailure("hlsjs: error (manifestLoadError http error 404)")).toBe("http404");
    expect(classifyFailure("mpegts: error (NetworkError/HttpStatusCodeInvalid http error 403)")).toBe("http403");
    expect(classifyFailure("http error 509")).toBe("http509");
    expect(classifyFailure(`hlsjs: error (${LIBRARY_LOST})`)).toBe("library");
    expect(classifyFailure("status code: 429")).toBe("oneSession");
    expect(classifyFailure("response code 401")).toBe("http401");
  });
  it("says nothing for an engine's bare words", () => {
    expect(classifyFailure("native: error (4)")).toBeNull();
    expect(classifyFailure("hlsjs: error (bufferStalledError)")).toBeNull();
  });
  it("a server error means the provider cannot be reached", () => {
    expect(reasonForStatus(502)).toBe("network");
    expect(reasonForStatus(200)).toBeNull();
    expect(reasonForStatus(404)).toBe("http404");
  });
});

describe("probeFailure (LivePreviewEngine.probeWhy)", () => {
  it("takes the status from one request and drops the body", async () => {
    let cancelled = false;
    const r = await probeFailure("http://x/live.ts", async () => ({ status: 404, body: { cancel: async () => { cancelled = true; } } }));
    expect(r).toEqual({ reason: "http404", raw: "http error 404" });
    expect(cancelled).toBe(true);
  });
  it("an opaque answer (no CORS) names no reason; two failures mean no connection", async () => {
    const opaque = await probeFailure("http://x/a", async (_u, init) => { if (init?.mode === "cors") throw new TypeError("cors"); return { status: 0 }; });
    expect(opaque.reason).toBeNull();
    const down = await probeFailure("http://x/a", async () => { throw new TypeError("down"); });
    expect(down.reason).toBe("network");
  });
  it("no answer within the limit is a network failure", async () => {
    const r = await probeFailure("http://x/a", () => new Promise(() => undefined), 20);
    expect(r.reason).toBe("network");
  });
});

describe("audio kept by its name (2.5.2)", () => {
  const tracks: TrackOption[] = [
    { id: 0, label: "Track 1", lang: "", selected: true },
    { id: 1, label: "Track 2 - [English]", lang: "", selected: false },
  ];
  it("a track without a language is found by its name", () => {
    expect(chooseSound(tracks, { audioName: "Track 2 - [English]" }, "")?.id).toBe(1);
    expect(chooseSound(tracks, { audioName: "track 2 - [english]" }, "")?.id).toBe(1);
    expect(chooseSound(tracks, { audioName: "Track 1" }, "")).toBeNull(); // already playing
    expect(chooseSound(tracks.slice(0, 1), { audioName: "Track 1" }, "")).toBeNull();
  });
});

describe("stream facts (TvBoxStreamCorner 2.5.4)", () => {
  it("names codecs as people know them", () => {
    expect(codecName("avc1.64001f")).toBe("H.264");
    expect(codecName("hvc1.1.6.L93.B0")).toBe("H.265");
    expect(codecName("H264 - MPEG-4 AVC (part 10)")).toBe("H.264");
    expect(codecName("")).toBeNull();
  });
  it("shows only a frame rate television uses", () => {
    expect(standardFps(49.6)).toBe(50);
    expect(standardFps(29.97)).toBe(30);
    expect(standardFps(25)).toBe(25); // not 24, which it is near as well (#5545)
    expect(standardFps(23.976)).toBe(24);
    expect(standardFps(113)).toBeNull();
    expect(standardFps(null)).toBeNull();
  });
  it("measures the bitrate and frames from two looks, smoothed", () => {
    const a = nextFacts(null, null, { at: 0, frames: 100, bytes: 1_000_000 }, 1080, { codec: "avc1.64", channels: 2 });
    expect(a).toEqual({ height: 1080, fps: null, codec: "H.264", channels: 2, kbps: null });
    const b = nextFacts(a, { at: 0, frames: 100, bytes: 1_000_000 }, { at: 1000, frames: 125, bytes: 1_500_000 }, 1080, null, 25);
    expect(b.kbps).toBe(4000);
    expect(b.fps).toBe(25);
    expect(b.codec).toBe("H.264");
  });
  it("counts the frame rate as it is, over seconds, and past a burst or a stall", () => {
    for (const [fps, name] of [[23.976, 24], [24, 24], [25, 25], [29.97, 30], [50, 50], [59.94, 60]] as const) {
      const m = new ShownFps();
      let told: number | null = null;
      for (let i = 0; i <= 8; i++) { const at = 1000 + i * 1000 + (i % 3 === 1 ? 30 : 0); told = m.add(at, 1 + Math.floor(((at - 1000) * fps) / 1000)); if (i <= 4) expect(told).toBeNull(); }
      expect(told).toBe(name);
    }
    const m = new ShownFps();
    m.add(1000, 0); m.add(2000, 90);
    for (let i = 1; i <= 3; i++) m.add(2000 + i * 1000, 90 + i * 25);
    m.add(6000, 165);
    for (let i = 1; i <= 7; i++) expect(m.add(6000 + i * 1000, 165 + i * 25)).toBe(i < 6 ? null : 25);
  });
});

describe("what the pieces say where the playlist does not (#5537)", () => {
  it("takes the codec and the sound, and keeps them when a later piece is silent", () => {
    const a = heardIn({ audio: { codec: "mp4a.40.2", metadata: { channelCount: 2 } }, video: { codec: "hvc1.1.6.L153" } }, {});
    expect(a).toEqual({ video: "hvc1.1.6.L153", channels: 2 });
    expect(heardIn({ video: { codec: "" } }, a)).toEqual(a);
    expect(heardIn({ audio: { metadata: { channelCount: 0 } } }, {}).channels).toBeUndefined();
    expect(heardIn({ audio: { metadata: { channelCount: 6 } } }, a).channels).toBe(6);
  });
});

describe("a plain http stream on the https site", () => {
  it("is asked for over https there, and only there", () => {
    expect(secureTwin("http://p.example/live/1.m3u8", "https:")).toBe("https://p.example/live/1.m3u8");
    expect(secureTwin("http://p.example/live/1.m3u8", "http:")).toBeNull();
    expect(secureTwin("http://p.example/live/1.m3u8", "file:")).toBeNull();
    expect(secureTwin("https://p.example/live/1.m3u8", "https:")).toBeNull();
    expect(secureTwin("http://127.0.0.1:8080/x.ts", "https:")).toBeNull();
  });
});
