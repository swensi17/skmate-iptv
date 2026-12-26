import { describe, expect, it } from "vitest";
import { moveIn } from "./moveIn";

const size = (k: string) => ({ "~fav": 3, "Кино": 5, "Один": 1 })[k] ?? 0;
describe("moving a channel (#5211)", () => {
  it("within the favourites and the category on screen", () => {
    expect(moveIn("~fav", "Кино", false, size)).toBe("~fav");
    expect(moveIn("Кино", "Кино", false, size)).toBe("Кино");
  });
  it("within its own category from the lists that have no order", () => {
    for (const list of ["~all", "~recent", "~archive"]) expect(moveIn(list, "Кино", false, size)).toBe("Кино");
    expect(moveIn("~fav", "Кино", true, size)).toBe("Кино");
  });
  it("nowhere with nothing to move among", () => {
    expect(moveIn("~all", "Один", false, size)).toBeNull();
    expect(moveIn("~all", "", false, size)).toBeNull();
  });
});
