import { describe, expect, it, vi } from "vitest";
import { goBackTo, rollbackTarget } from "./rollback";

const win = { __skmateShell: {}, __SKMATE_EMBEDDED__: { build: 100, version: "2.9.5" } };
function storeWith(state: unknown) {
  let v = JSON.stringify(state);
  return { getItem: () => v, setItem: (_: string, x: string) => { v = x; }, read: () => JSON.parse(v) };
}

describe("rollbackTarget", () => {
  it("goes to the build kept before the update and never takes the left one again", () => {
    const store = storeWith({ current: { build: 300, version: "2.9.11" }, previous: { build: 200, version: "2.9.10" }, candidate: null, tries: 0, bad: [] });
    const reload = vi.fn();
    const back = rollbackTarget(300, win, store, reload)!;
    expect(back.version).toBe("2.9.10");
    back.apply();
    expect(store.read()).toMatchObject({ current: { build: 200 }, previous: null, bad: [300] });
    expect(reload).toHaveBeenCalled();
  });

  it("falls to the package's own build when no other is kept", () => {
    const store = storeWith({ current: { build: 300, version: "2.9.11" }, previous: null, candidate: null, tries: 0, bad: [] });
    const back = rollbackTarget(300, win, store, () => undefined)!;
    expect(back.version).toBe("2.9.5");
    back.apply();
    expect(store.read().current).toBeNull();
  });

  it("starts a past release that was fetched, and lifts what was held against it", () => {
    const store = storeWith({ current: { build: 300, version: "2.9.20" }, previous: { build: 300, version: "2.9.20" }, candidate: null, tries: 0, bad: [250] });
    const reload = vi.fn();
    expect(goBackTo({ build: 250, version: "2.9.19" }, 300, false, store, reload)).toBe(true);
    expect(store.read()).toEqual({ current: { build: 250, version: "2.9.19" }, previous: null, candidate: null, tries: 0, bad: [300] });
    expect(reload).toHaveBeenCalled();
  });

  it("starts the package's own build on demand, whatever else is kept", () => {
    const store = storeWith({ current: { build: 300, version: "2.9.20" }, previous: { build: 200, version: "2.9.10" }, candidate: null, tries: 0, bad: [] });
    expect(goBackTo(null, 300, false, store, () => undefined)).toBe(true);
    expect(store.read()).toMatchObject({ current: null, previous: null, bad: [300] });
  });

  it("offers nothing while the package's own build runs, or in a browser", () => {
    const store = storeWith({ current: null, previous: null, candidate: null, tries: 0, bad: [] });
    expect(rollbackTarget(100, win, store)).toBeNull();
    expect(rollbackTarget(300, {}, store)).toBeNull();
  });
});
