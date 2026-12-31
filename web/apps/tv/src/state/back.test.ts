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

describe("the side menu", () => {
  it("comes and goes without the app being drawn again", () => {
    expect(app).toMatch(/const railOpen = useRef\(false\)/);
    expect(app).not.toMatch(/setRail\] = useState/);
    // what its drawing says and what is written by hand are the same marks
    for (const name of ["menu-pushed", "open", "off"]) expect(app).toContain(`"${name}", ${name === "off" ? "!open" : "open"})`);
    for (const drawn of ['railOpen.current ? " menu-pushed" : ""', 'railOpen.current ? " open" : ""', 'railOpen.current ? "" : " off"', "data-collapsed={railOpen.current || compact ? undefined : \"\"}"]) expect(app).toContain(drawn);
  });
  it("leaves no film's page over the place chosen in it", () => {
    expect(app).toMatch(/const goTo = \(id: Section\) => \{\s+fromAir\.current = null;\s+setDetails\(null\);/);
  });
  it("still tells the shell that Back has something to close", () => {
    expect(app).toMatch(/railMoved\.current = \(\) => \{\s+sayBack\(\);/);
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
