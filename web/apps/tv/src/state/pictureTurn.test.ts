import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createLogoGate } from "@skmate/ui";
import { createIdlePictures, createPictureTurn, IDLE_MS } from "./pictureTurn";

describe("the pictures of a row that stays made", () => {
  const gate = () => createLogoGate({ set: () => 0, clear: () => undefined }, 220, 1);

  it("leave the queue while the row is far, and the row that is looked at loads first", () => {
    const all = gate(), far = createPictureTurn(all), here = createPictureTurn(all), log: string[] = [];
    all.request("busy", () => undefined);
    ["a", "b"].forEach((x) => far.request(x, () => log.push(x)));
    far.set(false);
    here.request("c", () => log.push("c"));
    all.done("busy"); all.done("c");
    expect(log).toEqual(["c"]);
    far.set(true);
    all.done("a"); all.done("b");
    expect(log).toEqual(["c", "a", "b"]);
  });
  it("one that has begun is loaded to its end, one of a card that is gone is not asked for", () => {
    const all = gate(), row = createPictureTurn(all), first = vi.fn(), gone = vi.fn();
    row.request("a", first);
    const cancel = row.request("b", gone);
    row.set(false); cancel(); row.set(true);
    all.done("a");
    expect(first).toHaveBeenCalledTimes(1);
    expect(gone).not.toHaveBeenCalled();
  });
  it("one asked for in a far row waits for the row", () => {
    const row = createPictureTurn(gate()), go = vi.fn();
    row.set(false);
    row.request("a", go);
    expect(go).not.toHaveBeenCalled();
    row.set(true);
    expect(go).toHaveBeenCalledTimes(1);
  });
});

describe("the pictures of far rows", () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.useRealTimers(); });
  /** Three rows left behind, 1000, 2000 and 3000 px over the window; every picture comes at once unless [stuck]. */
  const stand = () => {
    let held = false, stuck = false;
    const log: string[] = [], page = { scrollTop: 0, getBoundingClientRect: () => ({ top: 0, bottom: 900 }) } as unknown as HTMLElement;
    const idle = createIdlePictures(() => held), all = { request: (src: string, go: () => void) => { if (!stuck) { log.push(src); go(); } return () => undefined; } };
    const rows = [3, 1, 2].map((n) => {
      const turn = createPictureTurn(all, idle.asked);
      idle.add({ getBoundingClientRect: () => ({ top: -n * 1000 - 300, bottom: -n * 1000 }) } as unknown as HTMLElement, page, turn);
      turn.set(false);
      turn.request(`row${n}`, () => undefined);
      return turn;
    });
    return { log, page, rows, hold: (v: boolean) => { held = v; }, stick: (v: boolean) => { stuck = v; } };
  };

  it("load once the page stands, the nearest row first", () => {
    const { log } = stand();
    vi.advanceTimersByTime(IDLE_MS);
    expect(log).toEqual([]);
    vi.advanceTimersByTime(2000);
    expect(log).toEqual(["row1", "row2", "row3"]);
    expect(vi.getTimerCount()).toBe(0);
  });
  it("wait while an arrow is held or the page moves, and are taken back once it does", () => {
    const x = stand();
    x.hold(true);
    vi.advanceTimersByTime(3000);
    x.hold(false);
    for (let i = 0; i < 20; i++) { x.page.scrollTop += 400; vi.advanceTimersByTime(200); }
    expect(x.log).toEqual([]);
    x.stick(true);
    vi.advanceTimersByTime(1000);
    x.page.scrollTop += 400;
    vi.advanceTimersByTime(100);
    x.stick(false);
    vi.advanceTimersByTime(100);
    expect(x.log).toEqual([]);
  });
});
