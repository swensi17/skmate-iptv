import { describe, expect, it } from "vitest";
import { plainAddress, takeCarried } from "./msxPlain";

const store = (items: Record<string, string>) => {
  const m = new Map(Object.entries(items));
  return { get length() { return m.size; }, key: (i: number) => [...m.keys()][i] ?? null, getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); }, removeItem: (k: string) => { m.delete(k); } };
};
const page = (href: string, items: Record<string, string> = {}, framed = false) => {
  const u = new URL(href); const self = {}; const shown: string[] = [];
  return { shown, location: u, localStorage: store(items), history: { replaceState: (_: unknown, __: string, to: string) => { shown.push(to); } }, self, top: framed ? {} : self } as never as Parameters<typeof plainAddress>[0] & { shown: string[] };
};
const MINE = { "skmate.playlists.v1": '{"list":[{"url":"http://tv.example/ключ&#1"}]}', "skmate.settings.v1": "{}", "skmate.msx": "1", "skmate.cache.1": "big" };

describe("MSX over https", () => {
  it("goes to http with the viewer's playlists, which are there after it", () => {
    const to = plainAddress(page("https://skmate.uz/?msx=1&b=5", MINE)) as string;
    expect(to.startsWith("http://skmate.uz/?msx=1&plain=1#sk=")).toBe(true);
    const there = page(to);
    expect(takeCarried(there)).toBe(true);
    expect(there.localStorage.getItem("skmate.playlists.v1")).toBe(MINE["skmate.playlists.v1"]);
    expect(there.localStorage.getItem("skmate.cache.1")).toBe(null);
    expect(there.shown).toEqual(["/?msx=1&plain=1"]);
  });
  it("goes with a bare address on a first start or with too much to carry", () => {
    expect(plainAddress(page("https://skmate.uz/?msx=1"))).toBe("http://skmate.uz/?msx=1&plain=1");
    expect(plainAddress(page("https://skmate.uz/?msx=1", { ...MINE, "skmate.favs": "x".repeat(300_000) }))).toBe("http://skmate.uz/?msx=1&plain=1");
  });
  it("stays when sent back, in a frame, outside MSX, on http and on another site", () => {
    for (const a of ["https://skmate.uz/?msx=1&plain=1", "https://skmate.uz/", "http://skmate.uz/?msx=1", "https://evil.example/?msx=1"]) expect(plainAddress(page(a, MINE))).toBe(null);
    expect(plainAddress(page("https://skmate.uz/?msx=1", MINE, true))).toBe(null);
  });
  it("never replaces playlists that are there, and survives a damaged address", () => {
    const to = plainAddress(page("https://skmate.uz/?msx=1", MINE)) as string;
    const there = page(to, { "skmate.playlists.v1": "own" });
    expect(takeCarried(there)).toBe(false);
    expect(there.localStorage.getItem("skmate.playlists.v1")).toBe("own");
    expect(takeCarried(page("http://skmate.uz/?msx=1&plain=1#sk=%E0%A4%A"))).toBe(false);
  });
});
