import { describe, expect, it } from "vitest";
import { fileShape } from "./usePlaylists";

describe("fileShape", () => {
  it("says how a file without channels looked", () => {
    const s = fileShape("list.m3u8", "#EXTM3U\n#EXTINF:-1,A\nhttp://x.example/1\nhttp://x.example/2\n");
    expect(s).toContain("1 entries");
    expect(s).toContain("2 addresses");
    expect(s).toContain("starts extm3u");
    expect(s).toContain(".m3u8");
  });
  it("never copies the text of the file", () => {
    const s = fileShape("a.m3u", "http://bob:secret@host.example/live/x\n");
    expect(s).toContain("starts address");
    expect(s).not.toMatch(/bob|secret|host\.example/);
    expect(fileShape("a.m3u", "\u0000\u0001abc")).toContain("starts nul-bytes");
  });
});
