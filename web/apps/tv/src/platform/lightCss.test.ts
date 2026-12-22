import { createRequire } from "node:module";
import { describe, expect, it } from "vitest";

const need = createRequire(import.meta.url);
const postcss = need("postcss") as (p: unknown[]) => { process(css: string, o: object): { css: string } };
const light = need("../../postcss/light-tv.cjs") as () => unknown;
const run = (css: string) => postcss([light()]).process(css, { from: undefined }).css.replace(/\s+/g, " ").trim();

describe("the light build's stylesheet", () => {
  it("leaves out shadows and filters, but not the player panel's backdrop", () => {
    expect(run(".a { color: red; box-shadow: 0 0 1px red; will-change: transform }")).toBe(".a { color: red }");
    expect(run(".b { filter: blur(2px) } .tp-hole { box-shadow: 0 0 0 3000px red }")).toBe(".tp-hole { box-shadow: 0 0 0 3000px red }");
  });
  it("leaves out the tablet layout and keeps what is said of everything else", () => {
    expect(run(':root[data-layout="compact"] .a, .b { top: 0 }')).toBe(".b { top: 0 }");
    expect(run(':root[data-layout="compact"] .a { top: 0 }')).toBe("");
    expect(run(':root:not([data-layout="compact"]) .a { top: 0 }')).toBe(':root:not([data-layout="compact"]) .a { top: 0 }');
    expect(run("@keyframes k { from { top: 0 } to { top: 1px } }")).toContain("to { top: 1px }");
  });
});
