import { logoGate } from "@skmate/ui";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { kinoKeys as keysOf, MAKE, ROW_AIR, SHIFT, SHIFT_MS, STEP } from "./kinoKeys";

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

describe("the short move of the page to its row", () => {
  let motion: string | null = null;
  beforeEach(() => { vi.useFakeTimers(); motion = null; vi.stubGlobal("document", { documentElement: { getAttribute: () => motion } }); });
  afterEach(() => { vi.runAllTimers(); vi.useRealTimers(); vi.unstubAllGlobals(); });
  const rows = Array.from({ length: 6 }, (_, i) => ({ offsetTop: i * 400 }));
  const stand = () => {
    const cancel = vi.fn(), animate = vi.fn((_: Keyframe[], __: KeyframeAnimationOptions) => ({ cancel }));
    const page = { scrollTop: 0, offsetTop: 0, animate, ...marks() } as unknown as HTMLElement, keys = keysOf(() => page, () => false);
    const go = (code: number, to: number, repeat = false) => { keys.onKeyDown(press(code, repeat)); keys.onFocusIn({ target: { closest: () => rows[to] } } as unknown as FocusEvent); vi.runAllTimers(); };
    return { go, animate, cancel };
  };

  it("goes the way of the arrow by transform alone, and is short", () => {
    const { go, animate } = stand();
    go(40, 2); go(38, 1);
    expect(animate.mock.calls.map((c) => c[0])).toEqual([SHIFT, -SHIFT].map((px) => [{ transform: `translateY(${px}px)` }, { transform: "none" }]));
    expect(SHIFT_MS).toBeLessThanOrEqual(180);
  });
  it("is ended by the next press and by a held arrow, which has none", () => {
    const { go, animate, cancel } = stand();
    go(40, 1); go(40, 2);
    expect(cancel).toHaveBeenCalledTimes(1);
    go(40, 3, true); go(40, 4, true);
    expect(cancel).toHaveBeenCalledTimes(2);
    expect(animate).toHaveBeenCalledTimes(2);
  });
  it("is not made where the page did not move, nor once the TV is found too slow for it", () => {
    const { go, animate } = stand();
    go(40, 0);
    motion = "off";
    go(40, 1);
    expect(animate).not.toHaveBeenCalled();
  });
});

describe("an arrow from card to card", () => {
  /** Rows 400 px high, cards 200 wide; the page is scrolled so that row [top] stands under its edge, all above it out of sight. */
  const hall = (made: readonly number[], top: number) => {
    const log: string[] = [];
    interface El { row: number; name: string }
    const rows: Array<Record<string, unknown>> = made.map((n, i) => {
      const cards: unknown[] = [];
      const fill = (count: number) => { for (let c = 0; c < count; c++) cards.push({ row: i, name: `${i}:${c}`, focus: () => { log.push(`${i}:${c}`); (document as unknown as { activeElement: unknown }).activeElement = cards[c]; }, closest: (q: string) => (q === ".kn-card" ? cards[c] : rows[i]), getBoundingClientRect: () => ({ left: 40 + c * 220, top: 240 + (i - top) * 400, width: 200, height: 330 }) }); };
      fill(n);
      return { classList: { contains: () => true }, querySelectorAll: () => cards, dispatchEvent: (e: Event) => { log.push(e.type); void Promise.resolve().then(() => fill(5)); return true; }, cards };
    });
    rows.forEach((r, i) => { r.previousElementSibling = rows[i - 1] ?? null; r.nextElementSibling = rows[i + 1] ?? null; });
    const keys = keysOf(() => null, () => false), on = { stop: vi.fn() };
    const go = (code: number, from: string) => { const [r, c] = from.split(":").map(Number) as [number, number], el = (rows[r]!.cards as El[])[c]; (document as unknown as { activeElement: unknown }).activeElement = el; keys.onKeyDown({ keyCode: code, repeat: false, target: el, preventDefault: () => undefined, stopPropagation: on.stop } as unknown as KeyboardEvent); return log.splice(0).join(" "); };
    return { go, stop: on.stop, log };
  };
  beforeEach(() => { vi.stubGlobal("document", { activeElement: null, documentElement: { getAttribute: () => null } }); });
  afterEach(() => { vi.unstubAllGlobals(); });

  it("▲ goes to the row above from every column, though that row is out of sight: never to the search field", () => {
    const { go, stop } = hall([5, 5, 5], 1);
    expect([0, 1, 2, 3, 4].map((c) => go(38, `1:${c}`))).toEqual(["0:0", "0:1", "0:2", "0:3", "0:4"]);
    expect(go(40, "1:3")).toBe("2:3");
    expect(stop).toHaveBeenCalledTimes(6);
  });
  it("goes to the last card of a shorter row, and along its own row", () => {
    const { go } = hall([2, 5], 1);
    expect([go(38, "1:4"), go(39, "1:1"), go(37, "1:1")]).toEqual(["0:1", "1:2", "1:0"]);
  });
  it("leaves the rows at their ends as before", () => {
    const { go, stop } = hall([5, 5], 0);
    expect([go(38, "0:1"), go(40, "1:1"), go(37, "0:0")]).toEqual(["", "", ""]);
    expect(stop).not.toHaveBeenCalled();
  });
  it("is not lost on a row whose cards were let go: they are made and it goes there", async () => {
    const { go, log } = hall([0, 5], 1);
    expect(go(38, "1:2")).toBe(MAKE);
    await new Promise((r) => setTimeout(r, 5));
    expect(log).toEqual(["0:2"]);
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
