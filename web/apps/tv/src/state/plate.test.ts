import { describe, expect, it } from "vitest";
import { plateWantsLightText } from "./settings";

describe("text on a focus plate of the viewer's own colour", () => {
  it("turns white on dark colours and stays dark on light ones", () => {
    expect(plateWantsLightText("#1A237E")).toBe(true); // navy
    expect(plateWantsLightText("#B71C1C")).toBe(true); // dark red
    expect(plateWantsLightText("#FFE082")).toBe(false); // pale yellow
    expect(plateWantsLightText("#6FB0FF")).toBe(false); // the light blue preset
    expect(plateWantsLightText("#F2F0ED")).toBe(false); // ink
  });
});
