import { describe, expect, it, vi } from "vitest";
import { polyfillElementMethods, polyfillKeyName, polyfillKeyRepeat, polyfillPrefixedStyles } from "./legacy";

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

  it("scrolls an element where the engine has only scrollLeft and scrollTop (Chromium before 61)", () => {
    const strip = Object.assign(make("div", null), { scrollLeft: 100, scrollTop: 40 }) as unknown as HTMLElement;
    strip.scrollBy({ left: 300, behavior: "smooth" });
    expect([strip.scrollLeft, strip.scrollTop]).toEqual([400, 40]);
    strip.scrollTo({ top: 0 });
    expect([strip.scrollLeft, strip.scrollTop]).toEqual([400, 0]);
    strip.scrollTo(5, 6);
    expect([strip.scrollLeft, strip.scrollTop]).toEqual([5, 6]);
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

describe("KeyboardEvent.repeat where the engine has none", () => {
  const remote = () => {
    const on: Record<string, (e: unknown) => void> = {};
    const proto = {};
    expect(polyfillKeyRepeat(proto, { addEventListener: (type: string, f: unknown) => { on[type] = f as (e: unknown) => void; } })).toBe(true);
    const send = (type: string, keyCode: number) => { const e = Object.assign(Object.create(proto), { type, keyCode }) as { repeat: boolean }; on[type]!(e); return e.repeat; };
    return { down: (code: number) => send("keydown", code), up: (code: number) => send("keyup", code) };
  };

  it("a key pressed again without a release is held; short presses and another key are not", () => {
    const r = remote();
    expect([r.down(40), r.up(40), r.down(40), r.up(40)]).toEqual([false, false, false, false]);
    expect([r.down(40), r.down(40), r.down(40), r.up(40), r.down(40)]).toEqual([false, true, true, false, false]);
    expect([r.down(38), r.down(38)]).toEqual([false, true]);
  });

  it("a remote that never sends a release holds nothing", () => {
    const r = remote();
    expect([r.down(40), r.down(40), r.down(40)]).toEqual([false, false, false]);
  });

  it("a release that was lost does not hold the key for good", () => {
    vi.useFakeTimers();
    try {
      const r = remote();
      r.down(13); r.up(13); r.down(13);
      vi.advanceTimersByTime(600);
      expect(r.down(13)).toBe(true);
      vi.advanceTimersByTime(1100);
      expect(r.down(13)).toBe(false);
    } finally { vi.useRealTimers(); }
  });

  it("leaves an engine that has it alone", () => {
    expect(polyfillKeyRepeat({ repeat: false }, { addEventListener: () => { throw new Error("no listener"); } })).toBe(false);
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
