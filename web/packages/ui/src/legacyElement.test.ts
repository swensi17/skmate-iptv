import { describe, expect, it } from "vitest";
import { polyfillElementMethods, polyfillKeyName, polyfillPrefixedStyles } from "./legacy";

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

describe("KeyboardEvent.key where the engine sends only the code", () => {
  it("names arrows, OK, digits and letters", () => {
    const proto = {};
    expect(polyfillKeyName(proto)).toBe(true);
    const press = (keyCode: number, shiftKey = false) => (Object.assign(Object.create(proto), { keyCode, shiftKey }) as { key: string }).key;
    expect([press(40), press(13), press(27), press(53), press(101), press(65), press(65, true), press(461)])
      .toEqual(["ArrowDown", "Enter", "Escape", "5", "5", "a", "A", "Unidentified"]);
  });

  it("leaves an engine that has it alone", () => {
    expect(polyfillKeyName({ key: "x" })).toBe(false);
  });
});

describe("polyfillPrefixedStyles", () => {
  it("an engine with only the -webkit- names gets the plain ones; one that has them is left alone", () => {
    class Old { webkitTransform = ""; webkitTransition = ""; }
    const old = new Old() as unknown as Record<string, string>;
    expect(polyfillPrefixedStyles(old, Old.prototype)).toEqual(["transform", "transition"]);
    old.transform = "translateY(92px)";
    expect(old.webkitTransform).toBe("translateY(92px)");
    expect(old.transform).toBe("translateY(92px)");
    old.transform = "";
    expect(old.webkitTransform).toBe("");
    class Now { transform = ""; webkitTransform = ""; }
    expect(polyfillPrefixedStyles(new Now(), Now.prototype)).toEqual([]);
  });
});
