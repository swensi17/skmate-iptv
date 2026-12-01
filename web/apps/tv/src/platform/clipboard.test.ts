import { describe, expect, it } from "vitest";
import { copiedLink, copiedPlaylist } from "./clipboard";

describe("copiedLink", () => {
  it("takes one http(s) link and nothing else", () => {
    expect(copiedLink("  http://host:8080/get.php?username=a&password=b  ")).toBe("http://host:8080/get.php?username=a&password=b");
    expect(copiedLink("https://x.y/list.m3u")).toBe("https://x.y/list.m3u");
    expect(copiedLink("hello world")).toBeNull();
    expect(copiedLink("ftp://x.y/a")).toBeNull();
    expect(copiedLink("http://a.b/x http://c.d/y")).toBeNull();
    expect(copiedLink("")).toBeNull();
  });
});

describe("copiedPlaylist", () => {
  it("takes a link, or the text of an M3U playlist, and nothing else", () => {
    expect(copiedPlaylist("http://h/get.php?username=a&password=b")).toEqual({ kind: "link", link: "http://h/get.php?username=a&password=b" });
    expect(copiedPlaylist("﻿#EXTM3U\n#EXTINF:-1,One\nhttp://h/1.ts\n")).toEqual({ kind: "text", text: "#EXTM3U\n#EXTINF:-1,One\nhttp://h/1.ts" });
    expect(copiedPlaylist("#EXTM3U")).toBeNull();
    expect(copiedPlaylist("just words")).toBeNull();
  });
});
