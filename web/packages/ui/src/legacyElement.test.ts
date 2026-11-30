import { describe, expect, it } from "vitest";
import { polyfillElementMethods } from "./legacy";

type El = { nodeType: number; name: string; parentNode: El | null; matches?: (s: string) => boolean; closest?: (s: string) => El | null };

describe("the DOM methods an old WebKit lacks", () => {
  const proto: Record<string, unknown> = { webkitMatchesSelector(this: El, s: string) { return this.name === s; } };
  const list: Record<string, unknown> = {};
  polyfillElementMethods(proto, list);
  const make = (name: string, parentNode: El | null): El => Object.assign(Object.create(proto) as El, { nodeType: 1, name, parentNode });

  it("takes matches from the prefixed one and walks up for closest", () => {
    const root = make("main", null);
    const leaf = make("button", make("div", root));
    expect(leaf.matches!("button")).toBe(true);
    expect(leaf.closest!("main")).toBe(root);
    expect(leaf.closest!("nav")).toBeNull();
  });

  it("gives a node list forEach", () => {
    expect(list.forEach).toBe(Array.prototype.forEach);
  });
});
