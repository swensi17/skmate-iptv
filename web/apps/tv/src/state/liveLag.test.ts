import { describe, expect, it } from "vitest";
import { firstVariant, targetDuration } from "./liveLag";

describe("live lag", () => {
  it("reads the segment length and the first variant", () => {
    expect(targetDuration("#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\na.ts")).toBe(10);
    expect(targetDuration("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow/index.m3u8")).toBeNull();
    expect(firstVariant("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow/index.m3u8\n", "http://a.tv/ch/1/master.m3u8")).toBe("http://a.tv/ch/1/low/index.m3u8");
  });
});
