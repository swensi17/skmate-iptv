import { describe, expect, it, vi } from "vitest";
import { TICK_MS, watchAway, watchWake, type WakeEnv } from "./wake";

/** A clock, a page that hides and shows, and a timer that fires only when told. */
function fakeEnv() {
  let t = 0;
  let hidden = false;
  let vis: () => void = () => undefined;
  let tick: () => void = () => undefined;
  const env: WakeEnv = {
    now: () => t, hidden: () => hidden,
    onVisibility: (fn) => { vis = fn; return () => { vis = () => undefined; }; },
    every: (_ms, fn) => { tick = fn; return () => { tick = () => undefined; }; },
  };
  return {
    env,
    pass: (ms: number) => { t += ms; },
    hide: () => { hidden = true; vis(); },
    show: () => { hidden = false; vis(); },
    tick: () => tick(),
  };
}

describe("waking up after a sleep", () => {
  it("calls once when the page comes back after a long hide", () => {
    const f = fakeEnv(); let n = 0;
    watchWake(() => { n++; }, 30_000, f.env);
    f.hide(); f.pass(10_000); f.show(); expect(n).toBe(0); // a short look at the TV menu is not a sleep
    f.hide(); f.pass(8 * 3_600_000); f.show(); expect(n).toBe(1);
    f.tick(); expect(n).toBe(1); // the timer's catch-up after the same sleep does not count twice
  });
  it("calls when the clock jumped while the page stayed shown (the app frozen as it was)", () => {
    const f = fakeEnv(); let n = 0;
    watchWake(() => { n++; }, 30_000, f.env);
    f.pass(TICK_MS); f.tick(); expect(n).toBe(0);
    f.pass(TICK_MS + 2_000); f.tick(); expect(n).toBe(0); // a slow tick on a busy TV
    f.pass(3_600_000); f.tick(); expect(n).toBe(1);
  });
  it("stops watching", () => {
    const f = fakeEnv(); let n = 0;
    const stop = watchWake(() => { n++; }, 30_000, f.env);
    stop(); f.hide(); f.pass(3_600_000); f.show(); f.tick();
    expect(n).toBe(0);
  });
});

describe("put away behind another screen", () => {
  it("lets go after a while, comes back once, and a short look at the TV's menu changes nothing", () => {
    vi.useFakeTimers();
    try {
      const f = fakeEnv(); const said: string[] = [];
      const stop = watchAway(() => said.push("away"), () => said.push("back"), 4_000, f.env);
      f.hide(); vi.advanceTimersByTime(2_000); f.show(); vi.advanceTimersByTime(10_000); expect(said).toEqual([]);
      f.hide(); vi.advanceTimersByTime(4_000); expect(said).toEqual(["away"]);
      f.show(); f.show(); expect(said).toEqual(["away", "back"]);
      f.hide(); stop(); vi.advanceTimersByTime(10_000); expect(said).toEqual(["away", "back"]);
    } finally { vi.useRealTimers(); }
  });
  it("lets go on the event itself when told not to wait: the TV may freeze the page before a timer runs (#4992)", () => {
    const f = fakeEnv(); const said: string[] = [];
    watchAway(() => said.push("away"), () => said.push("back"), 0, f.env);
    f.hide(); expect(said).toEqual(["away"]);
    f.hide(); f.show(); expect(said).toEqual(["away", "back"]);
  });
});
