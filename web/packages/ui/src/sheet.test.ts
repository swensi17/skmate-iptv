import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Drawer } from "./Drawer";

/** The least of a DOM that keeps what is said of an element and what it listens to. */
function page() {
  const make = (nodeType: number, localName: string, data = ""): any => ({
    nodeType, localName, nodeName: localName, data, childNodes: [] as any[], attributes: [], style: {}, attrs: {} as Record<string, string>, on: {} as Record<string, (e: unknown) => void>, parentNode: null as any, ownerDocument: doc, namespaceURI: "x",
    get firstChild() { return this.childNodes[0] ?? null; },
    get nextSibling() { const all = this.parentNode?.childNodes ?? []; return all[all.indexOf(this) + 1] ?? null; },
    insertBefore(c: any, at: any) { c.parentNode?.removeChild(c); this.childNodes.splice(at ? this.childNodes.indexOf(at) : this.childNodes.length, 0, c); c.parentNode = this; return c; },
    appendChild(c: any) { return this.insertBefore(c, null); },
    removeChild(c: any) { this.childNodes.splice(this.childNodes.indexOf(c), 1); c.parentNode = null; },
    remove() { this.parentNode?.removeChild(this); },
    contains(c: any) { for (let n = c; n; n = n.parentNode) if (n === this) return true; return false; },
    setAttribute(k: string, v: string) { this.attrs[k] = v; }, removeAttribute(k: string) { delete this.attrs[k]; },
    addEventListener(k: string, f: (e: unknown) => void) { this.on[k.toLowerCase()] = f; }, removeEventListener(k: string) { delete this.on[k.toLowerCase()]; },
  });
  const doc: any = { activeElement: null, createElement: (n: string) => make(1, n), createElementNS: (_: string, n: string) => make(1, n), createTextNode: (d: string) => make(3, "#text", d) };
  vi.stubGlobal("document", doc);
  return doc.createElement("div");
}
const byClass = (n: any, c: string): any => { if ((n.attrs?.class ?? "").split(" ").indexOf(c) >= 0) return n; for (const x of n.childNodes) { const got = byClass(x, c); if (got) return got; } return null; };

describe("the settings as a screen", () => {
  let root: any, closed: number, went: number;
  beforeEach(() => { root = page(); closed = went = 0; });
  afterEach(() => { render(null, root); vi.unstubAllGlobals(); });
  const draw = (back: boolean) => render(h(Drawer, { variant: "sheet", label: "Ещё", title: "Ещё", onClose: () => { closed++; }, back: back ? { label: "Назад", go: () => { went++; } } : undefined, children: h("i", null) }), root);

  it("a press on the empty side of it does nothing", () => {
    draw(true);
    for (const c of ["st-sheet-layer", "st-sheet"]) expect(byClass(root, c).on.click).toBeUndefined();
    expect(closed).toBe(0);
  });
  it("the arrow goes back, is not in the remote's order and takes no focus from the row", () => {
    draw(true);
    const arrow = byClass(root, "st-sheet-back");
    expect([arrow.attrs["aria-label"], String(arrow.attrs.tabIndex ?? arrow.tabIndex), arrow.attrs["data-focus"]]).toEqual(["Назад", "-1", undefined]);
    let held = false;
    arrow.on.mousedown.call(arrow, { type: "mousedown", preventDefault: () => { held = true; } });
    arrow.on.mousedown.call(arrow, { type: "MouseDown", preventDefault: () => { held = true; } });
    arrow.on.click.call(arrow, { type: "click" });
    arrow.on.click.call(arrow, { type: "Click" });
    expect([held, went > 0]).toEqual([true, true]);
  });
  it("a phone has its own and gets no second one", () => {
    draw(false);
    expect(byClass(root, "st-sheet-back")).toBeNull();
    expect(byClass(root, "st-sheet-title")).not.toBeNull();
  });
});
