import { describe, expect, it } from "vitest";
import { DEFAULTS } from "./settings";
import app from "../App.tsx?raw";

describe("Back in the channel list (#5997)", () => {
  it("goes back into the picture unless the viewer chose otherwise", () => {
    expect(DEFAULTS.backToLive).toBe(true);
    expect(app).toMatch(/if \(settings\.backToLive && !isCompact\(\)\) backToWatched\.current\(\)/);
    // the answer to the key is made anew when the choice changes
    expect(app).toMatch(/section, guideAsLive, settings\.backToLive\]\)/);
  });
});
