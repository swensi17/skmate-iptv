import { describe, expect, it } from "vitest";
import { kindOf, needsProbe } from "./probe";
import { PlayerLadder } from "./ladder";
import type { PlayerEngine, Source } from "./engine";

const enc = (s: string) => new TextEncoder().encode(s);
const ts = (packets: number) => { const b = new Uint8Array(188 * packets); for (let i = 0; i < packets; i++) b[i * 188] = 0x47; return b; };

describe("stream probe", () => {
  it("looks only at addresses that do not name their type", () => {
    expect(needsProbe("http://a.tv/play/123")).toBe(true);
    expect(needsProbe("http://a.tv/live/u/p/42")).toBe(true);
    expect(needsProbe("http://a.tv/x/index.m3u8?t=1")).toBe(false);
    expect(needsProbe("http://a.tv/live/u/p/42.ts")).toBe(false);
    expect(needsProbe("not a url")).toBe(false);
  });
  it("tells a playlist from raw MPEG-TS", () => {
    expect(kindOf(null, enc("#EXTM3U\n#EXT-X-VERSION:3"))).toBe("hls");
    expect(kindOf(null, enc("﻿\r\n#EXTM3U\n"))).toBe("hls");
    expect(kindOf("application/vnd.apple.mpegurl", new Uint8Array(0))).toBe("hls");
    expect(kindOf("video/mp2t", new Uint8Array(0))).toBe("ts");
    expect(kindOf(null, ts(3))).toBe("ts");
    expect(kindOf(null, enc("<html>"))).toBeNull();
    const stray = new Uint8Array(400); stray[0] = 0x47;
    expect(kindOf(null, stray)).toBeNull();
  });
  it("passes by the engine for the other kind", async () => {
    const tried: string[] = [];
    const engine = (id: string, plays?: "hls" | "ts", ok = false): PlayerEngine => ({
      id, ...(plays ? { plays } : {}), supports: () => true, stop: () => undefined,
      start: () => { tried.push(id); return ok ? Promise.resolve() : Promise.reject(new Error("no")); },
    });
    const ladder = new PlayerLadder([engine("native"), engine("hlsjs", "hls"), engine("mpegts", "ts", true)], {}, { probe: async (_: Source) => "ts" });
    const won = await ladder.play({} as HTMLVideoElement, { url: "http://a.tv/play/1" });
    expect(won.id).toBe("mpegts");
    expect(tried).toEqual(["native", "mpegts"]);
  });
});
