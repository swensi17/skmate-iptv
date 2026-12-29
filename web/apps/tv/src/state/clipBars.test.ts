import { expect, it } from "vitest";
import { bandsOf, growOf } from "./clipBars";
import { leaveAt } from "../views/FilmTrailer";
import { edgeZoom } from "../views/PlayerChrome";

const frame = (lit: (x: number, y: number) => boolean) => { const a = new Uint8Array(480 * 360 * 4); for (let y = 0; y < 360; y++) for (let x = 0; x < 480; x++) if (lit(x, y)) a[(y * 480 + x) * 4] = 200; return a; };

it("a wide film in a 16:9 clip grows past its bands, a full one stays", () => {
  const wide = bandsOf(frame((_, y) => y >= 79 && y < 281)), full = bandsOf(frame((_, y) => y >= 45 && y < 315));
  expect(growOf([wide])).toBeCloseTo((270 / 202) * 1.015, 2);
  expect(growOf([full])).toBe(1);
  expect(growOf([wide, full])).toBe(1); // a dark scene is no band
});
it("an old film's bands at the sides, black frames and frames that did not come", () => {
  expect(growOf([bandsOf(frame((x, y) => x >= 60 && x < 420 && y >= 45 && y < 315))])).toBeCloseTo((480 / 360) * 1.015, 2);
  expect(bandsOf(frame(() => false))).toBeNull();
  expect(growOf([null, null])).toBe(1);
});
it("the trailer leaves before YouTube's cards", () => {
  expect(leaveAt(150)).toBe(129);
  expect(leaveAt(30)).toBe(21);
  expect(leaveAt(0)).toBe(Infinity);
});
it("only thin bands go under the edges of a window", () => {
  expect(edgeZoom({ w: 1920, h: 1080 }, { w: 1728, h: 903 })).toBeCloseTo(1.077, 2);
  expect(edgeZoom({ w: 1920, h: 1080 }, { w: 1920, h: 1080 })).toBe(1);
  expect(edgeZoom({ w: 640, h: 480 }, { w: 1920, h: 1080 })).toBe(1);
});
