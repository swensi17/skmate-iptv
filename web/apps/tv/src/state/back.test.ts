import { describe, expect, it } from "vitest";
import { DEFAULTS } from "./settings";
import app from "../App.tsx?raw";
import panel from "../views/PlayerPanel.tsx?raw";
import live from "../views/LiveView.tsx?raw";

describe("Back in the channel list (#5997)", () => {
  it("goes back into the picture unless the viewer chose otherwise", () => {
    expect(DEFAULTS.backToLive).toBe(true);
    expect(app).toMatch(/if \(settings\.backToLive && !isCompact\(\)\) backToWatched\.current\(\)/);
    // the answer to the key is made anew when the choice changes
    expect(app).toMatch(/section, guideAsLive, settings\.backToLive\]\)/);
  });
});

describe("Back over the picture", () => {
  it("does not ask for a second Back over the picture it led to (#6306)", () => {
    expect(app).toMatch(/const exitToast = backAt && !playing \?/);
  });
  it("from the programme its own key opened goes to the picture, ◀ still to the list (#6288)", () => {
    expect(panel).toMatch(/const straight = useRef\(!!p\.archive\)/);
    expect(panel.match(/onClose=\{\(\) => \(straight\.current \? p\.onDismiss\(true\) : (closeGuide|leaveCol)\(\)\)\}/g)).toHaveLength(2);
    expect(panel.match(/onLeave=\{(closeGuide|leaveCol)\}/g)).toHaveLength(2);
  });
});

describe("going round chosen in the settings (#6340)", () => {
  it("is asked by the categories as by the channels", () => {
    expect(live).toMatch(/pastEnd\(at, dir, all\.length, \{[^}]*chosen: p\.settings\.listWrap \}\)/);
    // over the search that stands above many categories: it took the press (seen in the app)
    expect(live).toMatch(/p\.settings\.listWrap && !e\.repeat && first > 0/);
  });
});
