import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { afterFirstScreen } from "./idle";

beforeEach(() => { vi.useFakeTimers(); });
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

it("the stream library waits for the first screen, then for a free moment", () => {
  let drawn = false, idle: (() => void) | null = null;
  const run = vi.fn();
  vi.stubGlobal("requestIdleCallback", (f: () => void, o: { timeout: number }) => { idle = f; expect(o.timeout).toBeLessThanOrEqual(2500); return 1; });
  afterFirstScreen(run, () => drawn);
  vi.advanceTimersByTime(5000);
  expect(idle).toBeNull();
  drawn = true;
  vi.advanceTimersByTime(100);
  expect(run).not.toHaveBeenCalled();
  (idle as unknown as () => void)();
  expect(run).toHaveBeenCalledTimes(1);
});

it("an engine that cannot say when it is idle gets it a moment later", () => {
  const run = vi.fn();
  vi.stubGlobal("requestIdleCallback", undefined);
  afterFirstScreen(run, () => true);
  expect(run).not.toHaveBeenCalled();
  vi.advanceTimersByTime(800);
  expect(run).toHaveBeenCalledTimes(1);
});
