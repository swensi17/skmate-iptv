import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { afterEach, describe, expect, it, vi } from "vitest";

const need = createRequire(import.meta.url);
interface Rule { selector: string; toString(): string }
const postcss = need("postcss") as { parse(css: string): { walkRules(f: (r: Rule) => void): void } };
const css = (path: string) => readFileSync(new URL(path, import.meta.url), "utf8");
const UI = "../../../../packages/ui/src/ui.css";
const rules = (path: string, of: (selector: string) => boolean): string[] => { const out: string[] = []; postcss.parse(css(path)).walkRules((r) => { if (of(r.selector)) out.push(r.toString()); }); return out; };

describe("what slides over the TV", () => {
  it("the settings travel their own width: over the whole screen's most of the time showed nothing", () => {
    const text = css(UI);
    for (const name of ["st-sheet-in", "st-sheet-out"]) {
      const frames = new RegExp(`@keyframes ${name} \\{(.*)\\}`).exec(text)?.[1] ?? "";
      expect(/translateX\(([^)]*)\)/.exec(frames)?.[1]).toBe("100%");
    }
  });
  it("the categories come in one frame with the list beside them", () => {
    const own = rules("../views/home.css", (s) => /^\.home-(cats|side)(\.open)?$/.test(s));
    expect(own.length).toBeGreaterThanOrEqual(3);
    for (const r of own) expect(r).not.toMatch(/transition/);
    // A phone's sheet still rises: it lies over the list and nothing beside it changes.
    expect(rules("../views/home.css", (s) => s === ':root[data-layout="compact"] .home-cats.open')[0]).toMatch(/transition: transform 280ms/);
  });
  it("the page moves aside in the same time as the menu", () => {
    expect(rules("../app.css", (s) => /data-motion-pref="auto"\] \.content$/.test(s))).toEqual([]);
  });
});

describe("the animation speed", () => {
  afterEach(() => vi.unstubAllGlobals());
  it("is told to what is taken off the screen after its way out", async () => {
    const told: number[] = [];
    vi.resetModules();
    vi.doMock("@skmate/ui", async (original) => ({ ...(await original<typeof import("@skmate/ui")>()), setExitSpeed: (k: number) => { told.push(k); } }));
    const { applyLook } = await import("../state/look");
    vi.stubGlobal("document", { styleSheets: [], head: {}, addEventListener: () => undefined });
    const root = { style: { getPropertyValue: () => "", setProperty: () => undefined, removeProperty: () => undefined }, setAttribute: () => undefined, removeAttribute: () => undefined } as unknown as HTMLElement;
    const look = { fontSize: 100, popupFontSize: 100, popupSize: 100 };
    applyLook({ ...look, motionSpeed: "slow" }, root);
    applyLook({ ...look, motionSpeed: "fast" }, root);
    applyLook({ ...look, motionSpeed: "normal" }, root);
    expect(told).toEqual([1.5, 0.6, 1]);
    vi.doUnmock("@skmate/ui");
  });
});
