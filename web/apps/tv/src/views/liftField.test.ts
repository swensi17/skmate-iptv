import { describe, expect, it, vi } from "vitest";
import { liftBy, liftField } from "./liftField";

describe("поле над клавиатурой телевизора", () => {
  it("a field the keyboard would cover goes over it, one above stays", () => {
    expect(liftBy(500, 590, 1080)).toBe(158);
    expect(liftBy(200, 290, 1080)).toBe(0);
    expect(liftBy(60, 700, 1080)).toBe(36); // never off the top of the screen
  });
  it("the whole window goes up, by the scale of the stage, and comes back", () => {
    vi.stubGlobal("window", { innerHeight: 1080 });
    const box = { className: "st-sheet", offsetHeight: 972, style: { top: "", bottom: "" }, getBoundingClientRect: () => ({ height: 1080 }) };
    const el = { closest: () => box, getBoundingClientRect: () => ({ top: 500, bottom: 590 }) } as unknown as HTMLElement;
    const back = liftField(el, true);
    expect(box.style).toEqual({ top: "-142px", bottom: "142px" });
    back();
    expect(box.style).toEqual({ top: "", bottom: "" });
    box.className = "scrim pe-scrim";
    liftField(el, true)();
    const down = liftField(el, true);
    expect(box.style).toEqual({ top: "-284px", bottom: "" });
    down();
    liftField(el, false); // a computer has keys of its own
    expect(box.style.top).toBe("");
    vi.unstubAllGlobals();
  });
});
