import { describe, expect, it } from "vitest";
import { EMPTY, withoutHidden } from "./categories";

const a = { id: "a" }, b = { id: "b" }, c = { id: "c" }, loose = { id: "no group" };
const all = [a, b, c, loose];
const groups = [{ name: "News", channels: [a, b] }, { name: "Kids", channels: [b, c] }];

describe("all channels without the hidden categories", () => {
  it("nothing hidden: the very same list", () => expect(withoutHidden(all, groups, EMPTY)).toBe(all));
  it("a hidden category's channels go, one that a shown category holds too stays", () => {
    expect(withoutHidden(all, groups, { hidden: ["News"], order: [] })).toEqual([b, c, loose]);
  });
  it("a hidden name the playlist no longer has takes nothing", () => expect(withoutHidden(all, groups, { hidden: ["Old"], order: [] })).toBe(all));
});
