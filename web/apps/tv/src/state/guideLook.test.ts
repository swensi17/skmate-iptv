import { describe, expect, it } from "vitest";
import { channelsLook, LOOKS, lookOf, looksFor, withLook } from "./guideLook";
import { DEFAULTS, type Settings } from "./settings";

const at = (x: Partial<Settings>): Settings => ({ ...DEFAULTS, ...x });

describe("guide look", () => {
  it("is the list until something is chosen", () => expect(lookOf(DEFAULTS)).toBe("list"));
  it("reads what was chosen before the switch", () => {
    expect(lookOf(at({ liveOpensIn: "guide", threeColumns: true }))).toBe("grid");
    expect(lookOf(at({ threeColumns: true, channelView: "tiles" }))).toBe("columns");
    expect(lookOf(at({ channelView: "tiles" }))).toBe("tiles");
    expect(lookOf(at({ channelView: "compact" }))).toBe("list");
  });
  it("keeps every look it is given", () => {
    for (const from of LOOKS) for (const to of LOOKS) expect(lookOf(withLook(withLook(DEFAULTS, from), to)), `${from} > ${to}`).toBe(to);
  });
  it("gives the short rows back after the tiles", () => {
    const tiles = withLook(at({ channelView: "compact" }), "tiles");
    expect(withLook(withLook(tiles, "tiles"), "list").channelView).toBe("compact");
    expect(withLook(tiles, "columns").channelView).toBe("compact");
  });
  it("leaves the channels alone under the grid", () => {
    const s = withLook(at({ channelView: "tiles" }), "grid");
    expect([s.channelView, s.threeColumns, channelsLook(s)]).toEqual(["tiles", false, "tiles"]);
  });
  it("offers no columns on a narrow screen and shows the list for them", () => {
    expect(looksFor(true)).toEqual(["tiles", "list", "grid"]);
    expect(looksFor(false)).toEqual(LOOKS);
    expect(lookOf(at({ threeColumns: true }), true)).toBe("list");
    expect(lookOf(at({ threeColumns: true, channelView: "tiles" }), true)).toBe("tiles");
  });
});
