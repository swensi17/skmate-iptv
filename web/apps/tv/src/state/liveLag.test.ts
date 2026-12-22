import { afterEach, describe, expect, it, vi } from "vitest";
import { firstVariant, knowSegment, liveLagKnown, measureLiveLag, targetDuration } from "./liveLag";

describe("live lag", () => {
  afterEach(() => vi.unstubAllGlobals());
  it("asks for no playlist the player has read", async () => {
    const net = vi.fn(async () => new Response("#EXTM3U\n#EXT-X-TARGETDURATION:10\n"));
    vi.stubGlobal("fetch", net);
    knowSegment("http://a.tv/1.m3u8", 6);
    expect(await measureLiveLag("http://a.tv/1.m3u8")).toBe(18_000);
    expect(net).not.toHaveBeenCalled();
    expect(await measureLiveLag("http://a.tv/2.m3u8")).toBe(30_000);
    expect(liveLagKnown("http://a.tv/2.m3u8")).toBe(30_000);
    expect(net).toHaveBeenCalledTimes(1);
    knowSegment("http://a.tv/3.m3u8", 40); // a stuck stream, not a delay
    expect(liveLagKnown("http://a.tv/3.m3u8")).toBe(0);
  });
  it("reads the segment length and the first variant", () => {
    expect(targetDuration("#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\na.ts")).toBe(10);
    expect(targetDuration("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow/index.m3u8")).toBeNull();
    expect(firstVariant("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow/index.m3u8\n", "http://a.tv/ch/1/master.m3u8")).toBe("http://a.tv/ch/1/low/index.m3u8");
  });
});
