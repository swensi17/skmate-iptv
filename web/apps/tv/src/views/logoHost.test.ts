import { describe, expect, it } from "vitest";
import { hostOfLogo } from "./logoPick";

describe("the host a failed logo is told by", () => {
  it("is the host alone: no login, no port, no path", () => {
    expect(hostOfLogo("http://epg.one/img2/1.png")).toBe("epg.one");
    expect(hostOfLogo("https://user:secret@logos.example:8080/a/b.png?token=x")).toBe("logos.example");
    expect(hostOfLogo("http://user@logos.example/a.png")).toBe("logos.example");
    expect(hostOfLogo("http://a@b:c@logos.example/x.png")).toBe("logos.example"); // a login with an @ in it
    expect(hostOfLogo("data:image/png;base64,AAAA")).toBe("");
  });
});
