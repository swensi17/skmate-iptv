import { describe, expect, it, vi } from "vitest";
import { heightFor, fitScale, fitStage, stageOffset } from "./stage";

// The design box is 1728×972 (Android mpx at its default 100% UI zoom), so a 1920×1080 TV draws it ×1.111.
describe("fitScale", () => {
  it("fills a 1920×1080 TV as Android does at 100% zoom, and shrinks to fit a smaller window", () => {
    expect(fitScale(1920, 1080)).toBeCloseTo(1920 / 1728, 6);
    expect(fitScale(864, 486)).toBe(0.5);
  });
  it("is limited by the tighter side", () => {
    expect(fitScale(1920, 486)).toBe(0.5);
    expect(fitScale(864, 1080)).toBe(0.5);
  });
  it("draws a window a pixel off the design box unscaled", () => {
    expect(fitScale(1727, 971)).toBe(1);
    expect(fitScale(1729, 972)).toBe(1);
  });
  it("grows on a 4K screen and survives a zero-size window", () => {
    expect(fitScale(3840, 2160)).toBeCloseTo(3840 / 1728, 6);
    expect(fitScale(0, 0)).toBe(1);
  });
});

describe("heightFor", () => {
  it("follows a window taller than 16:9 and leaves no band", () => {
    expect(heightFor(1280, 720)).toBe(972);
    const tall = heightFor(1028, 720);
    expect(tall).toBe(1210);
    expect(tall * fitScale(1028, 720, tall)).toBeCloseTo(720, 0);
    expect(heightFor(600, 1200)).toBe(1458);
    expect(heightFor(0, 0)).toBe(972);
  });
  it("gets lower in a wider window, so nothing is left at its sides", () => {
    expect(heightFor(1920, 1040)).toBe(936);
    expect(fitScale(1920, 1040, heightFor(1920, 1040))).toBeCloseTo(1920 / 1728, 6);
    expect(heightFor(1920, 1004)).toBe(903);
    expect(heightFor(1366, 625)).toBe(790);
    expect(heightFor(3440, 1440)).toBe(768);
  });
});

describe("stageOffset", () => {
  it("centres the box on whole pixels, so an odd window does not blur it", () => {
    expect(stageOffset(1728, 972)).toEqual({ left: 0, top: 0 });
    expect(stageOffset(1920, 1080)).toEqual({ left: 96, top: 54 });
    expect(stageOffset(864, 486)).toEqual({ left: -432, top: -243 });
  });
});

describe("fitStage", () => {
  // An HD LG set (28TL510S, webOS 3.9): the window is 1280×720 and that is the whole screen. Drawn for 1920×1080 the
  // stage was cut at two thirds.
  it("fits the window of an HD LG set", () => {
    const put: Record<string, string> = {};
    const root = { getAttribute: () => null, style: { setProperty: (k: string, v: string) => { put[k] = v; } } } as unknown as HTMLElement;
    const win = {
      innerWidth: 1280, innerHeight: 720, screen: { width: 1280, height: 720 }, CSS: { supports: () => true },
      navigator: { userAgent: "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 Chrome/38.0.2125.122 Safari/537.36 WebAppManager" },
      document: { activeElement: null, addEventListener: () => undefined, removeEventListener: () => undefined },
      addEventListener: () => undefined, removeEventListener: () => undefined,
    } as unknown as Window;
    vi.stubGlobal("HTMLInputElement", class {});
    vi.stubGlobal("HTMLTextAreaElement", class {});
    const stop = fitStage(root, win);
    stop();
    vi.unstubAllGlobals();
    expect(Number(put["--stage-scale"])).toBeCloseTo(1280 / 1728, 6);
    expect([put["--stage-left"], put["--stage-top"]]).toEqual(["-224px", "-126px"]);
  });
});
