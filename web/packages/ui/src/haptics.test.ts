import { afterEach, describe, expect, it, vi } from "vitest";
import { HAPTIC_PATTERN, haptic, isIos, setHaptics } from "./haptics";

describe("haptics", () => {
  afterEach(() => { vi.unstubAllGlobals(); vi.useRealTimers(); setHaptics(true); });
  it("tells an iPhone and an iPad (which says Mac) from the rest", () => {
    expect(isIos("Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X)", 5)).toBe(true);
    expect(isIos("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)", 5)).toBe(true);
    expect(isIos("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)", 0)).toBe(false);
    expect(isIos("Mozilla/5.0 (Linux; Android 14; Pixel 8)", 5)).toBe(false);
  });
  it("vibrates with the kind's pattern where it can, never twice in one tap, never when off", () => {
    vi.useFakeTimers();
    const vibrate = vi.fn(() => true);
    vi.stubGlobal("navigator", { vibrate, userAgent: "Android", maxTouchPoints: 5 });
    vi.setSystemTime(1_000_000);
    haptic("press");
    haptic("tap"); // the same moment: one buzz
    expect(vibrate).toHaveBeenCalledTimes(1);
    expect(vibrate).toHaveBeenCalledWith(HAPTIC_PATTERN.press);
    setHaptics(false);
    vi.setSystemTime(1_001_000);
    haptic("tap");
    expect(vibrate).toHaveBeenCalledTimes(1);
  });
});
