import { describe, expect, it } from "vitest";
import { rollPieces } from "./rollPieces";

describe("rollPieces", () => {
  it("rolls single letters where they stand apart", () => {
    expect(rollPieces("14:40")).toEqual(["1", "4", ":", "4", "0"]);
    expect(rollPieces("пт, 25")).toHaveLength(6);
    expect(rollPieces("12月25日")).toHaveLength(6);
  });
  it("keeps joined scripts whole", () => {
    for (const s of ["الجمعة، 25 ديسمبر", "25 ഡിസം, വെള്ളി", "शुक्र, 25 दिस॰", "יום ו׳, 25 בדצמ׳"]) expect(rollPieces(s)).toEqual([s]);
  });
});
