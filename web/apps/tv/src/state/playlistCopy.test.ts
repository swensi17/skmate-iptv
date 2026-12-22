import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cacheAt, cacheDrop, cacheGet, cacheOld, cachePut, playlistDue } from "./fetchPlaylist";

let room = Infinity;
beforeEach(() => {
  room = Infinity;
  const m = new Map<string, string>();
  vi.stubGlobal("localStorage", {
    getItem: (k: string) => m.get(k) ?? null, removeItem: (k: string) => { m.delete(k); }, key: (i: number) => [...m.keys()][i] ?? null,
    setItem: (k: string, v: string) => { if (v.length > room) throw new Error("QuotaExceededError"); m.set(k, v); }, get length() { return m.size; },
  });
});
afterEach(() => { vi.unstubAllGlobals(); });

describe("the kept copy of a playlist", () => {
  it("that a newer list did not fit over is marked old, not passed for the new one", () => {
    cachePut("p", "first");
    expect(cacheOld("p")).toBe(false);
    cachePut("p", "x".repeat(2_000_001));
    expect([cacheGet("p"), cacheOld("p"), cacheAt("p") > 0]).toEqual(["first", true, true]);
    cachePut("p", "third");
    expect([cacheGet("p"), cacheOld("p")]).toEqual(["third", false]);
  });
  it("the same when the storage is full", () => {
    cachePut("p", "first");
    room = 20;
    cachePut("p", "y".repeat(100));
    expect([cacheGet("p"), cacheOld("p")]).toEqual(["first", true]);
  });
  it("leaves nothing behind when it is dropped", () => {
    cachePut("p", "first");
    cacheDrop("p");
    expect([cacheGet("p"), cacheAt("p"), cacheOld("p"), localStorage.length]).toEqual([null, 0, false, 0]);
  });
});

describe("when a playlist is read again", () => {
  const h = 3_600_000;
  it("never, at each start, or after so many hours", () => {
    expect([playlistDue(0, 0, 9 * h, true), playlistDue(-1, 9 * h, 9 * h, true), playlistDue(-1, 0, 9 * h, false)]).toEqual([false, true, false]);
    expect([playlistDue(12, 0, 11 * h, true), playlistDue(12, 0, 12 * h, false)]).toEqual([false, true]);
  });
});
