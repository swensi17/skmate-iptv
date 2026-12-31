import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { afterFirstScreen } from "./idle";

beforeEach(() => { vi.useFakeTimers(); });
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

it("the stream library waits for the first screen, then for a free moment", () => {
  let drawn = false, listed = false, idle: (() => void) | null = null;
  const run = vi.fn();
  vi.stubGlobal("requestIdleCallback", (f: () => void, o: { timeout: number }) => { idle = f; expect(o.timeout).toBeLessThanOrEqual(2500); return 1; });
  afterFirstScreen(run, () => drawn, () => listed);
  vi.advanceTimersByTime(5000);
  expect(idle).toBeNull();
  drawn = true;
  vi.advanceTimersByTime(1000);
  expect(idle).toBeNull(); // the playlist has the line to itself
  listed = true;
  vi.advanceTimersByTime(100);
  expect(run).not.toHaveBeenCalled();
  (idle as unknown as () => void)();
  expect(run).toHaveBeenCalledTimes(1);
});

it("an engine that cannot say when it is idle gets it a moment later", () => {
  const run = vi.fn();
  vi.stubGlobal("requestIdleCallback", undefined);
  afterFirstScreen(run, () => true, () => true);
  expect(run).not.toHaveBeenCalled();
  vi.advanceTimersByTime(800);
  expect(run).toHaveBeenCalledTimes(1);
});

it("a first screen without channels does not hold it back for good", () => {
  const run = vi.fn();
  vi.stubGlobal("requestIdleCallback", undefined);
  afterFirstScreen(run, () => true, () => false);
  vi.advanceTimersByTime(2900);
  expect(run).not.toHaveBeenCalled();
  vi.advanceTimersByTime(1000);
  expect(run).toHaveBeenCalledTimes(1);
});
