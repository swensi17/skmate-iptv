import { describe, expect, it } from "vitest";
import { createLogoGate, DEAD_MS, STALL_MS } from "./logoGate";

function fake() {
  let n = 0;
  const timers = new Map<number, { f: () => void; ms: number }>();
  const run = (pick: (ms: number) => boolean) => {
    for (const [h, t] of Array.from(timers)) if (pick(t.ms) && timers.delete(h)) t.f();
  };
  return {
    set: (f: () => void, ms: number) => { timers.set(++n, { f, ms }); return n; },
    clear: (h: unknown) => { timers.delete(h as number); },
    /** The quiet timer of the list (not the loads' own). */
    fire: () => run((ms) => ms === 100),
    /** Every load timer of [ms]. */
    expire: (ms: number) => run((x) => x === ms),
    pending: () => Array.from(timers.values()).some((t) => t.ms === 100),
  };
}

describe("logoGate", () => {
  it("loads at once while the list is still", () => {
    const g = createLogoGate(fake(), 100, 2);
    let n = 0;
    g.request("a", () => n++);
    expect(n).toBe(1);
  });
  it("holds loads while moving and releases them after the quiet time", () => {
    const t = fake(), g = createLogoGate(t, 100, 2);
    let n = 0;
    g.busy();
    g.request("a", () => n++);
    g.busy();
    expect(n).toBe(0);
    t.fire();
    expect(n).toBe(1);
  });
  it("caps concurrent loads and frees a slot on done", () => {
    const g = createLogoGate(fake(), 100, 2);
    const got: string[] = [];
    ["a", "b", "c"].forEach((s) => g.request(s, () => got.push(s)));
    expect(got).toEqual(["a", "b"]);
    g.done("a");
    expect(got).toEqual(["a", "b", "c"]);
  });
  it("a cancelled request never loads; a seen logo skips the queue", () => {
    const t = fake(), g = createLogoGate(t, 100, 1);
    const got: string[] = [];
    g.busy();
    const cancel = g.request("a", () => got.push("a"));
    cancel();
    t.fire();
    expect(got).toEqual([]);
    g.request("b", () => got.push("b")); g.done("b");
    g.busy();
    g.request("b", () => got.push("b2"));
    expect(got).toEqual(["b", "b2"]);
  });
  it("a silent host does not stop the rest: its slot is freed, and its next logos wait only briefly", () => {
    const t = fake(), g = createLogoGate(t, 100, 1);
    const got: string[] = [];
    const given: string[] = [];
    ["http://dead/1.png", "http://dead/2.png", "http://ok/3.png"].forEach((s) => g.request(s, () => got.push(s), () => given.push(s)));
    expect(got).toEqual(["http://dead/1.png"]);
    t.expire(STALL_MS);
    expect(got).toEqual(["http://dead/1.png", "http://dead/2.png"]);
    t.expire(DEAD_MS);
    expect(got).toEqual(["http://dead/1.png", "http://dead/2.png", "http://ok/3.png"]);
    // Each one given up is told, so its picture can be cancelled and its connection freed.
    expect(given).toEqual(["http://dead/1.png", "http://dead/2.png"]);
  });
});
