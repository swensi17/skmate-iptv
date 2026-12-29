import { describe, expect, it } from "vitest";
import { refuseSpeed, setVodSpeed, speedHolds, speedOffered, vodSpeed } from "./speed";

describe("the speed of a film", () => {
  it("holds for the whole series and not for the next film", () => {
    setVodSpeed("p:series:1", 1.5);
    expect(vodSpeed("p:series:1")).toBe(1.5);
    expect(vodSpeed("p:movie:2")).toBe(1);
    setVodSpeed("p:series:1", 1);
    expect(vodSpeed("p:series:1")).toBe(1);
  });
  it("is offered only where the player can do it", () => {
    expect(speedOffered("native", 60_000)).toBe(true);
    expect(speedOffered("hlsjs", 60_000)).toBe(true);
    expect(speedOffered("avplay", 60_000)).toBe(false);
    expect(speedOffered(null, 60_000)).toBe(false);
    expect(speedOffered("native", 0)).toBe(false); // no length: a live stream
    refuseSpeed("native");
    expect(speedOffered("native", 60_000)).toBe(false);
  });
  it("tells a decoder that takes the number and plays on at its own", () => {
    expect(speedHolds(2, 7_800, 4_000)).toBe(true);
    expect(speedHolds(2, 4_050, 4_000)).toBe(false);
    expect(speedHolds(1.25, 4_900, 4_000)).toBe(true);
    expect(speedHolds(1.25, 4_000, 4_000)).toBe(false);
    expect(speedHolds(0.5, 2_100, 4_000)).toBe(true);
    expect(speedHolds(1, 0, 4_000)).toBe(true);
  });
});
