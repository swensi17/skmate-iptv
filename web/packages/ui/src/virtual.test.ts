import { describe, expect, it } from "vitest";
import { centerTop, clampIndex, follows, keepInside, pastEnd, revealTop, visibleWindow, wheelTop } from "./virtual";

describe("visibleWindow", () => {
  it("draws the viewport plus a buffer, never the whole list", () => {
    const w = visibleWindow(0, 840, 84, 3163);
    expect(w).toEqual({ first: 0, last: 13 });
    const mid = visibleWindow(84 * 1000, 840, 84, 3163);
    expect(mid.last - mid.first).toBeLessThan(20);
    expect(mid.first).toBe(997);
  });
  it("stops at the end and handles an empty list", () => {
    expect(visibleWindow(84 * 3150, 840, 84, 3163).last).toBe(3162);
    expect(visibleWindow(0, 840, 84, 0)).toEqual({ first: 0, last: -1 });
  });
});

describe("revealTop", () => {
  it("does not move when the row is already visible", () => {
    expect(revealTop(0, 5, 84, 840, 100)).toBe(0);
  });
  it("scrolls the least amount to show a row below or above", () => {
    expect(revealTop(0, 10, 84, 840, 100)).toBe(84);
    expect(revealTop(840, 5, 84, 840, 100)).toBe(420);
  });
  it("keeps a row of room ahead when asked (Android's edge scroll)", () => {
    expect(revealTop(0, 9, 100, 786, 1370, 1)).toBe(400); // row 9 ends at 1000, one row of room: 1100 minus the view, on a whole row
    expect(revealTop(500, 5, 100, 786, 1370, 1)).toBe(400); // row 5 starts at 500, one row of room above it
    expect(revealTop(0, 3, 100, 786, 1370, 1)).toBe(0); // already in view with room
  });
  it("stays inside the list", () => {
    expect(revealTop(0, 99, 84, 840, 100)).toBe(100 * 84 - 840);
    expect(revealTop(0, 0, 84, 840, 3)).toBe(0);
  });
});

describe("clampIndex", () => {
  it("moves by a page and stops at the ends", () => {
    expect(clampIndex(5, 10, 100)).toBe(15);
    expect(clampIndex(95, 10, 100)).toBe(99);
    expect(clampIndex(3, -10, 100)).toBe(0);
  });
});

describe("centerTop", () => {
  it("puts the row in the middle, on a whole row", () => {
    const top = centerTop(50, 84, 840, 100);
    expect(top % 84).toBe(0);
    expect(Math.abs(top - (50 * 84 - (840 - 84) / 2))).toBeLessThanOrEqual(42);
  });
  it("stays inside the list at both ends", () => {
    expect(centerTop(0, 84, 840, 100)).toBe(0);
    expect(centerTop(2, 84, 840, 100)).toBe(0);
    expect(centerTop(99, 84, 840, 100)).toBe(100 * 84 - 840);
  });
  it("is zero when the list is shorter than the viewport", () => {
    expect(centerTop(3, 84, 840, 5)).toBe(0);
  });
});

it("keeps a list that became shorter on its rows", () => {
  expect(keepInside(900, 100, 500, 3)).toBe(0);
  expect(keepInside(900, 100, 500, 10)).toBe(500);
  expect(keepInside(200, 100, 500, 10)).toBe(200);
});

describe("wheelTop", () => {
  it("always shows whole rows, whatever the wheel's step", () => {
    for (const delta of [120, -120, 100, 53, 4, -7]) {
      let at = 92 * 20, top = at;
      for (let i = 0; i < 40; i++) { ({ at, top } = wheelTop(at, delta, 92, 828, 60)); expect(top % 92).toBe(0); }
    }
  });
  it("adds small turns up and keeps to the list's ends", () => {
    let w = { at: 0, top: 0 };
    for (let i = 0; i < 23; i++) w = wheelTop(w.at, 4, 92, 828, 60);
    expect(w.top).toBe(92);
    expect(wheelTop(0, -120, 92, 828, 60)).toEqual({ at: 0, top: 0 });
    expect(wheelTop(92 * 51, 120, 92, 828, 60).top).toBe(92 * 51);
  });
  it("a list cut at the bottom edge still ends on its last row", () => {
    expect(wheelTop(92 * 50, 500, 92, 850, 60).top).toBe(92 * 60 - 850);
  });
});

it("a held key moves the list without a slide, however slow the TV; a single press slides", () => {
  expect(follows(true, 900)).toBe(true);
  expect(follows(false, 100)).toBe(true);
  expect(follows(false, 400)).toBe(false);
});

describe("past an end of a list", () => {
  const how = (held: boolean, wrap: boolean, above: boolean) => ({ held, wrap, above });
  it("a press of up on the first row goes to the buttons above, a held one round to the last (4PDA 28.12)", () => {
    expect(pastEnd(0, -1, 40, how(false, true, true))).toBe("leave");
    expect(pastEnd(0, -1, 40, how(true, true, true))).toBe(39);
    expect(pastEnd(0, -1, 40, how(false, false, true))).toBe("leave");
    expect(pastEnd(0, -1, 1, how(true, true, true))).toBe("leave");
  });
  it("down on the last row goes round as before, and a held key stops there", () => {
    expect(pastEnd(39, 1, 40, how(false, true, true))).toBe(0);
    expect(pastEnd(39, 1, 40, how(true, true, true))).toBe("stay");
    expect(pastEnd(39, 1, 40, how(false, false, true))).toBe("leave");
  });
  it("going round chosen in the settings: a press goes round both ways, a held up leads to the buttons (#6183)", () => {
    const chosen = (held: boolean, wrap = true) => ({ ...how(held, wrap, true), chosen: true });
    expect(pastEnd(0, -1, 40, chosen(false))).toBe(39);
    expect(pastEnd(0, -1, 40, chosen(true))).toBe("leave");
    expect(pastEnd(39, 1, 40, chosen(false))).toBe(0);
    expect(pastEnd(0, -1, 40, chosen(false, false))).toBe("leave");
  });
  it("a list with nothing above it goes round both ways on a press", () => {
    expect(pastEnd(0, -1, 40, how(false, true, false))).toBe(39);
    expect(pastEnd(0, -1, 40, how(true, true, false))).toBe("stay");
  });
});
