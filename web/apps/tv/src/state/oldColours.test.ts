import { readFileSync, readdirSync } from "node:fs";
import { createRequire } from "node:module";
import { describe, expect, it } from "vitest";
import { recoloured } from "./oldColours";

const need = createRequire(import.meta.url);
const postcss = need("postcss") as (p: unknown[]) => { process(css: string, o: object): { css: string } };
const at = (p: string) => new URL(`../../${p}`, import.meta.url);
const base = ["../../packages/ui/src/tokens.css", "../../packages/ui/src/ui.css", "src/app.css"];
const files = [...base, ...readdirSync(at("src/views")).filter((f) => f.endsWith(".css")).map((f) => `src/views/${f}`)];
const bare = (css: string) => css.replace(/\/\*[\s\S]*?\*\//g, "");
/** The light build's stylesheet, as its plugins write it. */
const sheet = (() => {
  const light = need("../../postcss/light-tv.cjs") as () => unknown;
  const inline = need("../../postcss/inline-vars.cjs") as (o: object) => unknown;
  return bare(files.map((f) => postcss([light(), inline({ files: base.map((b) => at(b)) })]).process(readFileSync(at(f), "utf8"), { from: undefined }).css).join("\n"));
})();
const root = (a: Record<string, string>) => (n: string) => (a[n] === undefined ? null : a[n]!);
/** The last value an engine without var() reads in the first rule of [selector] that has [prop]. */
const reads = (css: string, selector: string, prop: string): string | undefined => {
  const esc = selector.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  for (const m of Array.from(css.matchAll(new RegExp(`(?<=^|[},])\\s*${esc}\\s*(?:,[^{}]*)?\\{([^{}]*)\\}`, "g")))) {
    const all = m[1]!.split(";").map((d) => d.trim()).filter((d) => d.startsWith(`${prop}:`) && !d.includes("var("));
    if (all.length) return all[all.length - 1]!.slice(prop.length + 1).trim();
  }
  return undefined;
};

describe("the themes of the light build without CSS variables", () => {
  it("writes nothing for the dark theme with the usual accent", () => {
    expect(recoloured(sheet, root({ "data-theme": "dark" }), {})).toBe(sheet);
  });

  it("turns the page, the words and the lists light", () => {
    const css = recoloured(sheet, root({ "data-theme": "light" }), {});
    expect(reads(css, "html", "background")).toBe("#fbfaf9");
    expect(reads(css, "html", "color") ?? reads(css, "html, body", "color")).toBe("#121212");
    expect(reads(css, ".st-sheet", "background")).toBe("#ffffff");
    expect(reads(css, ".ltile-prog", "color")).toBe("#474645");
    expect(reads(css, ".home-title", "color")).toBe("#121212");
  });

  it("keeps what lies over the film dark there", () => {
    const css = recoloured(sheet, root({ "data-theme": "light" }), {});
    expect(reads(css, ".tp-row-name .n", "color")).toBe("#a9adb2");
    expect(reads(css, ".terms-title", "color")).toBe("#f1f2f3");
    // One rule for the page's narrow column and the player's: each has its own.
    expect(css).toMatch(/\.home-3col\.guide-on \.lrow \.mini-num[^{}]*\{[^{}]*color:\s*#7e7e7d/);
    expect(css).toMatch(/,\.tp-guide-on \.tp-row \.mini-num\{[^{}]*color:\s*#a9adb2/);
    expect(css).toMatch(/\.tp-in \.gs[^{}]*\{[^{}]*#(f1f2f3|a9adb2|d7dade)/);
  });

  it("has the black theme, the tones and an accent of one's own", () => {
    expect(reads(recoloured(sheet, root({ "data-theme": "dark", "data-black": "" }), {}), "html", "background")).toBe("#000000");
    expect(reads(recoloured(sheet, root({ "data-theme": "dark", "data-tone": "forest" }), {}), "html", "background")).toBe("#0f1d17");
    const own = recoloured(sheet, root({ "data-theme": "dark" }), { "--st-blue": "#6FDB94" });
    expect(reads(own, ".ltile-bar i", "background")).toBe("#6FDB94");
    expect(reads(own, "html", "background")).toBe("#232629");
  });

  it("leaves no colour of the dark page in a plain value of the light theme", () => {
    const css = recoloured(sheet, root({ "data-theme": "light" }), {});
    const left: string[] = [];
    for (const m of Array.from(css.matchAll(/([^{}]*)\{([^{}]*)\}/g))) {
      if (/\.(tp-|terms)|data-theme/.test(m[1]!)) continue;
      const d = m[2]!.split(";").map((x) => x.trim());
      d.forEach((x, i) => { if (/var\(--(st-page|st-text|page|text)\)/.test(x) && /#232629|#f1f2f3/.test(d[i - 1] ?? "")) left.push(`${m[1]!.trim()} ${d[i - 1]}`); });
    }
    expect(left).toEqual([]);
  });
});
