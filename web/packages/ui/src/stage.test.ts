import { describe, expect, it } from "vitest";
import { heightFor, fitScale, stageOffset, viewSize } from "./stage";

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
    expect(heightFor(1920, 1040)).toBe(972);
    const tall = heightFor(1028, 720);
    expect(tall).toBe(1210);
    expect(tall * fitScale(1028, 720, tall)).toBeCloseTo(720, 0);
    expect(heightFor(600, 1200)).toBe(1458);
    expect(heightFor(0, 0)).toBe(972);
  });
});

describe("stageOffset", () => {
  it("centres the box on whole pixels, so an odd window does not blur it", () => {
    expect(stageOffset(1728, 972)).toEqual({ left: 0, top: 0 });
    expect(stageOffset(1920, 1080)).toEqual({ left: 96, top: 54 });
    expect(stageOffset(864, 486)).toEqual({ left: -432, top: -243 });
  });
});

describe("viewSize", () => {
  const webos = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 Chrome/38.0.2125.122 Safari/537.36 WebAppManager";
  it("takes the screen on a webOS set that reports the old 1280×720 window", () => {
    expect(viewSize({ innerWidth: 1280, innerHeight: 720, screen: { width: 1920, height: 1080 }, navigator: { userAgent: webos } })).toEqual({ w: 1920, h: 1080 });
  });
  it("takes the full picture on an HD Ready webOS set whose screen reports 1280×720 too", () => {
    expect(viewSize({ innerWidth: 1280, innerHeight: 720, screen: { width: 1280, height: 720 }, navigator: { userAgent: webos } })).toEqual({ w: 1920, h: 1080 });
    expect(viewSize({ innerWidth: 1366, innerHeight: 768, screen: { width: 1366, height: 768 }, navigator: { userAgent: webos } })).toEqual({ w: 1920, h: 1080 });
  });
  it("never goes beyond 1920×1080, and keeps the window elsewhere", () => {
    expect(viewSize({ innerWidth: 1920, innerHeight: 1080, screen: { width: 3840, height: 2160 }, navigator: { userAgent: webos } })).toEqual({ w: 1920, h: 1080 });
    expect(viewSize({ innerWidth: 1280, innerHeight: 720, screen: { width: 1920, height: 1080 }, navigator: { userAgent: "Mozilla/5.0 (X11; Linux) Chrome/120" } })).toEqual({ w: 1280, h: 720 });
    expect(viewSize({ innerWidth: 1280, innerHeight: 1000, screen: { width: 1920, height: 1080 }, navigator: { userAgent: webos } })).toEqual({ w: 1280, h: 1000 });
  });
});
