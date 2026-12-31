import { afterEach, describe, expect, it, vi } from "vitest";
import { stillUrl } from "../state/filmFacts";
import { keptOf, shelfOf } from "./KinoView";

/** Settings › Interface look. */
const look = (v: "light" | "full") => vi.stubGlobal("localStorage", { getItem: (k: string) => (k === "skmate.look" ? v : null) });

describe("the light look", () => {
  afterEach(() => vi.unstubAllGlobals());
  it("asks for the smaller still, which it draws 640 wide", () => {
    look("full"); expect(stillUrl("/a.jpg", false)).toContain("/w1280/a.jpg"); expect(stillUrl("/a.jpg", true)).toContain("/w780/a.jpg");
    look("light"); expect(stillUrl("/a.jpg", false)).toContain("/w780/a.jpg");
  });
  it("keeps fewer rows made on a weak TV, and there too more than stand around the window", () => {
    expect([keptOf(false), keptOf(true)]).toEqual([32, 20]);
  });
  it("opens a phone's library on the row chosen before, or on the first one when that is empty", () => {
    const all = [{ id: "cont" }, { id: "top" }, { id: "g1" }];
    expect(shelfOf(all, "g1")).toBe(all[2]);
    expect(shelfOf(all, null)).toBe(all[0]);
    expect(shelfOf(all.slice(0, 2), "g1")).toBe(all[0]);
    expect(shelfOf([], "g1")).toBeNull();
  });
});
