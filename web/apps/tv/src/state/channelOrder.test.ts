import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { followOrder, mergeOrder, orderChannels } from "./channelOrder";
import { favKey, migrateFavorites } from "./favorites";

const ch = (n: string): Channel => ({ id: n, name: n, url: `http://x/${n}`, group: "g" } as Channel);

describe("channel order", () => {
  const list = [ch("a"), ch("b"), ch("c")];

  it("keeps the list itself when nothing is saved", () => {
    expect(orderChannels(list, undefined)).toBe(list);
    expect(orderChannels(list, [])).toBe(list);
  });

  it("puts the saved ones first and new channels after them", () => {
    expect(orderChannels(list, ["http://x/c", "http://x/a"]).map((c) => c.name)).toEqual(["c", "a", "b"]);
  });

  it("keeps the saved keys of channels that are not here now", () => {
    expect(mergeOrder(["http://x/z", "http://x/a"], ["http://x/b", "http://x/a"])).toEqual(["http://x/b", "http://x/a", "http://x/z"]);
  });

  it("stands when the provider changes the token in the links", () => {
    const at = (n: string, t: string) => ({ ...ch(n), url: `http://x/${n}?token=${t}` });
    const now = [at("a", "2"), at("b", "2"), at("c", "2")];
    const saved = ["http://x/c?token=1", "http://x/a?token=1"];
    expect(orderChannels(now, saved).map((c) => c.name)).toEqual(["c", "a", "b"]);
    expect(mergeOrder(saved, now.map((c) => c.url))).toEqual(now.map((c) => c.url));
  });

  it("goes with the favourites to their new addresses", () => {
    const before = [ch("a"), ch("b"), ch("c")];
    const now = before.map((c) => ({ ...c, url: `http://x/new-${c.name}` }));
    const moved = new Map<string, string>();
    const favs = migrateFavorites(new Set(before.map(favKey)), now, moved);
    expect(favs?.size).toBe(3);
    const order = followOrder(["http://x/c", "http://other/z", "http://x/a", "http://x/b"], moved);
    expect(order).toEqual(["http://x/new-c", "http://other/z", "http://x/new-a", "http://x/new-b"]);
    expect(orderChannels(now, order).map((c) => c.name)).toEqual(["c", "a", "b"]);
    expect(followOrder(order, moved)).toBe(order);
  });

  it("does not guess when only the query tells the channels apart", () => {
    const now = [ch("a"), ch("b")].map((c, i) => ({ ...c, url: `http://x/play?id=${i + 5}` }));
    expect(orderChannels(now, ["http://x/play?id=1", "http://x/play?id=2"]).map((c) => c.name)).toEqual(["a", "b"]);
  });
});
