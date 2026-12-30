import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const read = (f: string) => readFileSync(new URL(`./${f}`, import.meta.url), "utf8");

describe("the pause mark in the middle", () => {
  const css = read("player.css"), view = read("PlayerView.tsx");
  it("goes while the controls are on screen, by a rule every engine knows", () => {
    expect(css).toContain(".tb-hud:not(.out) ~ .pv-paused { display: none; }");
    // `:has()` came with Chrome 105: a TV without it kept the mark over the panel. The tablet's own rule may use it.
    const bare = css.split("\n").filter((l) => l.includes(".pv-paused") && l.includes(":has(") && !l.includes('[data-layout="compact"]'));
    expect(bare).toEqual([]);
  });
  it("stands after the controls, else the rule finds nothing", () => {
    const hud = view.indexOf("tb-hud"), mark = view.indexOf("<PauseMark />");
    expect(hud).toBeGreaterThan(0);
    expect(mark).toBeGreaterThan(view.lastIndexOf('class="tb-tiles"'));
    expect(mark).toBeGreaterThan(hud);
    expect(view.slice(mark - 60, mark)).toContain("paused && !failed && !inert");
  });
});
