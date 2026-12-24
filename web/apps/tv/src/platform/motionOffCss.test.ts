import { createRequire } from "node:module";
import { describe, expect, it } from "vitest";

const need = createRequire(import.meta.url);
const postcss = need("postcss") as (p: unknown[]) => { process(css: string, o: object): { css: string } };
const motionOff = need("../../postcss/motion-off.cjs") as () => unknown;
const run = (css: string) => postcss([motionOff()]).process(css, { from: undefined }).css.replace(/\s+/g, " ").trim();
const OFF = ':root[data-motion="off"]';

describe("motion off, said only of what moves", () => {
  it("leaves out the rule on every element and its ::before and ::after", () => {
    expect(run(`${OFF} *, ${OFF} *::before, ${OFF} *::after { transition-duration: 0ms !important }`)).toBe("");
    expect(run(`${OFF} .a { opacity: 1 }`)).toBe(`${OFF} .a { opacity: 1 }`);
  });
  it("makes each transition and animation instant, every selector of the rule", () => {
    expect(run(".a, .b::before { transition: opacity 1s }")).toMatch(/\[data-motion="off"\] \.a, ?:root\[data-motion="off"\] \.b::before { transition-duration: 0ms !important/);
    expect(run('html.old-tv .a { animation: k 1s }')).toContain('html[data-motion="off"].old-tv .a { animation-duration: 0ms !important');
  });
  it("keeps the short moves of a slow TV above the rules it makes", () => {
    expect(run(':root[data-motion-pref="auto"] .d { animation-duration: 1s !important }')).toBe(':root:root:root:root:root[data-motion-pref="auto"] .d { animation-duration: 1s !important }');
  });
  it("keeps the loading ticks, which turn whatever the setting, above them too", () => {
    expect(run(":root[data-motion] .t { animation-duration: 1s !important }")).toBe(":root:root:root:root:root[data-motion] .t { animation-duration: 1s !important }");
  });
  it("leaves alone what stands still, what runs whatever the setting, and the frames of an animation", () => {
    for (const css of [".a { transition: none }", ".a { animation-duration: 1s !important }", `${OFF} .a { transition: none }`, "@keyframes k { from { top: 0 } }"]) expect(run(css)).toBe(css);
  });
});
