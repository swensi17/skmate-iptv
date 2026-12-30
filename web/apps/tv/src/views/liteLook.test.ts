import { afterEach, describe, expect, it, vi } from "vitest";
import { stillUrl } from "../state/filmFacts";
import { farOf, shelfOf } from "./KinoView";

/** Settings › Interface look. */
const look = (v: "light" | "full") => vi.stubGlobal("localStorage", { getItem: (k: string) => (k === "skmate.look" ? v : null) });

describe("the light look", () => {
  afterEach(() => vi.unstubAllGlobals());
  it("asks for the smaller still, which it draws 640 wide", () => {
    look("full"); expect(stillUrl("/a.jpg", false)).toContain("/w1280/a.jpg"); expect(stillUrl("/a.jpg", true)).toContain("/w780/a.jpg");
    look("light"); expect(stillUrl("/a.jpg", false)).toContain("/w780/a.jpg");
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
