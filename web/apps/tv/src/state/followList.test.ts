import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { followList, freshAddress } from "./followList";

const ch = (id: string, name = id, url = `http://a/${id}`): Channel => ({ id, name, url, group: "" });
const a = ch("a"), b = ch("b"), c = ch("c");

describe("the list being watched after the playlist changed", () => {
  it("a hidden channel leaves it, a renamed one is renamed", () => {
    const b2 = ch("b", "Мой");
    expect(followList([a, b, c], [a, b2], a)).toEqual([a, b2]);
  });
  it("the playing channel stays though hidden, and keeps its address", () => {
    expect(followList([a, b], [b], a)).toEqual([a, b]);
    expect(followList([a, b], [ch("a", "Новое", "http://a/new"), b], a)[0]).toEqual({ ...a, name: "Новое" });
  });
  it("nothing changed, or another playlist: the very same list", () => {
    const list = [a, b];
    expect(followList(list, [a, b, c], a)).toBe(list);
    expect(followList(list, [ch("x"), ch("y")], a)).toBe(list);
  });
});

describe("a channel that does not open", () => {
  it("takes the address the playlist has for it now", () => {
    const now = ch("a", "a", "http://a/a?token=new");
    expect(freshAddress(a, [now, b])).toBe(now);
  });
  it("the same address, or a channel no longer there: nothing to try", () => {
    expect(freshAddress(a, [ch("a"), b])).toBeNull();
    expect(freshAddress(a, [b])).toBeNull();
  });
});
