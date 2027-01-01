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
      // The one gradient there is lies over the film's still and never moves.
      if (/gradient\(/.test(d.value) && !/\.film-art::after$/.test(d.sel)) bad.push(`${f} ${d.sel} gradient`);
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
  it("are read on the player's dark lists in the light theme", () => {
    const both = ':root[data-theme="light"] .tp-in, :root[data-theme="light"] .tp-cats';
    const page = hex(of("./player.css", ".tp-cats", "background") as string);
    for (const name of ["--st-text", "--st-muted", "--st-dim", "--st-item", "--st-body", "--st-tag-text", "--st-accent"]) {
      expect(contrast(hex(of("./player.css", both, name) as string), page), name).toBeGreaterThanOrEqual(4.5);
    }
    expect(of("./player.css", ".tp-cats-head", "color")).toBe("var(--st-muted)");
  });
  it("are read on the player's strip, the quiet ones too", () => {
    const strip = over(BLACK, alpha(of("./player.css", ".tb-col::before", "background")), WHITE);
    for (const sel of [".tb-line", ".tb-next", ".tb-tile-label", ".tb-about", ".tb-corner-date", ".tr-title"]) {
      expect(contrast(over(WHITE, alpha(of("./player.css", sel, "color")), strip), strip), sel).toBeGreaterThanOrEqual(4.5);
    }
  });
  it("are read on the film's still, in the dark and the light theme", () => {
    const at = [26, 66, 84, 100], thick = [1, ...((of("./film.css", ".film-art::after", "background") as string).match(/, ([\d.]+)\) \d+%/g) ?? []).map((x) => parseFloat(x.slice(2)))];
    expect(thick).toEqual([1, 0.74, 0.5, 0.67]);
    /** How thick the wash is over a point of the 1920x1080 page: a gradient to a corner has its middle on the other diagonal. */
    const wash = (x: number, y: number) => { const t = (x / 1920 + 1 - y / 1080) * 50; if (t <= at[0]!) return 1; const i = at.findIndex((v) => t <= v); return thick[i - 1]! + (thick[i]! - thick[i - 1]!) * (t - at[i - 1]!) / (at[i]! - at[i - 1]!); };
    // The name is drawn 48 to 84 high (3:1 is enough for it), the end of its longest line is the thinnest place it stands on.
    for (const [page, under, name] of [["#131619", WHITE, "#f1f2f3"], ["#fbfaf9", BLACK, "#121212"]] as const) expect(contrast(hex(name), over(hex(page), wash(1853, 440), under))).toBeGreaterThanOrEqual(3);
    // The clock's own place.
    expect(contrast(hex("#f1f2f3"), over(hex("#131619"), wash(1880, 50), WHITE))).toBeGreaterThanOrEqual(4.5);
    // The end of the longest line of the plot and the year.
    const thin = Math.min(wash(1560, 660), wash(1200, 380)), dark = over(hex("#131619"), thin, WHITE), bright = over(hex("#fbfaf9"), thin, BLACK);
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
  it("hold three whole posters as high as the plate, with one margin around and between them", () => {
    const pic = ".kn-card.kn-f .kn-pic", w = px(`${pic} img`, "width"), at = [".f1", ".f0", ".f2"].map((x) => px(`${pic} ${x}`, "left"));
    expect([w, px(`${pic} img`, "height"), px(`${pic} img`, "top")]).toEqual([132, 198, 12]);
    expect(at).toEqual([12, 12 + w + 12, 12 + 2 * (w + 12)]);
    expect(at[2]! + w).toBe(px(".kn-card.kn-f", "width") - 12);
    expect(12 + px(`${pic} img`, "height") + 12).toBe(px(pic, "height"));
    expect(px(`${pic} img`, "height") / w).toBe(1.5);
  });
  it("carry the name on a flat strip and keep their sizes", () => {
    expect(alpha(of("./kino.css", ".kn-over", "background"))).toBe(0.72);
    expect([".kn-card.kn-v", ".kn-card.kn-b", ".kn-card.kn-w", ".kn-card.kn-s", ".kn-card.kn-c"].map((x) => px(x, "width"))).toEqual([196, 600, 396, 236, 334]);
  });
  it("have a frame that is seen on the light page: the frame's colour, 3 to 1 with any accent (edge.test.ts), not the grey plate", () => {
    expect(of("./kino.css", ':root[data-theme="light"] .kn-card:focus .kn-pic', "box-shadow")).toBe("0 0 0 3px var(--st-page), 0 0 0 7px var(--st-edge)");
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
    expect(parseFloat(of("./film.css", ':root[data-look="lite"]:not([data-layout="compact"]) .film-art::after', "width") as string)).toBeLessThanOrEqual(240);
  });
  it("draws no still once the page is read further down, in either look", () => {
    expect(of("./film.css", ".film.low .film-art", "visibility")).toBe("hidden");
  });
});
