import { describe, expect, it } from "vitest";
import { copiedLink } from "./clipboard";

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
