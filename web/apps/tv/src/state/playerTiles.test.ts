import { describe, expect, it } from "vitest";
import { arrangeTiles, fullOrder, moveTile } from "./playerTiles";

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
  it("moves one place and stops at the ends", () => {
    expect(moveTile([], "tb-list", -1).slice(0, 2)).toEqual(["tb-list", "tb-guide"]);
    expect(moveTile([], "tb-guide", -1)[0]).toBe("tb-guide");
  });
});
