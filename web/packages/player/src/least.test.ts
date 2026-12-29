import { afterEach, describe, expect, it, vi } from "vitest";

const seen: { hls: Array<Record<string, unknown>>; ts: Array<Record<string, unknown>> } = { hls: [], ts: [] };
vi.mock("hls.js", () => {
  class Hls {
    static isSupported = () => true;
    static Events = new Proxy({}, { get: (_t, k) => String(k) });
    static ErrorTypes = { MEDIA_ERROR: "m", NETWORK_ERROR: "n" };
    config: Record<string, unknown>; levels = [];
    constructor(c: Record<string, unknown>) { this.config = c; seen.hls.push(c); }
    on() {} loadSource() {} attachMedia() {} destroy() {}
  }
  return { default: Hls };
});
vi.mock("mpegts.js", () => ({ default: { isSupported: () => true, Events: { ERROR: "e" }, createPlayer: (_m: unknown, c: Record<string, unknown>) => { seen.ts.push(c); return { on() {}, attachMediaElement() {}, load() {}, play() {}, destroy() {} }; } } }));

import { HlsJsEngine } from "./engines/hls";
import { MpegTsEngine } from "./engines/mpegts";
import { NO_BUFFER_S, leastBuffer, mostAhead } from "./least";

const video = () => ({ addEventListener: (n: string, f: () => void) => { if (n === "playing") setTimeout(f, 0); }, removeAttribute() {}, load() {} }) as unknown as HTMLVideoElement;
afterEach(() => { seen.hls = []; seen.ts = []; });

describe("live with no buffer (#5980)", () => {
  it("is only the choice below a second: auto (0) and the shortest custom stay as they were", () => {
    expect([undefined, 0, 1, 10, 30].map(leastBuffer)).toEqual([false, false, false, false, false]);
    expect(leastBuffer(NO_BUFFER_S)).toBe(true);
    expect(mostAhead(30)).toBe(60);
  });
  it("hls.js opens at the live edge and reads little ahead", async () => {
    await new HlsJsEngine({ bufferSeconds: 30 }).start(video(), { url: "http://x/a.m3u8" });
    await new HlsJsEngine({ bufferSeconds: NO_BUFFER_S }).start(video(), { url: "http://x/a.m3u8" });
    expect(seen.hls[0]).not.toHaveProperty("liveSyncDurationCount");
    expect(seen.hls[0]).toMatchObject({ maxBufferLength: 30, maxMaxBufferLength: 60 });
    expect(seen.hls[1]).toMatchObject({ maxBufferLength: 0.5, maxMaxBufferLength: 4, liveSyncDurationCount: 1 });
  });
  it("a timeshift keeps its own distance: hls.js refuses the two together", async () => {
    await new HlsJsEngine({ bufferSeconds: NO_BUFFER_S, liveBehindSeconds: 60 }).start(video(), { url: "http://x/a.m3u8" });
    expect(seen.hls[0]).not.toHaveProperty("liveSyncDurationCount");
  });
  it("mpegts.js keeps no stash", async () => {
    await new MpegTsEngine().start(video(), { url: "http://x/a.ts" });
    await new MpegTsEngine(true).start(video(), { url: "http://x/a.ts" });
    expect(seen.ts[0]).toMatchObject({ enableStashBuffer: true, liveBufferLatencyMaxLatency: 3 });
    expect(seen.ts[1]).toMatchObject({ enableStashBuffer: false, liveBufferLatencyMaxLatency: 1.5 });
  });
});
