import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { TestNode, testDocument } from "../testDom";

const ROW = 300, COLS = 6;
const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));

describe("the cards of the library as the page goes", () => {
  let root: TestNode;
  beforeEach(() => {
    vi.stubGlobal("document", { ...testDocument(), documentElement: { dataset: {} } });
    vi.stubGlobal("window", { addEventListener: () => undefined, removeEventListener: () => undefined });
    // Six cards beside each other, 300 a row: all of a layout that is asked for.
    Object.defineProperty(TestNode.prototype, "children", { configurable: true, get(this: TestNode) { return this.childNodes; } });
    Object.defineProperty(TestNode.prototype, "offsetTop", { configurable: true, get(this: TestNode) { const i = this.parentNode?.childNodes.indexOf(this) ?? 0; return this.localName === "i" ? Math.floor(i / COLS) * ROW : 0; } });
    root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
  });
  afterEach(() => {
    render(null, root as unknown as Element);
    vi.unstubAllGlobals();
    for (const k of ["children", "offsetTop"]) delete (TestNode.prototype as unknown as Record<string, unknown>)[k];
  });

  it("are drawn anew only when other rows are to be made", async () => {
    const { KinoGrid } = await import("./KinoGrid");
    let scrolled: (() => void) | null = null, drawn = 0, first = "";
    const page = { scrollTop: 0, clientWidth: 1800, clientHeight: 900, addEventListener: (_: string, f: () => void) => { scrolled = f; }, removeEventListener: () => undefined };
    const items = Array.from({ length: 600 }, (_, i) => `c${i}`);
    const card = (it: string) => { if (drawn++ === 0) first = it; return h("i", { key: it }); };
    render(h(KinoGrid as never, { items, wide: false, page: { current: page }, top: 0, card } as never), root as unknown as Element);
    await vi.waitFor(() => { if (!scrolled) throw new Error("not yet"); }, { timeout: 3000, interval: 10 });
    await wait(50);
    const go = async (to: number) => { drawn = 0; page.scrollTop = to; scrolled!(); await wait(20); return drawn; };
    // Ten steps inside the first rows: nothing is made or looked through again.
    let steps = 0;
    for (let i = 1; i <= 10; i++) steps += await go(i * 20);
    expect(steps).toBe(0);
    // Far down: the cards of that place, those above it gone.
    expect(await go(30 * ROW)).toBeGreaterThan(COLS * 3);
    expect(Number(first.slice(1))).toBeGreaterThan(COLS * 20);
    expect(Number(first.slice(1))).toBeLessThanOrEqual(COLS * 30);
  });
});
