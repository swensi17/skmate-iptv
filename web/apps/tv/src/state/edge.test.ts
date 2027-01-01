import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { contrast } from "./contrast";
import { EDGE_GROUND, edgeOf } from "./settings";

const css = (p: string) => readFileSync(new URL(p, import.meta.url), "utf8").replace(/\/\*[\s\S]*?\*\//g, "");
const TOKENS = css("../../../../packages/ui/src/tokens.css"), UI = css("../../../../packages/ui/src/ui.css");

/** Every solid ground of the page, by theme: each rule of tokens.css that names one. */
const grounds = Array.from(TOKENS.matchAll(/([^{}]+)\{([^}]*)\}/g)).flatMap(([, sel, body]) => {
  const light = /data-theme="light"/.test(sel!);
  return Array.from(body!.matchAll(/--st-(page|sheet-fill|card-fill|side-panel-fill|control-solid): *(#[0-9a-f]{6})\b/gi)).map((m) => ({ light, name: `${sel!.trim().slice(0, 60)} ${m[1]}`, hex: m[2]! }));
});

describe("the frame of the chosen item", () => {
  it("is 3 to 1 on every ground of every theme", () => {
    expect(grounds.filter((g) => g.light).length).toBeGreaterThan(2);
    expect(grounds.filter((g) => !g.light).length).toBeGreaterThan(15);
    for (const g of grounds) expect(contrast(g.light ? "#121212" : "#ffffff", g.hex), g.name).toBeGreaterThanOrEqual(3);
  });
  it("keeps that with any coloured accent", () => {
    for (const hue of ["#2b6cff", "#ffd400", "#e5484d", "#101010", "#fafafa", "#30a46c", "#8e4ec6"]) {
      for (const g of grounds) expect(contrast(edgeOf(hue, !g.light)!, g.hex), `${hue} ${g.name}`).toBeGreaterThanOrEqual(3);
      expect(contrast(edgeOf(hue, true)!, EDGE_GROUND.dark)).toBeGreaterThanOrEqual(3);
      expect(contrast(edgeOf(hue, false)!, EDGE_GROUND.light)).toBeGreaterThanOrEqual(3);
    }
    expect(edgeOf(null, true)).toBeNull();
  });
  it("is an outline; the engines without variables have a light theme with dark parts, and one blue for both", () => {
    expect(UI).toMatch(/\.st-focusable:focus[^{]*\{ outline: var\(--st-edge-w\) solid var\(--st-edge\)/);
    const blue = /\.old-tv\[data-theme="light"\][^{]*\.st-focusable:focus[^{]*\{ outline-color: (#[0-9a-f]{6}); \}/.exec(UI)![1]!;
    for (const ground of ["#fbfaf9", "#eff2f5", "#232629", "#303336", "#ffffff"]) expect(contrast(blue, ground), ground).toBeGreaterThanOrEqual(3);
  });
  it("stays on the cards of the light build, whose own frames are shadows it drops", () => {
    for (const [, sel] of UI.matchAll(/([^{}]*:focus[^{}]*)\{ outline: none; \}/g)) if (/kn-card/.test(sel!)) for (const one of sel!.split(",")) expect(one).toContain(":not(.old-tv)");
  });
  it("leaves the words of a chosen button readable on the light build, where they are always dark", () => {
    const fill = /\.old-tv\[data-theme="light"\] \.st-button[^{]*:focus[^{]*\{ background: (#[0-9a-f]{6}); \}/.exec(UI)![1]!;
    expect(contrast("#121212", fill)).toBeGreaterThanOrEqual(4.5);
  });
  it("casts no shade in the light look", () => {
    for (const [, sel] of UI.matchAll(/([^{}]*:focus[^{}]*)\{[^}]*0 5px 0 10px/g)) expect(sel).toMatch(/data-look="full"/);
  });
});
