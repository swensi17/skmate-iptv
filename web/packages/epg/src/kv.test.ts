import { afterEach, describe, expect, it, vi } from "vitest";
import { openGuideKv, noRoom } from "./kv";

/** An IndexedDB that answers [after] ms, as a busy TV does at its start. */
function slowDb(after: number) {
  return {
    open() {
      const req: Record<string, unknown> = {};
      setTimeout(() => { req.result = { close() {}, objectStoreNames: { contains: () => true } }; (req.onsuccess as () => void)(); }, after);
      return req;
    },
  };
}

describe("openGuideKv", () => {
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

  it("waits for a slow TV's store instead of keeping the guide in memory", async () => {
    vi.useFakeTimers();
    vi.stubGlobal("indexedDB", slowDb(9000));
    const opened = openGuideKv();
    await vi.advanceTimersByTimeAsync(9000);
    expect((await opened)?.persistent).toBe(true);
  });

  it("gives up on a store that never answers", async () => {
    vi.useFakeTimers();
    vi.stubGlobal("indexedDB", slowDb(60_000));
    const opened = openGuideKv();
    await vi.advanceTimersByTimeAsync(20_000);
    expect(await opened).toBeNull();
  });
});

describe("a store made anew", () => {
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

  it("stays closed until the engine has given its room back (#4851)", async () => {
    vi.useFakeTimers();
    let open = 0, closedAt = -1, waited = -1;
    vi.stubGlobal("indexedDB", {
      open() {
        if (closedAt >= 0 && waited < 0) waited = Date.now() - closedAt;
        const req: Record<string, unknown> = {};
        open++;
        setTimeout(() => { req.result = { close() { open--; closedAt = Date.now(); }, objectStoreNames: { contains: () => true } }; (req.onsuccess as () => void)(); }, 1);
        return req;
      },
      deleteDatabase() { const req: Record<string, unknown> = {}; expect(open).toBe(0); setTimeout(() => (req.onsuccess as () => void)(), 1); return req; },
    });
    const opening = openGuideKv();
    await vi.advanceTimersByTimeAsync(2_100);
    const kv = await opening;
    const made = kv?.reset?.();
    await vi.advanceTimersByTimeAsync(10_000);
    await made;
    expect(waited).toBeGreaterThan(2_000);
    expect(open).toBe(1);
  });
});

describe("room for the guide", () => {
  it("is short when a second copy would not fit beside what is taken", () => {
    expect(noRoom({ usage: 13_719_740, quota: 13_228_550 })).toBe(true); // a Samsung of 2019, not one row stored
    expect(noRoom({ usage: 7_123, quota: 13_228_550 })).toBe(false);
    expect(noRoom(null)).toBe(false);
  });
});
