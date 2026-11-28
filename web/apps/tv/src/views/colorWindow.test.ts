import { describe, expect, it } from "vitest";
import { gridCells, hexToHsv, hsvToHex, normHex } from "./ColorWindow";

describe("the colour window", () => {
  it("fills four rows of five: the screen's own, extras, Yours last", () => {
    const own = Array.from({ length: 6 }, (_, i) => ({ value: `a${i}`, label: `A${i}`, hex: "#000000" }));
    const cells = gridCells(own, "#123456");
    expect(cells).toHaveLength(20);
    expect(cells[0]?.value).toBe("a0");
    expect(cells[6]?.hex).toBe("#FF6B6B");
    expect(cells[19]?.value).toBe("yours");
    expect(gridCells(own.slice(0, 1).concat(own, own.slice(0, 2)), "#123456")).toHaveLength(20); // nine own: ten extras
  });
  it("turns colours round between the code and the palette", () => {
    for (const hex of ["#FF6B6B", "#45B7D1", "#000000", "#FFFFFF"]) expect(hsvToHex(...hexToHsv(hex))).toBe(hex);
    expect(normHex("3d7cff")).toBe("#3D7CFF");
    expect(normHex("#zzz")).toBeNull();
  });
});
