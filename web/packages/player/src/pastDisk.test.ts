import { describe, expect, it } from "vitest";
import { pastDisk } from "./engines/hls";

describe("live pieces stay off the TV's disk (skmate-tv #2)", () => {
  const live = (l: number) => (l === 0 ? true : l === 1 ? false : undefined);
  const piece = (level: number, type = "main") => ({ frag: { level, type } });
  it("a piece of a live channel is not written to the disk cache", () => expect(pastDisk(piece(0), false, live)).toBe(true));
  it("a recording, winding back, a playlist and a level not read yet are cached as before", () => {
    expect(pastDisk(piece(1), false, live)).toBe(false);
    expect(pastDisk(piece(0), true, live)).toBe(false);
    expect(pastDisk({}, false, live)).toBe(false);
    expect(pastDisk(piece(2), false, live)).toBe(false);
  });
});
