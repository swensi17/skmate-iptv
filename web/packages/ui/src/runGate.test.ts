import { describe, expect, it } from "vitest";
import { createRunGate, RUN_LOST_MS, RUN_RELEASE_MS } from "./runGate";

function clock() {
  let n = 0;
  const timers = new Map<number, { f: () => void; ms: number }>();
  return {
    set: (f: () => void, ms: number) => { timers.set(++n, { f, ms }); return n; },
    clear: (h: unknown) => { timers.delete(h as number); },
    next: () => Array.from(timers.values()).map((t) => t.ms),
    fire: () => { const [h, t] = Array.from(timers)[0] ?? []; if (h !== undefined && t) { timers.delete(h); t.f(); } },
  };
}

describe("runGate", () => {
  it("holds rows while the key is held and fills them a few at a time after", () => {
    const c = clock(), g = createRunGate(c), done: number[] = [];
    expect(g.isRunning()).toBe(false);
    g.step();
    for (let i = 0; i < 5; i++) g.wait(() => done.push(i));
    g.step();
    expect(done).toEqual([]);
    expect(c.next()).toEqual([RUN_LOST_MS]);
    c.fire();
    expect(done).toEqual([0, 1, 2]);
    c.fire();
    expect(done).toEqual([0, 1, 2, 3, 4]);
    expect(c.next()).toEqual([]);
  });
  it("fills sooner when the key is let go, and not at all for rows gone", () => {
    const c = clock(), g = createRunGate(c), done: string[] = [];
    g.step();
    const gone = g.wait(() => done.push("gone"));
    g.wait(() => done.push("seen"));
    gone();
    g.release();
    expect(c.next()).toEqual([RUN_RELEASE_MS]);
    c.fire();
    expect(done).toEqual(["seen"]);
  });
  it("a new step in the middle of filling stops it", () => {
    const c = clock(), g = createRunGate(c), done: number[] = [];
    g.step();
    for (let i = 0; i < 4; i++) g.wait(() => done.push(i));
    c.fire();
    g.step();
    expect(done.length).toBe(3);
    expect(c.next()).toEqual([RUN_LOST_MS]);
  });
  it("a wait begun under a pressed key (before its first repeat) ends with the key-up", () => {
    const c = clock(), g = createRunGate(c), done: string[] = [];
    g.press();
    expect(g.isRunning()).toBe(false); // one press draws whole rows
    g.wait(() => done.push("category"));
    expect(done).toEqual([]);
    g.release();
    c.fire();
    expect(done).toEqual(["category"]);
  });
});
