import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { afterEach, describe, expect, it, vi } from "vitest";
import { BESIDE_AT, BESIDE_END } from "../views/settingsColumns";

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
  it("the settings are one solid screen, there and gone in the same frame, only their rows arrive", () => {
    const own = rules(UI, (s) => /(^|\s)\.st-sheet(\.[\w-]+)*$/.test(s));
    const main = rules(UI, (s) => s === ".st-sheet")[0]!;
    expect(main).toMatch(/left: 0; top: 0; right: 0; bottom: 0; padding: 0 128px;/);
    expect(main).toMatch(/align-items: center/);
    expect(main).toMatch(/background: var\(--st-sheet-fill\)/);
    for (const r of own) expect(r).not.toMatch(/animation|transition|transform|opacity|box-shadow|will-change/);
    expect(css(UI)).not.toMatch(/st-sheet-(in|out)\b/);
    // What arrives while it is first drawn costs more than it gives before Chromium 63: only an engine that knows "overscroll-behavior" has it.
    const old = (path: string) => (css(path).match(/@supports not \(overscroll-behavior: contain\) \{[^{}]*\{[^{}]*\} \}/g) ?? []).join("\n");
    for (const [path, names] of [[UI, [".st-popup, .st-menu", ".st-side-panel"]], ["../app.css", [".screen, .guide, .dialog"]], ["../views/settings.css", [".hlp-card, .cw"]]] as const)
      for (const n of names) expect(old(path)).toContain(`{ ${n} { animation: none; } }`);
    // A window goes at once there, and the categories come and go without a slide, unless the menu brings them.
    expect(old(UI)).toContain("{ .st-popup-layer.closing .st-popup, .st-menu-layer.closing .st-menu { animation: none; opacity: 0; } }");
    expect(old("../views/home.css")).toContain('{ :root:not([data-layout="compact"]) .home-cats { transition: none; } }');
    expect(rules("../views/home.css", (s) => s === ':root:not([data-layout="compact"]) main.content.menu-pushed .home-cats')[0]).toMatch(/transition: transform 160ms/);
    // Nor do the menu and the categories slide away under the settings that cover them.
    expect(old("../views/home.css")).toContain("main.content.sheet-open ~ nav.tb-rail:not(.open) { transition: none; }");
    expect(rules("../views/home.css", (s) => s === "main.content.sheet-open .home-cats")[0]).toMatch(/transition: none/);
    expect(rules(UI, (s) => s === ".st-sheet > *").filter((r) => /animation/.test(r))).toHaveLength(1);
    expect(css(UI)).toMatch(/@supports \(overscroll-behavior: contain\) \{ \.st-sheet > \* \{ animation: st-come 140ms var\(--st-ease\) backwards; \} \}/);
    // Under them nothing is drawn, and nothing is taken away: the lists keep their place.
    expect(rules("../views/home.css", (s) => s === "main.content.sheet-open")).toEqual(["main.content.sheet-open { visibility: hidden; }"]);
  });
  it("their rows stand in a column: 1040 wide, as wide as the screen lets for a wide page, 720 in the middle of a tablet", () => {
    const of = (selector: string) => rules(UI, (s) => s === selector).join("\n");
    expect(of(".st-sheet > *")).toMatch(/width: 1040px; max-width: 100%/);
    expect(of(".st-sheet.wide > *")).toMatch(/width: 100%/);
    expect(of(':root[data-layout="compact"] .st-sheet')).toMatch(/padding: var\(--safe-top\) 0 var\(--safe-bottom\); align-items: center/);
    expect(of(':root[data-layout="compact"] .st-sheet > *')).toMatch(/width: 100%; max-width: 720px/);
  });
  it("the app's own settings stand in two columns where both fit, neither of them moving anything", () => {
    const of = (selector: string) => rules("../views/settings.css", (s) => s === selector).join("\n");
    expect(of(".st-sheet.cols > .set-sections")).toMatch(/left: 128px; width: 560px/);
    expect(of(".st-sheet.cols > .set-beside")).toMatch(new RegExp(`left: ${BESIDE_AT}px; right: ${BESIDE_END}px; width: auto; max-width: 1040px`));
    const shown = rules("../views/settings.css", (x) => /data-shown/.test(x)).join("\n");
    expect(shown).toMatch(/data-input="mouse"[^{]*\[data-shown\]:not\(:focus\)[^{]*data-input="touch"[^{]*\[data-shown\] \{ background: var\(--st-marked\)/);
    const pad = (name: string) => rules("../views/settings.css", (s) => s === `:root[data-layout="compact"] .st-sheet.cols > .${name}`).join("\n");
    expect(pad("set-sections")).toMatch(/width: 36%; max-width: 400px/);
    expect(pad("set-beside")).toMatch(/left: 36%/);
    expect(rules("../views/settings.css", (s) => s === ':root[data-layout="compact"] .st-sheet.cols .st-line.open')[0]).toMatch(/background: var\(--st-marked\)/);
    for (const r of rules("../views/settings.css", (s) => /set-(sections|beside|peek)/.test(s))) expect(r).not.toMatch(/animation|transition|\bgap\b|inset/);
  });
  it("their arrow back is for a mouse and a finger only", () => {
    const back = rules(UI, (s) => s === ".st-sheet > .st-sheet-back")[0]!;
    expect(back).toMatch(/display: none; position: absolute; left: 56px; top: 28px; width: 56px; height: 56px/);
    const shown = rules(UI, (s) => /data-input/.test(s) && /st-sheet-back/.test(s));
    expect(shown).toHaveLength(1);
    expect(shown[0]).toMatch(/^:root\[data-input="mouse"\][^,]*,\s*:root\[data-input="touch"\][^,]*\{ display: flex; \}$/);
  });
  it("a button in focus does not grow", () => {
    for (const r of rules(UI, (s) => /st-p?button/.test(s) && /focus/.test(s))) expect(r).not.toMatch(/transform/);
  });
  it("a layer is held only while something moves", () => {
    for (const path of [UI, "../app.css"]) expect(css(path)).not.toMatch(/will-change/);
  });
  const TV = (s: string) => s.indexOf("compact") < 0;
  it("the channels stand still for the menu and the categories: neither moves them nor lays them out again", () => {
    for (const path of ["../views/home.css", "../app.css"]) {
      for (const r of rules(path, (s) => TV(s) && /(^|\s|main)\.content(\.[\w-]+)*$/.test(s) && !/sheet-open/.test(s))) expect(r).not.toMatch(/transform|transition|will-change/);
      expect(rules(path, (s) => /\.pushed\b/.test(s))).toEqual([]);
    }
    // Nor the categories, which begin clear of it; it only brings them out.
    const beside = rules("../views/home.css", (s) => /menu-pushed.* \.home/.test(s));
    expect(beside).toHaveLength(1);
    expect(beside[0]).toMatch(/\.home-cats \{ transform: none; visibility: visible;/);
  });
  it("the other screens step aside with the menu, by its width and as one layer, so it cuts no title", () => {
    const of = (selector: string) => rules("../views/home.css", (s) => s === selector).join("\n");
    const [page, menu] = [of("main.content:not(.home-on)"), of("nav.tb-rail")].map((r) => /transition: (transform [^;]+);/.exec(r)?.[1]);
    expect(page).toBe(menu);
    expect(of("main.content.menu-pushed:not(.home-on)")).toBe("main.content.menu-pushed:not(.home-on) { transform: translateX(84px); }");
    expect(of(':root[data-layout="compact"] main.content.menu-pushed:not(.home-on)')).toMatch(/transform: none/);
    expect(of('main.content.menu-pushed.sheet-open, :root[data-motion="off"] main.content:not(.home-on)')).toMatch(/transition: none/);
  });
  it("the menu slides alone, opaque, 84 wide with a line at its edge", () => {
    const [own, open] = [rules("../views/home.css", (s) => s === "nav.tb-rail")[0]!, rules("../views/home.css", (s) => s === "nav.tb-rail.open")[0]!];
    expect(own).toMatch(/width: 84px/);
    expect(own).toMatch(/background: var\(--st-page\); box-shadow: inset -1px 0 0 rgba\(var\(--st-ink-rgb\), 0\.16\)/);
    expect(own).toMatch(/transition: transform 160ms var\(--st-ease\);/);
    expect(own + open).not.toMatch(/opacity|will-change/);
    // A press beside it reaches this and nothing under it; the menu is over it.
    const away = rules("../views/home.css", (s) => s === ".tb-rail-away")[0]!, z = (r: string) => Number(/z-index: (\d+)/.exec(r)?.[1]);
    expect(away).toMatch(/left: 84px; top: 0; right: 0; bottom: 0/);
    expect(away).not.toMatch(/background/);
    expect(z(own)).toBeGreaterThan(z(away));
  });
  it("the categories slide over the list with the menu's own pace, there for the focus from the first frame", () => {
    const cats = rules("../views/home.css", (s) => s === ".home-cats")[0]!, open = rules("../views/home.css", (s) => s === ".home-cats.open")[0]!;
    expect(cats).toMatch(/transition: transform 160ms var\(--st-ease\), visibility 0s linear 160ms/);
    expect(open).toMatch(/transition: transform 160ms var\(--st-ease\), visibility 0s;/);
    expect(cats + open).not.toMatch(/opacity|will-change/);
    // With motion off nothing of it is left waiting out of sight either.
    expect(rules("../views/home.css", (s) => s === ':root[data-motion="off"] .home-cats')[0]).toMatch(/transition: none/);
    // To the right edge of the list, whatever its width: no end of a row shows beside them. Their rows begin where the menu ends.
    expect(cats).toMatch(/width: 852px; .*padding: 30px 0 30px 84px; box-sizing: border-box/);
    const px = (selector: string, prop: string) => Number(new RegExp(`${prop}: ([\\d.]+)px`).exec(rules("../views/home.css", (s) => s === selector).join(""))?.[1]);
    for (const [over, list, next] of [[".home-cats", ".home-list", ".hp-pane"], [".home-cats.pv-1", ".home-side.pv-1 .home-list", ".home-side.pv-1 .hp-pane"], [".home-cats.pv-2", ".home-side.pv-2 .home-list", ".home-side.pv-2 .hp-pane"],
      [".home-cats.cols", ".home-3col .home-list", ".home-3col > .gs"], [".home-cats.cols.pv-1, .home-cats.cols.pv-2", ".home-side.home-3col.pv-1 .home-list", ".home-side.home-3col.pv-1 > .gs"]] as const) {
      const right = 25.2 + px(list, "width");
      expect([over, px(over, "width") >= right, px(over, "width") < right + 1, px(over, "width") < px(next, "left")]).toEqual([over, true, true, true]);
    }
    expect(cats).toMatch(/background: var\(--st-page\); box-shadow: inset -1px 0 0 rgba\(var\(--st-ink-rgb\), 0\.16\)/);
    // A press beside them closes them; no wash on a TV, none on a weak phone.
    expect(rules("../views/home.css", (s) => s === ".home-cats-scrim")[0]).not.toMatch(/background/);
    expect(rules("../views/home.css", (s) => /data-look="lite"\] \.home-cats-scrim$/.test(s))[0]).toMatch(/background: none/);
    // A phone's sheet still rises: it lies over the list and nothing beside it changes.
    expect(rules("../views/home.css", (s) => s === ':root[data-layout="compact"] .home-cats.open')[0]).toMatch(/transition: transform 180ms/);
    expect(rules("../views/home.css", (s) => /home-cats-scrim/.test(s)).join("")).not.toMatch(/transition|opacity/);
  });
  const SHEETS = [UI, "../app.css", "../views/home.css", "../views/settings.css", "../views/channel.css"];
  it("moves by transform and opacity alone", () => {
    for (const path of SHEETS) {
      const text = css(path).replace(/\/\*[\s\S]*?\*\//g, "");
      for (const k of text.match(/@keyframes [\w-]+ \{(?:[^{}]*\{[^{}]*\})*\s*\}/g) ?? []) for (const d of k.match(/[\w-]+(?=:)/g) ?? []) expect([k, ["transform", "opacity"].indexOf(d) >= 0]).toEqual([k, true]);
      for (const t of text.match(/transition: [^;}]+/g) ?? []) for (const one of t.slice(12).replace(/\([^()]*\)/g, "").split(",")) expect([t, /^\s*(none|transform|opacity|visibility 0s)\b/.test(one)]).toEqual([t, true]);
    }
  });
  it("never fades a layer as large as the screen", () => {
    for (const path of SHEETS) for (const r of rules(path, (s) => /(-layer|-scrim|\.scrim|\.screen|\.player|\.wizard|\.guide|\.ch-menu|::before)(\.\w+)*$/.test(s))) expect(r).not.toMatch(/animation: (st-fade|fade|enter|st-come)/);
  });
  it("the date over a film's picture is in the text's own colour", () => {
    expect(rules("../views/home.css", (s) => s === "main.content.film-on ~ .home-status .home-status-sub")[0]).toMatch(/color: var\(--st-text\)/);
  });
  it("casts no soft shadow", () => {
    for (const path of ["../views/home.css", "../views/settings.css", "../app.css", UI]) expect(soft(path)).toEqual([]);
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
