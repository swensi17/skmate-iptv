import { describe, expect, it } from "vitest";
import { contrast, inkOn, legible } from "./contrast";
import { FOCUS_PRESETS } from "./look";
import { ACCENTS, TONES } from "./settings";

const accents = ["#0086FC", ...Object.values(ACCENTS).flatMap((a) => [a.dark, a.light]), "#FF00FF", "#808080"];
const plates = ["#FFFFFF", "#E0E2E4", "#E7E8EA", "#1A237E", ...FOCUS_PRESETS.map((f) => f.hex).filter(Boolean)];

describe("words on the focused row", () => {
  it("are read at 4.5 to 1 for every accent on every focus colour", () => {
    for (const p of plates) for (const a of [...accents, "#474645", "#5C5C5B"]) expect(contrast(legible(a, p), p)).toBeGreaterThanOrEqual(4.5);
  });
  it("keep a colour that reads already", () => { expect(legible("#1565C0", "#FFFFFF")).toBe("#1565C0"); });
  it("are read on a plate of any accent", () => {
    for (const a of accents) expect(contrast(inkOn(a), a)).toBeGreaterThanOrEqual(3);
    expect(inkOn("#FFB95C")).toBe("#16181D");
  });
  it("the themes' accents read on their grounds", () => {
    const grounds = { midnight: "#0C1426", violet: "#1A1428", forest: "#0F1D17", coffee: "#201813" };
    for (const t of TONES) expect(contrast(t.accent, grounds[t.id])).toBeGreaterThanOrEqual(4.5);
  });
});
