import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

describe("the guide lets the picture go first", () => {
  let heard: Record<string, () => void>;
  let calm: typeof import("./pictureCalm").pictureCalm;
  beforeEach(async () => {
    heard = {};
    vi.resetModules();
    vi.useFakeTimers();
    vi.stubGlobal("document", { addEventListener: (n: string, f: () => void) => { heard[n] = f; } });
    calm = (await import("./pictureCalm")).pictureCalm;
  });
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

  it("waits while a channel opens or runs dry, and goes on with the picture", async () => {
    expect(calm()).toBeUndefined();
    heard["waiting"]!();
    let on = false;
    void Promise.resolve(calm()).then(() => { on = true; });
    await vi.advanceTimersByTimeAsync(5_000);
    expect(on).toBe(false);
    heard["playing"]!();
    await vi.advanceTimersByTimeAsync(0);
    expect(on).toBe(true);
    expect(calm()).toBeUndefined();
  });
  it("a channel that never opens holds it for twenty seconds, no longer", async () => {
    heard["loadstart"]!();
    let on = false;
    void Promise.resolve(calm()).then(() => { on = true; });
    await vi.advanceTimersByTimeAsync(20_000);
    expect(on).toBe(true);
    expect(calm()).toBeUndefined();
  });
});
