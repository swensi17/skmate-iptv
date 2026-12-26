import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { trimEdges } from "./edges";

/** No page here: a list and its rows as the rule sees them, each told where it stands. */
interface Fake { children: Fake[]; classes: Set<string>; focus: () => void; [k: string]: unknown }
const fake = (tagName: string, top: number, height: number): Fake => {
  const el: Fake = { tagName, children: [], classes: new Set(), firstChild: null, offsetHeight: height, focus: () => { doc.activeElement = el; } };
  Object.assign(el, {
    classList: { add: (c: string) => el.classes.add(c), remove: (c: string) => el.classes.delete(c), contains: (c: string) => el.classes.has(c) },
    matches: () => false, hasAttribute: () => false, contains: (x: unknown) => x === el,
  });
  return at(el, top, height);
};
const at = (el: Fake, top: number, height: number): Fake => { el.getBoundingClientRect = () => ({ top, bottom: top + height, height, width: 100 }); return el; };
const doc: { activeElement: unknown; documentElement: { contains: () => boolean } } = { activeElement: null, documentElement: { contains: () => true } };
const list = (scrolled: number, rows = 6): Fake => {
  const box = fake("DIV", 0, 100);
  for (let i = 0; i < rows; i++) box.children.push(fake("BUTTON", i * 40 - scrolled, 40));
  return box;
};
const trim = (box: Fake) => trimEdges(box as unknown as HTMLElement);
const hidden = (box: Fake) => box.children.map((x, i) => (x.classes.has("edge-cut") ? i : -1)).filter((i) => i >= 0);

describe("rows at the edge of a list", () => {
  beforeEach(() => { doc.activeElement = null; vi.stubGlobal("document", doc); vi.stubGlobal("window", { innerHeight: 1080 }); vi.stubGlobal("getComputedStyle", () => ({ position: "static" })); });
  afterEach(() => vi.unstubAllGlobals());
  it("one that does not fit whole is not shown, at either end", () => {
    const box = list(0);
    trim(box);
    expect(hidden(box)).toEqual([2]);
    const mid = list(10);
    trim(mid);
    expect(hidden(mid)).toEqual([0, 2]);
  });
  it("comes back once there is room for it", () => {
    const box = list(0);
    trim(box);
    at(box.children[2]!, 60, 40);
    at(box.children[3]!, 100, 40);
    trim(box);
    expect(hidden(box)).toEqual([]);
  });
  it("the one with the focus stays", () => {
    const box = list(0);
    box.children[2]!.focus();
    trim(box);
    expect(hidden(box)).toEqual([]);
  });
  it("a long list is looked up from the first row in sight", () => {
    const box = list(4010, 300);
    trim(box);
    expect(hidden(box)).toEqual([100, 102]);
  });
});
