import { describe, expect, it } from "vitest";
import { reaches } from "./usePlayback";

const ranges = (...r: Array<[number, number]>) => ({ length: r.length, start: (i: number) => r[i]![0], end: (i: number) => r[i]![1] });

describe("a recording opened again", () => {
  it("is wound only to a place the player can really reach", () => {
    expect(reaches(ranges([0, 3600]), 1200)).toBe(true); // an HLS recording: all of it
    expect(reaches(ranges([0, 12]), 1200)).toBe(false); // a raw stream: what has come so far
    expect(reaches(ranges(), 1200)).toBe(false);
    expect(reaches(ranges([0, 5], [1000, 1300]), 1200)).toBe(true);
  });
});
