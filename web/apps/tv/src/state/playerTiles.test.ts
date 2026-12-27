import { describe, expect, it } from "vitest";
import { arrangeTiles, fullOrder, moveTile, tilesHere } from "./playerTiles";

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
  it("moves one place and stops at the ends", () => {
    expect(moveTile([], "tb-list", -1).slice(0, 2)).toEqual(["tb-list", "tb-guide"]);
    expect(moveTile([], "tb-guide", -1)[0]).toBe("tb-guide");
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
