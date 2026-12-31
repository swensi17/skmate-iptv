import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { whenNear, whileNear } from "./whenNear";

/** A page 1000 px high, scrolled by [at]; an element [top] px down it. */
function page(top: number) {
  const root = Object.assign(new EventTarget(), { at: 0, getBoundingClientRect: () => ({ top: 0, bottom: 1000 }) });
  const el = { getBoundingClientRect: () => ({ top: top - root.at, bottom: top - root.at + 300 }) };
  return { root, el: el as unknown as Element, scroll: (to: number) => { root.at = to; root.dispatchEvent(new Event("scroll")); vi.advanceTimersByTime(200); } };
}

describe("a row on a TV without IntersectionObserver", () => {
  beforeEach(() => { vi.useFakeTimers(); vi.stubGlobal("IntersectionObserver", undefined); });
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

  it("is drawn at once near the window, a far one when the page comes to it, and only once", () => {
    const first = vi.fn(), far = vi.fn(), a = page(1200), b = page(5000);
    whenNear(a.el, a.root as unknown as Element, 700, first);
    whenNear(b.el, b.root as unknown as Element, 700, far);
    vi.advanceTimersByTime(10);
    expect(first).toHaveBeenCalledTimes(1);
    b.scroll(2000);
    expect(far).not.toHaveBeenCalled();
    b.scroll(3400);
    b.scroll(3500);
    expect(far).toHaveBeenCalledTimes(1);
  });
  it("is told of each time it comes near and leaves", () => {
    const said: boolean[] = [], a = page(5000);
    whileNear(a.el, a.root as unknown as Element, 700, (on) => said.push(on));
    vi.advanceTimersByTime(10);
    for (const at of [3000, 4000, 4500, 9000, 4500]) a.scroll(at);
    expect(said).toEqual([false, true, false, true]);
  });
  it("says nothing once it is let go", () => {
    const near = vi.fn(), a = page(5000);
    whenNear(a.el, a.root as unknown as Element, 700, near)();
    a.scroll(4500);
    expect(near).not.toHaveBeenCalled();
  });
});
