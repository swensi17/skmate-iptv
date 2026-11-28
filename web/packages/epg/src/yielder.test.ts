import { afterEach, describe, expect, it, vi } from "vitest";
import { noteInput, sinceInput, whenQuiet } from "./yielder";

afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

describe("whenQuiet", () => {
  it("runs at once where the layout is not compact (a TV)", () => {
    vi.stubGlobal("document", { documentElement: { getAttribute: () => "tv" }, addEventListener: () => undefined });
    const f = vi.fn();
    whenQuiet(f);
    expect(f).toHaveBeenCalledTimes(1);
  });
  it("waits for the finger to rest on a tablet, and can be cancelled", () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout", "performance"] });
    vi.stubGlobal("document", { documentElement: { getAttribute: () => "compact" }, addEventListener: () => undefined });
    noteInput();
    const f = vi.fn();
    const cancel = whenQuiet(f, 2000);
    expect(f).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1500);
    noteInput(); // touched again: the wait starts over
    vi.advanceTimersByTime(1500);
    expect(f).not.toHaveBeenCalled();
    vi.advanceTimersByTime(700);
    expect(f).toHaveBeenCalledTimes(1);
    noteInput();
    const g = vi.fn();
    const stop = whenQuiet(g, 2000);
    stop();
    cancel();
    vi.advanceTimersByTime(10_000);
    expect(g).not.toHaveBeenCalled();
    expect(sinceInput()).toBeGreaterThan(2000);
  });
});
