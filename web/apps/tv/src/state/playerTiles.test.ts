import { describe, expect, it } from "vitest";
import { arrangeTiles, fullOrder, leadTiles, moveTile, tilesHere, toggleTile } from "./playerTiles";

const mk = (...ids: string[]) => ids.map((id) => ({ id }));

describe("player buttons", () => {
  it("keeps the default order when nothing is chosen", () => {
    expect(arrangeTiles(mk("tb-fav", "tb-guide", "tb-aspect"), [], []).map((x) => x.id)).toEqual(["tb-guide", "tb-fav", "tb-aspect"]);
  });
  it("hides and reorders, ignoring unknown ids", () => {
    const order = ["tb-aspect", "nope", "tb-guide", "tb-aspect"];
    expect(arrangeTiles(mk("tb-guide", "tb-fav", "tb-aspect"), order, ["tb-fav"]).map((x) => x.id)).toEqual(["tb-aspect", "tb-guide"]);
    expect(fullOrder(order)[0]).toBe("tb-aspect");
    expect(new Set(fullOrder(order)).size).toBe(fullOrder(order).length);
  });
  it("leaves no button when every one is off (#5513)", () => {
    expect(arrangeTiles(mk("tb-guide", "tb-fav"), [], fullOrder([]))).toEqual([]);
  });
  it("a button of a later version stays off when every one was, and one is shown again alone (#5513)", () => {
    const tv = tilesHere(false, false, true);
    let off: string[] = [];
    for (const id of tv) off = toggleTile(off, id, false, tv);
    expect(arrangeTiles(mk(...tv, "tb-new"), [], off)).toEqual([]);
    off = toggleTile(off, "tb-guide", true, tv);
    expect(arrangeTiles(mk(...tv), [], off).map((x) => x.id)).toEqual(["tb-guide"]);
    expect(arrangeTiles(mk(...tv), [], toggleTile([], "tb-fav", false, tv)).length).toBe(tv.length - 1);
  });
  it("moves one place and stops at the ends", () => {
    expect(moveTile([], "tb-list", -1).slice(0, 2)).toEqual(["tb-list", "tb-guide"]);
    expect(moveTile([], "tb-guide", -1)[0]).toBe("tb-guide");
  });
  it("the channel list can be the first button, in the row of the watched channels too (4PDA 31)", () => {
    const first = moveTile([], "tb-list", -1);
    expect(arrangeTiles(mk("tb-guide", "tb-list", "tb-settings"), first, []).map((x) => x.id)[0]).toBe("tb-list");
    expect(leadTiles([], [])).toEqual(["tb-guide", "tb-history"]);
    expect(leadTiles(first, [])).toEqual(["tb-list", "tb-guide", "tb-history"]);
    expect(leadTiles(first, ["tb-list"])).toEqual(["tb-guide", "tb-history"]);
    expect(leadTiles(["tb-history"], [])).toEqual(["tb-history", "tb-guide"]);
  });
  it("offers on a TV only what the player there can show (#4861)", () => {
    const tv = tilesHere(false, false, true);
    expect(["tb-rec", "tb-full", "tb-mini"].filter((id) => tv.includes(id))).toEqual([]);
    expect(tilesHere(true, true, true)).toEqual(fullOrder([]));
    // One press moves a button past the ones that are not offered.
    const seen = (l: string[]) => l.filter((id) => tv.includes(id));
    expect(seen(moveTile([], "tb-audio", -1, tv)).indexOf("tb-audio")).toBe(seen(fullOrder([])).indexOf("tb-audio") - 1);
    expect(seen(moveTile([], "tb-sleep", 1, tv)).indexOf("tb-sleep")).toBe(seen(fullOrder([])).indexOf("tb-sleep") + 1);
  });
});
