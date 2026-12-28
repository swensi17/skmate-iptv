import { describe, expect, it } from "vitest";
import { logoOf, logosOf, pickLogo } from "./logoPick";
import type { Channel } from "@skmate/core";

describe("the logo a row tries", () => {
  it("is the playlist's own, then the guide's when the own one did not load", () => {
    expect(pickLogo("http://a/own.png", "http://b/guide.png", [])).toBe("http://a/own.png");
    expect(pickLogo("http://a/own.png", "http://b/guide.png", ["http://a/own.png"])).toBe("http://b/guide.png");
    expect(pickLogo(undefined, "http://b/guide.png", [])).toBe("http://b/guide.png");
  });
  it("stays on a failed one when every logo failed, so the badge shows", () => {
    expect(pickLogo("o", "g", ["o", "g"])).toBe("o");
    expect(pickLogo("o", undefined, ["o"])).toBe("o");
    expect(pickLogo(undefined, undefined, [])).toBeUndefined();
  });
});

describe("the source of the logos (#4639)", () => {
  const data = { logoOf: (id: string) => (id === "1" ? "guide" : undefined) };
  const ch = (id: string, more: Partial<Channel> = {}) => ({ id, name: id, url: "", group: "", ...more }) as Channel;
  it("takes the playlist's first by itself, the guide's when it is chosen, and fills the gaps from the other", () => {
    expect(logosOf(ch("1", { logo: "own" }), data, "auto")).toEqual(["own", "guide"]);
    expect(logosOf(ch("1", { logo: "own" }), data, "playlist")).toEqual(["own", "guide"]);
    expect(logosOf(ch("1", { logo: "own" }), data, "guide")).toEqual(["guide", "own"]);
    expect(logoOf(ch("2", { logo: "own" }), data, "guide")).toBe("own");
    expect(logoOf(ch("1"), data, "playlist")).toBe("guide");
  });
  it("never puts another in place of the logo the viewer gave", () => {
    expect(logoOf(ch("1", { logo: "mine", ownLogo: true }), data, "guide")).toBe("mine");
  });
});

describe("the order of the sources (4PDA 30, 32)", () => {
  const guide = { logoOf: () => "guide" as string | undefined };
  const none = { logoOf: () => undefined };
  const ch = (more: Partial<Channel> = {}) => ({ id: "1", name: "1", url: "", group: "", logo: "list", ...more }) as Channel;
  const from = (mine: string | null | undefined, folder: string | null | undefined) => ({ mine: () => mine, folder: () => folder });
  it("puts what was chosen by hand before the folder, the playlist and the guide", () => {
    for (const source of ["auto", "playlist", "guide"] as const) {
      expect(logoOf(ch({ logo: "link", ownLogo: true }), guide, source, from(null, "folder"))).toBe("link");
      expect(logoOf(ch({ logoPick: "pic:a" }), guide, source, from("mine", "folder"))).toBe("mine");
      expect(logoOf(ch({ logoPick: "guide" }), guide, source, from(null, "folder"))).toBe("guide");
      expect(logoOf(ch(), guide, source, from(null, "folder"))).toBe("folder");
    }
  });
  it("falls back to the usual logo, as the settings have it", () => {
    expect(logosOf(ch({ logoPick: "pic:a" }), guide, "auto", from("mine", null))).toEqual(["mine", "list"]);
    expect(logosOf(ch(), guide, "guide", from(null, "folder"))).toEqual(["folder", "guide"]);
    // A picture left on another device, a guide with no logo for the channel.
    expect(logosOf(ch({ logoPick: "pic:a" }), guide, "auto", from(null, null))).toEqual(["list", "guide"]);
    expect(logoOf(ch({ logoPick: "guide" }), none, "auto", from(null, null))).toBe("list");
  });
  it("loads nothing else while the picture is being read", () => {
    expect(logosOf(ch({ logoPick: "pic:a" }), guide, "auto", from(undefined, "folder"))).toEqual([undefined, undefined]);
    expect(logosOf(ch(), guide, "auto", from(null, undefined))).toEqual([undefined, undefined]);
  });
});
