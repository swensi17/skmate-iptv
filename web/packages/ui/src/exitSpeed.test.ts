import { h, render } from "preact";
import { afterEach, describe, expect, it, vi } from "vitest";
import { EXIT_MS, Presence, setExitSpeed } from "./Presence";

/** The least of a DOM that shows whether something is drawn. */
function page() {
  const make = (nodeType: number, localName: string, data = ""): any => ({
    nodeType, localName, nodeName: localName, data, childNodes: [] as any[], attributes: [], style: {}, parentNode: null as any, ownerDocument: doc, namespaceURI: "x",
    get firstChild() { return this.childNodes[0] ?? null; },
    get nextSibling() { const all = this.parentNode?.childNodes ?? []; return all[all.indexOf(this) + 1] ?? null; },
    insertBefore(c: any, at: any) { c.parentNode?.removeChild(c); this.childNodes.splice(at ? this.childNodes.indexOf(at) : this.childNodes.length, 0, c); c.parentNode = this; return c; },
    appendChild(c: any) { return this.insertBefore(c, null); },
    removeChild(c: any) { this.childNodes.splice(this.childNodes.indexOf(c), 1); c.parentNode = null; },
    remove() { this.parentNode?.removeChild(this); },
    contains(c: any) { for (let n = c; n; n = n.parentNode) if (n === this) return true; return false; },
    setAttribute() { /* not looked at */ }, removeAttribute() { /* not looked at */ },
  });
  const doc: any = { createElement: (n: string) => make(1, n), createElementNS: (_: string, n: string) => make(1, n), createTextNode: (d: string) => make(3, "#text", d) };
  vi.stubGlobal("document", doc);
  return doc.createElement("div");
}

describe("what leaves the screen under another animation speed", () => {
  afterEach(() => { setExitSpeed(1); vi.useRealTimers(); vi.unstubAllGlobals(); });

  /** How long the sheet stays once it is closed, in steps of 10 ms. */
  const stays = async (k: number, ms?: number): Promise<number> => {
    vi.useFakeTimers();
    setExitSpeed(k);
    const root = page();
    const draw = (show: boolean) => render(h(Presence as any, { show, ...(ms === undefined ? {} : { ms }), children: () => h("i", null) }), root);
    draw(true);
    await vi.advanceTimersByTimeAsync(200);
    // Told from the timer it sets: when the effect that sets it runs is not the matter here.
    const set = vi.spyOn(globalThis, "setTimeout");
    draw(false);
    await vi.advanceTimersByTimeAsync(200);
    const asked = set.mock.calls.map((c) => Number(c[1] ?? 0)).filter((n) => n > 120);
    set.mockRestore();
    expect(root.childNodes.length).toBe(1);
    await vi.advanceTimersByTimeAsync(2000);
    expect(root.childNodes.length).toBe(0);
    render(null, root);
    return asked[0] as number;
  };

  it("is kept until its way out is over: slow it was cut off at two thirds, fast it stood in the way of the next", async () => {
    expect(await stays(1, 300)).toBe(300);
    expect(await stays(1.5, 300)).toBe(450);
    expect(await stays(2, 300)).toBe(600);
  });
  it("a side panel leaves in 240 ms, and nothing is taken away before that", async () => {
    expect(EXIT_MS).toBeGreaterThanOrEqual(240);
    expect(await stays(1)).toBe(EXIT_MS);
  });
});
