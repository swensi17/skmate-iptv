import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { describe, expect, it } from "vitest";

const need = createRequire(import.meta.url);
interface Decl { prop: string; value: string; parent: { selector?: string } }
interface Rule { selector: string; nodes: Array<{ type?: string; prop?: string; value?: string }> }
const postcss = need("postcss") as { parse(css: string): { walkDecls(f: (d: Decl) => void): void; walkRules(f: (r: Rule) => void): void } };
const read = (path: string) => readFileSync(new URL(path, import.meta.url), "utf8");
const TOKENS = "../../../../packages/ui/src/tokens.css";
const FILES = ["./kino.css", "./film.css", "./guide.css", "./screens.css", "./player.css", "./textEntry.css", TOKENS];
const decls = (file: string): Array<{ sel: string; prop: string; value: string }> => {
  const out: Array<{ sel: string; prop: string; value: string }> = [];
  postcss.parse(read(file)).walkDecls((d) => { out.push({ sel: d.parent.selector ?? "", prop: d.prop, value: d.value }); });
  return out;
};
/** The last value [prop] has in the rules whose selector is exactly [sel]. */
const of = (file: string, sel: string, prop: string): string | undefined => decls(file).filter((d) => d.sel === sel && d.prop === prop).pop()?.value;

/** The third length of a shadow is its blur. */
const blurred = (value: string): boolean => value.replace(/\([^()]*\)/g, "").split(",").some((part) => {
  const n = part.replace(/var|rgba?|inset/g, "").trim().split(/\s+/).filter((x) => /^-?[\d.]+(px)?$/.test(x));
  return n.length >= 3 && parseFloat(n[2] as string) !== 0;
});

