import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createOkHold } from "./okHold";

describe("short and long OK", () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.useRealTimers(); });
  const run = () => { const log: string[] = []; const h = createOkHold(500, 120); return { log, h, down: (r = false) => h.down(() => log.push("long"), r), up: () => h.up(() => log.push("short")) }; };

  it("a quick press is short", () => {
    const k = run(); k.down(); vi.advanceTimersByTime(80); k.up(); vi.advanceTimersByTime(200);
    expect(k.log).toEqual(["short"]);
  });
  it("a held key is long, its release does nothing", () => {
    const k = run(); k.down(); for (let i = 0; i < 6; i++) { vi.advanceTimersByTime(100); k.down(true); }
    k.up(); vi.advanceTimersByTime(200);
    expect(k.log).toEqual(["long"]);
  });
  it("a remote that releases and presses again while held is long too", () => {
    const k = run(); k.down(); for (let i = 0; i < 8; i++) { vi.advanceTimersByTime(60); k.up(); vi.advanceTimersByTime(40); k.down(); }
    k.up(); vi.advanceTimersByTime(200);
    expect(k.log).toEqual(["long"]);
  });
  it("the next press after a long one whose release went elsewhere works", () => {
    const k = run(); k.down(); vi.advanceTimersByTime(600); k.down(); vi.advanceTimersByTime(50); k.up(); vi.advanceTimersByTime(200);
    expect(k.log).toEqual(["long", "short"]);
  });
});
