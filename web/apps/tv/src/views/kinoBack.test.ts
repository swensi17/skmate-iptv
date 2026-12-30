import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { TestNode, testDocument } from "../testDom";

const film = (id: string) => ({ id, name: id, category: "", poster: "", kino: { id, k: "m", n: id, y: 2010, g: [], c: [], s: "studios", v: 1, r: 7, p: "", d: "", x: [], o: ["big"] } });
const FILMS = Array.from({ length: 8 }, (_, i) => film(`f${i}`));
/** Six rows of films, and far below them the studios. */
const ROWS = [...Array.from({ length: 6 }, (_, i) => ({ id: `r${i}`, name: `r${i}`, look: "poster", items: FILMS })), { id: "studios", name: "studios", look: "studio", tiles: [{ id: "big", name: "Big", pic: "", of: "studio" }] }];
const HALL = { films: FILMS, studios: [{ id: "big", name: "Big", pic: "" }], sets: [], tubes: [], top: [] };
const near: Array<() => void> = [];
const focused: Array<[string | undefined, boolean]> = [];
let root: TestNode;
type Live = TestNode & { attrs?: Record<string, string>; on?: Record<string, (e: unknown) => void> };
const find = (n: Live, id: string): Live | null => { if (n.attrs?.["data-focus"] === id) return n; for (const c of n.childNodes) { const x = find(c, id); if (x) return x; } return null; };

vi.mock("@skmate/ui", async (original) => ({
  ...(await original<typeof import("@skmate/ui")>()), useLayout: () => ({ layout: "tv" }), useOwnBack: () => undefined, Icon: () => null, Menu: () => null, MenuItem: () => null,
  focusFirst: (_: unknown, id?: string) => { focused.push([id, !!id && !!find(root, id)]); },
}));
vi.mock("./VodView", () => ({ Poster: () => null }));
vi.mock("./RunName", () => ({ RunName: () => null }));
vi.mock("./EntryRow", () => ({ SearchEntry: () => null }));
vi.mock("./gatedImage", () => ({ useGatedImage: () => ({ ready: false, failed: false, from: undefined, finish: () => undefined }) }));
vi.mock("../state/whenNear", () => ({ whenNear: (_: unknown, __: unknown, ___: unknown, f: () => void) => { near.push(f); return () => undefined; }, whenFar: () => () => undefined }));
vi.mock("../state/rutube", async (original) => ({ ...(await original<typeof import("../state/rutube")>()), lookTube: async () => undefined }));
vi.mock("../state/kino", async (original) => ({ ...(await original<typeof import("../state/kino")>()), kinoHall: async () => HALL, kinoNews: async () => null, rowsOf: () => ROWS }));

const proto = TestNode.prototype as unknown as Record<string, unknown>, had = { setAttribute: proto.setAttribute, addEventListener: proto.addEventListener };
const until = (what: () => unknown) => vi.waitFor(() => { if (!what()) throw new Error("not yet"); }, { timeout: 4000, interval: 5 });
const press = async (id: string) => { await until(() => find(root, id)); const n = find(root, id) as Live; for (const type of ["click", "Click"]) n.on?.[type]?.call(n, { type }); };

describe("back from a studio in the library", () => {
  beforeEach(() => {
    near.length = focused.length = 0;
    vi.stubGlobal("window", { addEventListener: () => undefined, removeEventListener: () => undefined });
    vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => undefined, removeItem: () => undefined });
    const none = () => undefined;
    vi.stubGlobal("document", { ...testDocument(), hidden: false, activeElement: null, addEventListener: none, removeEventListener: none, querySelector: () => null, documentElement: { lang: "ru", dataset: {}, setAttribute: none, removeAttribute: none, getAttribute: () => null } });
    proto.setAttribute = function (this: Live, k: string, v: string) { (this.attrs ??= {})[k] = v; };
    proto.addEventListener = function (this: Live, k: string, f: (e: unknown) => void) { (this.on ??= {})[k] = f; };
    Object.assign(proto, { querySelector: () => null, querySelectorAll: () => [], closest: () => null, getBoundingClientRect: () => ({ top: 0, bottom: 0, left: 0, right: 0 }) });
    root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
  });
  afterEach(() => {
    render(null, root as unknown as Element);
    vi.unstubAllGlobals();
    Object.assign(proto, had);
    for (const k of ["querySelector", "querySelectorAll", "closest", "getBoundingClientRect"]) delete proto[k];
  });

  it("finds the tile it was opened by, however far down its row stands", async () => {
    const { KinoView } = await import("./KinoView");
    const none = () => undefined;
    render(h(KinoView as never, { marked: () => false, anyMarked: false, own: null, lists: [], onSources: none, continued: [], onOpen: none, onContinue: none } as never), root as unknown as Element);
    const tile = "kn-studios-big";
    await until(() => find(root, "kn-r0-f0") && near.length >= 5);
    expect(find(root, tile)).toBeNull(); // far below: not made yet
    near.splice(0).forEach((f) => f());
    await until(() => find(root, tile));
    (document as unknown as { activeElement: unknown }).activeElement = { dataset: { focus: tile } };
    await press(tile);
    await until(() => find(root, "kn-g-f0"));
    await press("kn-f-clear");
    await until(() => focused.length > 0);
    // The row was made in time: the tile is there to be focused.
    expect(focused).toEqual([[tile, true]]);
  });
});
