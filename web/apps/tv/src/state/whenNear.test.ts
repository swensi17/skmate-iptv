import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { whenFar, whenNear } from "./whenNear";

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
  it("is told to go once it is left far behind", () => {
    const far = vi.fn(), a = page(100);
    whenFar(a.el, a.root as unknown as Element, 1600, far);
    a.scroll(1500);
    expect(far).not.toHaveBeenCalled();
    a.scroll(2100);
    a.scroll(2200);
    expect(far).toHaveBeenCalledTimes(1);
  });
  it("says nothing once it is let go", () => {
    const near = vi.fn(), a = page(5000);
    whenNear(a.el, a.root as unknown as Element, 700, near)();
    a.scroll(4500);
    expect(near).not.toHaveBeenCalled();
  });
});
