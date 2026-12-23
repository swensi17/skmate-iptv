import { describe, expect, it, vi } from "vitest";
import { cacheGet, cachePut, keepSpare } from "./fetchPlaylist";

/** localStorage that holds [room] characters. */
function box(room: number) {
  const kept = new Map<string, string>();
  return {
    kept,
    get length() { return kept.size; },
    key: (i: number) => [...kept.keys()][i] ?? null,
    getItem: (k: string) => kept.get(k) ?? null,
    removeItem: (k: string) => { kept.delete(k); },
    setItem: (k: string, v: string) => {
      let n = v.length;
      kept.forEach((x, y) => { if (y !== k) n += x.length; });
      if (n > room) throw new Error("QuotaExceededError");
      kept.set(k, v);
    },
  };
}

describe("room for the small records", () => {
  it("copies of playlists that fill the storage go at the start, the viewer's keys stay", () => {
    const s = box(100_000);
    s.setItem("skmate.settings.v1", "own");
    s.setItem("skmate.cache.1", "x".repeat(90_000));
    keepSpare(s);
    expect([...s.kept.keys()]).toEqual(["skmate.settings.v1"]);
  });
  it("nothing goes while there is room", () => {
    const s = box(200_000);
    s.setItem("skmate.cache.1", "x".repeat(90_000));
    keepSpare(s);
    expect(s.getItem("skmate.cache.1")).not.toBeNull();
  });
  it("a playlist's copy that would take the last of the storage is not kept in it", () => {
    vi.stubGlobal("localStorage", box(100_000));
    cachePut("1", "x".repeat(90_000));
    expect(cacheGet("1")).toBeNull();
    cachePut("2", "x".repeat(40_000));
    expect(cacheGet("2")).not.toBeNull();
    vi.unstubAllGlobals();
  });
});
