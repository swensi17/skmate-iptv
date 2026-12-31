import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { dockRect } from "./PlayerPanel";

const read = (f: string) => readFileSync(new URL(f, import.meta.url), "utf8");

describe("the menu and the categories of the player's panel", () => {
  const css = read("./player.css"), code = read("./PlayerPanel.tsx");
  it("lie over the list: no rule moves or narrows what is under them", () => {
    expect(css).not.toMatch(/tp-shift|tp-list\.narrow|\.tp-group\.menu \{/);
    expect(code).not.toMatch(/translateX/);
    expect(dockRect.length).toBeLessThanOrEqual(2);
  });
  it("stand side by side: the categories step beside the menu at once", () => {
    expect(css).toContain(".tp-group.menu .tp-cats { left: 84px; }");
    expect(/\.tp-cats \{[^}]*\}/.exec(css)?.[0]).not.toMatch(/animation|transition|opacity/);
  });
  it("close by a press beside them, which reaches nothing under it", () => {
    expect(code).toContain('<div class="tp-away" onClick={closeSide} />');
    expect(code.indexOf('class="tp-away"')).toBeGreaterThan(code.indexOf('class="tp-under"'));
    expect(code.indexOf('class="tp-away"')).toBeLessThan(code.indexOf('class="tp-cats"'));
  });
});
