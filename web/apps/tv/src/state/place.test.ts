import { describe, expect, it } from "vitest";
import { forgetPlace, loadPlace, savePlace } from "./place";

const mem = () => { const m = new Map<string, string>(); return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); }, removeItem: (k: string) => { m.delete(k); } }; };

describe("where the app comes back after reloading itself", () => {
  it("keeps the section and the settings page", () => {
    const s = mem();
    savePlace({ section: "sport", guideAsLive: false, sheet: "guide" }, s);
    expect(loadPlace(s)).toEqual({ section: "sport", guideAsLive: false, sheet: "guide" });
  });

  it("forgets it for a reload that starts over, and reads nothing broken", () => {
    const s = mem();
    savePlace({ section: "guide", guideAsLive: true, sheet: null }, s);
    forgetPlace(s);
    expect(loadPlace(s)).toBeNull();
    s.setItem("skmate.place.v1", "{");
    expect(loadPlace(s)).toBeNull();
    expect(loadPlace(null)).toBeNull();
  });
});
