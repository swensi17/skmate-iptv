import { logoGate } from "@skmate/ui";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { kinoKeys } from "./kinoKeys";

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
