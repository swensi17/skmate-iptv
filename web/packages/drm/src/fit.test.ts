import { describe, expect, it } from "vitest";
import { fitAll, type Place } from "./fit";
import { LINES } from "./prefs";

const SIZES: Array<[number, number]> = [[3840, 2160], [1920, 1080], [1280, 720], [1024, 576], [960, 540], [1280, 526], [915, 412], [412, 915], [360, 640], [768, 1024]];
const inside = (p: Place, w: number, h: number) => p.x >= 0 && p.y >= 0 && p.w > 0 && p.h > 0 && p.x + p.w <= w && p.y + p.h <= h;
const apart = (a: Place, b: Place) => a.x + a.w <= b.x || b.x + b.w <= a.x || a.y + a.h <= b.y || b.y + b.h <= a.y;

describe("the places", () => {
  for (const [w, h] of SIZES) {
    it(`nothing is cut and nothing overlaps at ${w}x${h}`, () => {
      for (const text of [0.6, 1, 1.2, 1.4, 1.82]) for (const lines of LINES) for (const window of [false, true]) for (const side of ["left", "right"] as const) for (const feet of [1, 2]) for (const big of window ? [0, 1, 2] : [0]) {
        const em = fitAll({ w, h, text, lines, window, side }, 0).em;
        const foot = Math.round((0.36 + 1.5 * feet) * em);
        const f = fitAll({ w, h, text, lines, window, side, big }, foot);
        const what = `${w}x${h} text ${text} lines ${lines} window ${window} big ${big} feet ${feet}`;
        expect(f.list.h, what).toBe(f.rows * f.row);
        expect(f.rows, what).toBeGreaterThanOrEqual(3);
        expect(f.row, what).toBeGreaterThanOrEqual(Math.min(w, h) < 500 ? 22 : 19);
        const all = [f.list, f.side].concat(f.box ? [f.box] : []);
        // The line of keys stands 0.3 em over the edge and is never reached.
        // A card over the picture stands beside the keys, not over them: it may go to the foot of the screen.
        const card = f.column !== null, a = f.across;
        all.forEach((p) => expect(inside(p, w, card && p === f.side ? h : h - foot - 0.3 * em), what).toBe(true));
        if (card) expect(f.side.x >= a.x + a.w || f.side.x + f.side.w <= a.x, what).toBe(true);
        all.forEach((p, i) => all.slice(i + 1).forEach((q) => expect(apart(p, q), what).toBe(true)));
        // Room for a heading, its time and a line of the story at least.
        expect(f.side.h, what).toBeGreaterThanOrEqual(3.4 * em);
        if (!f.tall && window) expect(f.list.y + f.list.h, what).toBe(f.side.y + f.side.h);
      }
    });
  }
  it("keeps the usual screen as it was: eighteen rows on a TV", () => {
    for (const [w, h] of [[1920, 1080], [1280, 720]] as const) expect(fitAll({ w, h, text: 1, lines: 18, window: false, side: "left" }, Math.round((1.86 * h) / 45)).rows).toBe(18);
  });
  it("holds every number of rows the viewer may ask for on a TV, and on an Android one, which says 960x540", () => {
    for (const [w, h] of [[1920, 1080], [1280, 720], [960, 540]] as const) for (const lines of LINES) expect(fitAll({ w, h, text: 1, lines, window: false, side: "left" }, Math.round((1.86 * h) / 45)).rows).toBe(lines);
  });
  it("gives the window beside a list the size chosen in the app (#5787)", () => {
    const [a, b, c] = [0, 1, 2].map((big) => fitAll({ w: 1920, h: 1080, text: 1, lines: 18, window: true, side: "left", big }, 45).box!.w) as [number, number, number];
    expect(a).toBeGreaterThan(700); expect(b).toBeGreaterThan(a + 80); expect(c).toBeGreaterThan(b + 80);
  });
  it("shows the number chosen in the app at any text size it has room for (#5976: 15 at 120 % gave 13)", () => {
    const rows = (lines: number, text: number, exact: boolean) => fitAll({ w: 1920, h: 1080, text, lines, exact, window: false, side: "left" }, 45).rows;
    expect(rows(15, 1.2, false)).toBe(13);
    for (const lines of [5, 7, 10, 15]) for (const text of [0.6, 1, 1.2, 1.4]) expect(rows(lines, text, true), `${lines} at ${text}`).toBe(lines);
  });
  it("gives larger letters fewer rows", () => {
    const at = (text: number) => fitAll({ w: 1920, h: 1080, text, lines: 18, window: false, side: "left" }, 45);
    expect(at(1.4).rows).toBeLessThan(at(1).rows);
    expect(at(1.4).row).toBeGreaterThan(at(1).row);
  });
});
