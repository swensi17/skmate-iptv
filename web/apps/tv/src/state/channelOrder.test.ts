import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { mergeOrder, orderChannels } from "./channelOrder";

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
});
