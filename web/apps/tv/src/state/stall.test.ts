import { describe, expect, it } from "vitest";
import { PausePlace, PictureWatch, reviveWait, stallWait } from "./stall";

describe("a frozen picture", () => {
  it("is opened again every time, each time after a longer wait, up to a minute", () => {
    expect([0, 1, 2, 3, 50].map(stallWait)).toEqual([15_000, 30_000, 60_000, 60_000, 60_000]);
  });
});

describe("a channel that gave up", () => {
  it("is tried soon twice, then every 20 s", () => {
    expect([0, 1, 2, 14].map((n) => reviveWait(n))).toEqual([3_000, 8_000, 20_000, 20_000]);
  });
  it("is asked for more rarely where the server refused it", () => {
    expect([0, 1, 2, 14].map((n) => reviveWait(n, true))).toEqual([8_000, 30_000, 30_000, 30_000]);
  });
});

describe("PictureWatch", () => {
  const run = (looks: Array<[number, boolean?, boolean?]>) => { const w = new PictureWatch(); return looks.map(([at, waiting, paused]) => w.look(at, waiting === true, paused === true)); };

  it("tells a picture that stands with no word, once", () => {
    expect(run([[1], [3], [5], [5], [5], [5], [5], [5]])).toEqual([null, null, null, null, null, null, "frozen", null]);
  });
  it("takes its own word back at the first movement: a clock that goes in big steps", () => {
    expect(run([[1], [3], [5], [5], [5], [5], [5], [5, true], [15, true], [15]]).slice(6)).toEqual(["frozen", null, "moving", null]);
  });
  it("keeps quiet about a TV that counts no time, and about a pause", () => {
    expect(run(Array.from({ length: 10 }, () => [0] as [number]))).toEqual(Array(10).fill(null));
    expect(run([[1], [3], [5], ...Array.from({ length: 8 }, () => [5, false, true] as [number, boolean, boolean])]).every((x) => x === null)).toBe(true);
  });
  it("sees a picture that goes on without a word, not the last movement before the freeze", () => {
    expect(run([[1], [3], [5], [7], [8, true], [8, true], [8, true]]).slice(4)).toEqual([null, null, null]);
    expect(run([[1], [3], [5], [6, true], [6, true], [8, true], [10, true], [12, true]]).slice(3)).toEqual([null, null, null, null, "moving"]);
  });
});

describe("a recording played on after a pause (#5886)", () => {
  const T = 1_000_000;
  it("goes back to its place when the TV began it again", () => {
    const p = new PausePlace();
    p.pause(1800);
    p.play(T);
    expect(p.look(2, T + 3_000)).toBe(1800);
    expect(p.look(2, T + 4_000)).toBeNull(); // told once
  });
  it("is left alone when it goes on, when the viewer winds it, and later on", () => {
    const p = new PausePlace();
    p.pause(1800); p.play(T);
    expect(p.look(1801, T + 1_000)).toBeNull();
    p.forget();
    expect(p.look(5, T + 2_000)).toBeNull();
    p.pause(1800); p.play(T);
    expect(p.look(5, T + 20_000)).toBeNull();
    p.pause(1800);
    expect(p.look(5, T)).toBeNull(); // still paused
  });
});