describe("the flat look", () => {
  it("tells a soft shadow from a line", () => {
    expect(blurred("0 6px 16px rgba(0, 0, 0, .5)")).toBe(true);
    expect(blurred("0 0 0 1px rgba(255, 255, 255, .08), 0 4px 14px rgba(0, 0, 0, .35)")).toBe(true);
    expect(blurred("0 0 0 3px var(--st-page), 0 0 0 7px var(--st-focus-fill)")).toBe(false);
    expect(blurred("inset 0 0 0 2px #fff")).toBe(false);
  });
  it("draws no soft shadow, glow, blur, slant or mask", () => {
    const bad: string[] = [];
    for (const f of FILES) for (const d of decls(f)) {
      if (/box-shadow|card-shadow/.test(d.prop) && blurred(d.value)) bad.push(`${f} ${d.sel} ${d.value}`);
      if (d.prop === "text-shadow" && d.value !== "none") bad.push(`${f} ${d.sel} text-shadow`);
      if (/blur\(|drop-shadow|skew/.test(d.value) || /mask/.test(d.prop)) bad.push(`${f} ${d.sel} ${d.prop}`);
      if (/gradient\(/.test(d.value)) bad.push(`${f} ${d.sel} gradient`);
    }
    expect(bad).toEqual([]);
  });
  it("grows nothing under the cursor", () => {
    const bad = FILES.reduce<string[]>((all, f) => all.concat(decls(f).filter((d) => /:focus/.test(d.sel) && d.prop === "transform" && /scale/.test(d.value)).map((d) => `${f} ${d.sel}`)), []);
    expect(bad).toEqual([]);
  });
  it("outlines menus and cards with a line in both themes", () => {
    const lines = decls(TOKENS).filter((d) => d.prop === "--st-card-shadow").map((d) => d.value);
    expect(lines).toEqual(["0 0 0 1px rgba(var(--st-ink-rgb), .16)", "0 0 0 1px rgba(var(--st-ink-rgb), .16)"]);
  });
});

/** WCAG contrast of two greys. */
const light = (v: number) => { const c = v / 255; return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; };
const lum = (c: number[]) => 0.2126 * light(c[0]!) + 0.7152 * light(c[1]!) + 0.0722 * light(c[2]!);
const contrast = (a: number[], b: number[]) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
const over = (top: number[], alpha: number, under: number[]) => under.map((u, i) => top[i]! * alpha + u * (1 - alpha));
const hex = (v: string) => [1, 3, 5].map((i) => parseInt(v.slice(i, i + 2), 16));
const alpha = (v: string | undefined) => parseFloat(/rgba\([^)]*,\s*([\d.]+)\)/.exec(v ?? "")?.[1] ?? "1");
const WHITE = [255, 255, 255], BLACK = [0, 0, 0];

describe("words over a white picture", () => {
  it("are read on the plate they stand on", () => {
    for (const [file, plate, word] of [["./guide.css", ".gd-cap", ".gd-cap > span"], ["./screens.css", ".sr-chan", ".sr-chan-n"]] as const) {
      const bg = over(BLACK, alpha(of(file, plate, "background")), WHITE);
      expect(contrast(hex(of(file, word, "color") as string), bg)).toBeGreaterThanOrEqual(4.5);
    }
    for (const sel of [".screen.vod .poster-year", ".screen.vod .poster-channel", ".sr-vod-title"]) expect(contrast(WHITE, over(BLACK, alpha(of("./screens.css", sel, "background")), WHITE))).toBeGreaterThanOrEqual(4.5);
  });
  it("are read on the player's strip, the quiet ones too", () => {
    const strip = over(BLACK, alpha(of("./player.css", ".tb-col::before", "background")), WHITE);
    for (const sel of [".tb-line", ".tb-next", ".tb-tile-label", ".tb-about", ".tb-corner-date", ".tr-title"]) {
      expect(contrast(over(WHITE, alpha(of("./player.css", sel, "color")), strip), strip), sel).toBeGreaterThanOrEqual(4.5);
    }
  });
  it("are read on the film's still, in the dark and the light theme", () => {
    const wash = parseFloat(of("./film.css", ".film-art::after", "opacity") as string);
    expect(wash).toBe(0.72);
    const dark = over(hex("#232629"), wash, WHITE), bright = over(hex("#fbfaf9"), wash, BLACK);
    for (const name of ["--st-item", "--st-body", "--st-muted"]) {
      expect(contrast(hex(of("./film.css", ".film:not(.low)", name) as string), dark), name).toBeGreaterThanOrEqual(4.5);
      expect(contrast(hex(of("./film.css", ':root[data-theme="light"] .film:not(.low)', name) as string), bright), name).toBeGreaterThanOrEqual(4.5);
    }
  });
});

describe("the player's strip", () => {
  it("is under the info and its keys alone: no shade over the picture and no layer kept for it", () => {
    expect(of("./player.css", ".tb-shade", "display")).toBe("none");
    expect(decls("./player.css").filter((d) => /tb-shade/.test(d.sel))).toHaveLength(1);
    expect(decls("./player.css").filter((d) => d.prop === "will-change")).toEqual([]);
    expect(alpha(of("./player.css", ".tb-col::before", "background"))).toBe(0.6);
  });
  it("leaves the box the video of a Samsung is seen through as it was", () => {
    expect(of("./player.css", ".tp-hole", "box-shadow")).toBe("0 0 0 3000px rgba(35, 38, 41, .95)");
  });
});

describe("the library's plates", () => {
  const px = (sel: string, prop: string) => parseFloat(of("./kino.css", sel, prop) ?? "NaN");
  it("hold three posters of one size with a step of 6, in the middle", () => {
    const pic = ".kn-card.kn-f .kn-pic", w = px(`${pic} img`, "width"), at = [".f1", ".f0", ".f2"].map((x) => px(`${pic} ${x}`, "left"));
    expect([w, px(`${pic} img`, "height"), px(`${pic} img`, "top")]).toEqual([104, 172, 25]);
    expect(at).toEqual([6, 6 + w + 6, 6 + 2 * (w + 6)]);
    expect(at[2]! + w).toBe(px(".kn-card.kn-f", "width") - 6);
  });
  it("carry the name on a flat strip and keep their sizes", () => {
    expect(alpha(of("./kino.css", ".kn-over", "background"))).toBe(0.72);
    expect([".kn-card.kn-v", ".kn-card.kn-b", ".kn-card.kn-w", ".kn-card.kn-s", ".kn-card.kn-c"].map((x) => px(x, "width"))).toEqual([196, 600, 396, 236, 334]);
  });
  it("have a frame that is seen on the light page: the page's own dark colour, not the grey plate", () => {
    expect(of("./kino.css", ':root[data-theme="light"] .kn-card:focus .kn-pic', "box-shadow")).toBe("0 0 0 3px var(--st-page), 0 0 0 7px var(--st-accent)");
  });
  it("take the width of their column in a phone's grid of the light look", () => {
    expect(of("./kino.css", ':root[data-layout="compact"] .kn-grid.kn-tiles .kn-card', "width")).toBe("auto");
  });
});

describe("the film's page in the light look", () => {
  const T = ':root[data-look="lite"]:not([data-layout="compact"])';
  const px = (sel: string, prop: string) => parseFloat(of("./film.css", `${T} ${sel}`, prop) ?? "NaN");
  it("stands the still beside the words, 48 apart, over a page of 1728", () => {
    expect([px(".film-art", "width"), px(".film-art", "height"), px(".film-art", "right"), px(".film-art", "top")]).toEqual([640, 360, 96, 96]);
    expect(1728 - 96 - 640 - 48 - 96).toBe(px(".film-text", "max-width"));
    expect(of("./film.css", ':root[data-look="lite"] .film-art::after', "display")).toBe("none");
  });
  it("draws no still once the page is read further down, in either look", () => {
    expect(of("./film.css", ".film.low .film-art", "visibility")).toBe("hidden");
  });
});
