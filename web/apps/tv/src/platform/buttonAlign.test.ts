import { createRequire } from "node:module";
import { describe, expect, it } from "vitest";

const need = createRequire(import.meta.url);
const postcss = need("postcss") as (p: unknown[]) => { process(css: string, o: object): { css: string } };
const align = need("../../postcss/button-align.cjs") as ((o: object) => unknown) & { buttonClasses: (t: string) => Set<string> };
const run = (css: string, classes = ["a", "b"]) => postcss([align({ classes, base: /ui\.css$/ })]).process(css, { from: "/x/ui.css" }).css.replace(/\s+/g, " ").trim();

describe("what stands in a button, on the engine that forgets its align-items (#4991)", () => {
  it("is in the middle of the row, by one short rule", () => {
    expect(run(".a { display: flex; align-items: center }")).toBe("button > * { align-self: center } .a { display: flex; align-items: center }");
  });
  it("stands where a button asks for something else, or stretches when it says nothing", () => {
    expect(run(".a { display: flex; align-items: flex-start }")).toContain("button.a > * { align-self: flex-start }");
    expect(run(".x .a:focus { display: flex }")).toContain(".x button.a:focus > * { align-self: stretch }");
  });
  it("comes back to the middle where a later rule says so", () => {
    expect(run(".a { display: flex; align-items: stretch } .a.b { align-items: center }")).toContain("button.a.b > * { align-self: center }");
  });
  it("leaves out what is no button, and keeps a child's own place", () => {
    expect(run(".list { display: flex }")).not.toContain("button.list");
    expect(run(".c { align-self: flex-end }")).toContain(".c { align-self: flex-end !important }");
  });
  it("knows the classes of the buttons in the source", () => {
    expect(Array.from(align.buttonClasses('<button class="a b" onClick={f}><i class="n" /></button><button class={cls("c", p.on && "d")}>'))).toEqual(expect.arrayContaining(["a", "b", "c", "d"]));
  });
});
