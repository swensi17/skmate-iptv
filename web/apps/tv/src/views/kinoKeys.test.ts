import { logoGate } from "@skmate/ui";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { kinoKeys as keysOf, ROW_AIR, STEP } from "./kinoKeys";

const kinoKeys = () => keysOf(() => null, () => false);
const press = (keyCode: number, repeat = false) => ({ keyCode, repeat }) as KeyboardEvent;

describe("the pictures of the library under a held arrow", () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.runAllTimers(); vi.useRealTimers(); });
  const asked = (src: string) => { const go = vi.fn(); logoGate.request(src, go); return go; };

  it("wait while an arrow is held or the wheel turns, sideways too, and come once it stops", () => {
    const keys = kinoKeys();
    for (const move of [() => keys.onKeyDown(press(39, true)), () => keys.onKeyDown(press(40, true)), () => keys.onWheel()]) {
      move();
      const go = asked(`http://x.example/${Math.random()}.jpg`);
      expect(go).not.toHaveBeenCalled();
      vi.advanceTimersByTime(300);
      expect(go).toHaveBeenCalledTimes(1);
    }
  });
  it("are not held back by a single press or by another key", () => {
    const keys = kinoKeys();
    keys.onKeyDown(press(40));
    keys.onKeyDown(press(13, true));
    expect(asked("http://x.example/one.jpg")).toHaveBeenCalledTimes(1);
  });
});

const marks = () => { const on = new Set<string>(); return { hasAttribute: (k: string) => on.has(k), setAttribute: (k: string) => { on.add(k); }, removeAttribute: (k: string) => { on.delete(k); } }; };
describe("the frame of the card", () => {
  it("comes by a step for a press, at once under a held arrow, and by a step again after it", () => {
    vi.useFakeTimers();
    const page = marks(), keys = keysOf(() => page as unknown as HTMLElement, () => false), on = (code: number, repeat = false) => { keys.onKeyDown(press(code, repeat)); return page.hasAttribute(STEP); };
    expect([on(39), on(39, true), on(39, true), on(40), on(13, true)]).toEqual([true, false, false, true, true]);
    vi.runAllTimers(); vi.useRealTimers();
  });
});

describe("the step of the page from row to row", () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.runAllTimers(); vi.useRealTimers(); });
  /** Rows of one height under a head of 190 px, as the page lays them: their places count the head. */
  const HEAD = 190, HIGH = 400;
  const rows = Array.from({ length: 6 }, (_, i) => ({ offsetTop: HEAD + i * HIGH }));
  const card = (i: number | null) => ({ target: { closest: () => (i === null ? null : rows[i]) } }) as unknown as FocusEvent;
  const stand = (flat = false) => {
    const page = { scrollTop: 0, offsetTop: HEAD, ...marks() } as unknown as HTMLElement, keys = keysOf(() => page, () => flat);
    /** An arrow and the focus it moves, in one press. */
    const go = (keyCode: number, to: number | null) => { keys.onKeyDown(press(keyCode)); keys.onFocusIn(card(to)); vi.runAllTimers(); return page.scrollTop; };
    return { page, keys, go };
  };

  it("is the same for every row, down and up, and the first row stands at the very top", () => {
    const { go } = stand();
    const down = [0, 1, 2, 3].map((i) => go(40, i));
    expect(down).toEqual([0, HIGH - ROW_AIR, 2 * HIGH - ROW_AIR, 3 * HIGH - ROW_AIR]);
    expect([2, 1, 0].map((i) => go(38, i))).toEqual([2 * HIGH - ROW_AIR, HIGH - ROW_AIR, 0]);
  });
  it("is made by ▲ ▼ alone: the mouse, ◀ ▶, the way back and a card of the same row leave the page where it is", () => {
    const { page, keys, go } = stand();
    go(40, 1);
    page.scrollTop = 333;
    expect(go(39, 1)).toBe(333);
    expect(go(40, 1)).toBe(333);
    keys.onFocusIn(card(3));
    expect(page.scrollTop).toBe(333);
    expect(go(37, 4)).toBe(333);
  });
  it("counts from the filters again, and is not made on a phone", () => {
    const { page, go } = stand();
    go(40, 0);
    go(38, null);
    page.scrollTop = 90;
    expect(go(40, 0)).toBe(0);
    expect(stand(true).go(40, 3)).toBe(0);
  });
});

describe("the place kept for a row of wide cards", () => {
  it("is as high as the row: the page did not shift by 12 px as each was filled in", async () => {
    const { readFileSync } = await import("node:fs");
    const css = readFileSync(new URL("./kino.css", import.meta.url), "utf8");
    const px = (re: RegExp) => Number(re.exec(css)?.[1]);
    const strip = px(/\.kn-row\.kn-w \.kn-strip \{ min-height: (\d+)px/), pic = px(/\.kn-card\.kn-w \.kn-pic \{ height: (\d+)px/);
    // The picture, 8 px above and below, and two lines of text under it (72.4 px at the usual size).
    expect(strip).toBeGreaterThanOrEqual(pic + 16 + 72);
    expect(strip).toBeLessThan(pic + 16 + 74);
  });
});
