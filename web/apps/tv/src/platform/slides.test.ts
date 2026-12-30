import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { afterEach, describe, expect, it, vi } from "vitest";

const need = createRequire(import.meta.url);
interface Rule { selector: string; toString(): string }
const postcss = need("postcss") as { parse(css: string): { walkRules(f: (r: Rule) => void): void } };
const css = (path: string) => readFileSync(new URL(path, import.meta.url), "utf8");
const UI = "../../../../packages/ui/src/ui.css";
const rules = (path: string, of: (selector: string) => boolean): string[] => { const out: string[] = []; postcss.parse(css(path)).walkRules((r) => { if (of(r.selector)) out.push(r.toString()); }); return out; };

/** The shadows with a blur of their own: a ring or a line has none. */
const soft = (path: string): string[] => rules(path, () => true).reduce<string[]>((out, r) => {
  for (const m of r.match(/(box|text)-shadow:[^;}]*/g) ?? []) {
    for (const one of m.replace(/^[^:]*:/, "").replace(/\([^()]*(\([^()]*\))?[^()]*\)/g, "").split(",")) {
      const blur = one.split(/\s+/).filter((x) => /^-?[\d.]+(px)?$/.test(x))[2];
      if (blur !== undefined && parseFloat(blur) !== 0) out.push(m);
    }
  }
  return out;
}, []);

describe("what slides over the TV", () => {
  it("the settings travel their own width: over the whole screen's most of the time showed nothing", () => {
    const text = css(UI);
    for (const name of ["st-sheet-in", "st-sheet-out"]) {
      const frames = new RegExp(`@keyframes ${name} \\{(.*)\\}`).exec(text)?.[1] ?? "";
      expect(/translateX\(([^)]*)\)/.exec(frames)?.[1]).toBe("100%");
    }
  });
  const TV = (s: string) => s.indexOf("compact") < 0;
  it("the page stands still for the menu and the categories: neither moves it nor lays it out again", () => {
    for (const path of ["../views/home.css", "../app.css"]) {
      for (const r of rules(path, (s) => TV(s) && /(^|\s|main)\.content(\.[\w-]+)*$/.test(s))) expect(r).not.toMatch(/transform|transition|will-change/);
      expect(rules(path, (s) => /\.pushed\b/.test(s))).toEqual([]);
    }
    // Only the categories stand aside for the menu, or it would cover their names.
    const beside = rules("../views/home.css", (s) => /menu-pushed/.test(s));
    expect(beside).toHaveLength(1);
    expect(beside[0]).toMatch(/\.home-cats \{ left: 83px; \}$/);
  });
  it("the menu slides alone, opaque, 84 wide with a line at its edge", () => {
    const [own, open] = [rules("../views/home.css", (s) => s === "nav.tb-rail")[0]!, rules("../views/home.css", (s) => s === "nav.tb-rail.open")[0]!];
    expect(own).toMatch(/width: 84px/);
    expect(own).toMatch(/background: var\(--st-page\); box-shadow: inset -1px 0 0 rgba\(var\(--st-ink-rgb\), 0\.16\)/);
    expect(own).toMatch(/transition: transform 300ms var\(--st-ease\);/);
    expect(own + open).not.toMatch(/opacity|will-change/);
    // A press beside it reaches this and nothing under it; the menu is over it.
    const away = rules("../views/home.css", (s) => s === ".tb-rail-away")[0]!, z = (r: string) => Number(/z-index: (\d+)/.exec(r)?.[1]);
    expect(away).toMatch(/left: 84px; top: 0; right: 0; bottom: 0/);
    expect(away).not.toMatch(/background/);
    expect(z(own)).toBeGreaterThan(z(away));
  });
  it("the categories come in one frame, over the list", () => {
    const own = rules("../views/home.css", (s) => /^\.home-(cats|side)(\.open)?$/.test(s));
    expect(own.length).toBeGreaterThanOrEqual(3);
    for (const r of own) expect(r).not.toMatch(/transition/);
    const cats = rules("../views/home.css", (s) => s === ".home-cats")[0]!;
    expect(cats).toMatch(/width: 405px/);
    expect(cats).toMatch(/background: var\(--st-page\); box-shadow: inset -1px 0 0 rgba\(var\(--st-ink-rgb\), 0\.16\)/);
    // A press beside them closes them; no wash on a TV, none on a weak phone.
    expect(rules("../views/home.css", (s) => s === ".home-cats-scrim")[0]).not.toMatch(/background/);
    expect(rules("../views/home.css", (s) => /data-look="lite"\] \.home-cats-scrim$/.test(s))[0]).toMatch(/background: none/);
    // A phone's sheet still rises: it lies over the list and nothing beside it changes.
    expect(rules("../views/home.css", (s) => s === ':root[data-layout="compact"] .home-cats.open')[0]).toMatch(/transition: transform 280ms/);
  });
  it("casts no soft shadow", () => {
    expect(soft("../views/home.css")).toEqual([]);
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
