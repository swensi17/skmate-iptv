import { describe, expect, it } from "vitest";
import { fileShape } from "./usePlaylists";

describe("fileShape", () => {
  it("says how a file without channels looked", () => {
    const s = fileShape("list.m3u8", "#EXTM3U\n#EXTINF:-1,A\nhttp://x.example/1\nhttp://x.example/2\n");
    expect(s).toContain("1 entries");
    expect(s).toContain("2 addresses");
    expect(s).toContain("starts \"#EXTM3U");
    expect(s).toContain(".m3u8");
  });
  it("shows binary starts as question marks", () => {
    expect(fileShape("a.m3u", "\u0000\u0001abc")).toContain("starts \"??abc\"");
  });
});
