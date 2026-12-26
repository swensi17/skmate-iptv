import { describe, expect, it } from "vitest";
import { askRoom, roomHeld } from "./updateRoom";

const DAY = 86_400_000, now = 1_000 * DAY;
const box = () => { const m = new Map<string, string>(); return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); }, removeItem: (k: string) => { m.delete(k); }, m }; };

describe("room for an update (#5130)", () => {
  it("is held until the build runs, then the guide has its place again", () => {
    const s = box();
    expect(roomHeld(100, now, s)).toBe(false);
    askRoom(200, now, s);
    expect(roomHeld(100, now + DAY, s)).toBe(true);
    expect(roomHeld(200, now + DAY, s)).toBe(false);
    expect(s.m.size).toBe(0);
  });
  it("is not held for ever by a build that never comes", () => {
    const s = box();
    askRoom(200, now, s);
    expect(roomHeld(100, now + 4 * DAY, s)).toBe(false);
    askRoom(200, now + 4 * DAY, s);
    expect(roomHeld(100, now + 4 * DAY, s)).toBe(false);
    askRoom(300, now + 4 * DAY, s); // the next release may
    expect(roomHeld(100, now + 4 * DAY, s)).toBe(true);
  });
});
