import { afterEach, describe, expect, it, vi } from "vitest";
import { liteLook, stillUrl } from "../state/filmFacts";
import { farOf, shelfOf } from "./KinoView";

const root = (look: string | null) => vi.stubGlobal("document", { documentElement: { getAttribute: (n: string) => (n === "data-look" ? look : null) } });

describe("the light look", () => {
  afterEach(() => vi.unstubAllGlobals());
  it("is what the root says, and the full one without a word", () => {
    root("lite"); expect(liteLook()).toBe(true);
    root("full"); expect(liteLook()).toBe(false);
    root(null); expect(liteLook()).toBe(false);
  });
  it("asks for the smaller still, which it draws 640 wide", () => {
    root("full"); expect(stillUrl("/a.jpg", false)).toContain("/w1280/a.jpg"); expect(stillUrl("/a.jpg", true)).toContain("/w780/a.jpg");
    root("lite"); expect(stillUrl("/a.jpg", false)).toContain("/w780/a.jpg");
  });
  it("lets a row go as soon as it leaves the room it was made in", () => {
    expect([farOf(false), farOf(true)]).toEqual([1600, 700]);
  });
  it("opens a phone's library on the row chosen before, or on the first one when that is empty", () => {
    const all = [{ id: "cont" }, { id: "top" }, { id: "g1" }];
    expect(shelfOf(all, "g1")).toBe(all[2]);
    expect(shelfOf(all, null)).toBe(all[0]);
    expect(shelfOf(all.slice(0, 2), "g1")).toBe(all[0]);
    expect(shelfOf([], "g1")).toBeNull();
  });
});
