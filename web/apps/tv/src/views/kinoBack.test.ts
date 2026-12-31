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
const drawn = vi.hoisted(() => ({ n: 0 }));
vi.mock("./RunName", () => ({ RunName: () => { drawn.n++; return null; } }));
vi.mock("./EntryRow", () => ({ SearchEntry: () => null }));
vi.mock("./gatedImage", () => ({ useGatedImage: () => ({ ready: false, failed: false, from: undefined, finish: () => undefined }) }));
vi.mock("../state/whenNear", () => ({ whenNear: (_: unknown, __: unknown, ___: unknown, f: () => void) => { near.push(f); return () => undefined; }, whileNear: () => () => undefined }));
vi.mock("../state/rutube", async (original) => ({ ...(await original<typeof import("../state/rutube")>()), lookTube: async () => undefined }));
vi.mock("../state/kino", async (original) => ({ ...(await original<typeof import("../state/kino")>()), kinoHall: async () => HALL, kinoNews: async () => null, rowsOf: (_: unknown, words: Record<string, string>) => ROWS.map((r) => ({ ...r, name: `${words.clips} ${r.id}` })) }));

const proto = TestNode.prototype as unknown as Record<string, unknown>, had = { setAttribute: proto.setAttribute, addEventListener: proto.addEventListener };
const until = (what: () => unknown) => vi.waitFor(() => { if (!what()) throw new Error("not yet"); }, { timeout: 4000, interval: 5 });
/** Preact names an event as the engine does when it knows it there, else as it is written. */
const fire = (n: Live, names: string[], e: object = {}) => { for (const type of names) n.on?.[type]?.call(n, { type, ...e }); };
const press = async (id: string) => { await until(() => find(root, id)); fire(find(root, id) as Live, ["click", "Click"]); };

describe("the library under the remote", () => {
  beforeEach(() => {
    near.length = focused.length = 0;
    vi.stubGlobal("window", { addEventListener: () => undefined, removeEventListener: () => undefined });
    vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => undefined, removeItem: () => undefined });
    const none = () => undefined;
    vi.stubGlobal("document", { ...testDocument(), hidden: false, activeElement: null, addEventListener: none, removeEventListener: none, querySelector: () => null, documentElement: { lang: "ru", dataset: {}, setAttribute: none, removeAttribute: none, getAttribute: () => null } });
    proto.setAttribute = function (this: Live, k: string, v: string) { (this.attrs ??= {})[k] = v; };
    proto.addEventListener = function (this: Live, k: string, f: (e: unknown) => void) { (this.on ??= {})[k] = f; };
    Object.assign(proto, { querySelector: () => null, querySelectorAll: () => [], closest: () => null, getBoundingClientRect: () => ({ top: 0, bottom: 0, left: 0, right: 0 }) });
    Object.defineProperty(proto, "children", { configurable: true, get(this: TestNode) { return this.childNodes; } });
    root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
  });
  afterEach(() => {
    render(null, root as unknown as Element);
    vi.unstubAllGlobals();
    Object.assign(proto, had);
    for (const k of ["querySelector", "querySelectorAll", "closest", "getBoundingClientRect", "children"]) delete proto[k];
  });

  const open = async (onOpen: (it: unknown) => void = () => undefined, more: object = {}) => {
    const { KinoView } = await import("./KinoView");
    const none = () => undefined;
    render(h(KinoView as never, { marked: () => false, anyMarked: false, own: null, lists: [], onSources: none, continued: [], onOpen, onContinue: none, ...more } as never), root as unknown as Element);
  };

  it("the page itself is moved by ▼ from row to row, and a held arrow holds the pictures back", async () => {
    const { logoGate } = await import("@skmate/ui");
    await open();
    await until(() => find(root, "kn-r0-f0"));
    const screen = root.childNodes[0] as Live, page = screen.childNodes.find((x) => "scrollTop" in x) as unknown as { scrollTop: number; offsetTop: number };
    page.offsetTop = 190;
    fire(screen, ["keydown", "KeyDown"], { keyCode: 40, repeat: true });
    fire(screen, ["focusin", "FocusIn"], { target: { closest: () => ({ offsetTop: 990 }) } });
    expect(page.scrollTop).toBe(788);
    const go = vi.fn();
    logoGate.request("http://x.example/held.jpg", go);
    expect(go).not.toHaveBeenCalled();
    await until(() => go.mock.calls.length === 1);
  });

  it("finds the tile it was opened by, however far down its row stands", async () => {
    await open();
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

  it("draws no card anew when the screen around it is drawn again, and OK does what the last drawing says", async () => {
    await open();
    await until(() => find(root, "kn-r0-f0") && near.length >= 5);
    near.splice(0).forEach((f) => f());
    await until(() => find(root, "kn-studios-big"));
    for (let n = -1; n !== drawn.n;) { n = drawn.n; await new Promise((r) => setTimeout(r, 400)); } // each row has all its cards
    const was = drawn.n, opened = vi.fn();
    expect(was).toBeGreaterThan(40);
    await open(opened); // a film's page opened over it does this
    await new Promise((r) => setTimeout(r, 50));
    expect(drawn.n).toBe(was);
    await press("kn-r3-f2");
    expect(opened.mock.calls[0]?.[0]).toMatchObject({ id: "f2" });
  });

  it("still shows a favourite made or taken back on a film's page, and the rows named anew in another language", async () => {
    const said = (n: TestNode): string => n.childNodes.length > 0 ? n.childNodes.map(said).join("|") : n.data;
    const { kinoWords } = await import("./kinoWords");
    await open();
    await until(() => find(root, "kn-r0-f0"));
    expect(find(root, "kn-favs-f1")).toBeNull();
    const only = (...ids: string[]) => ({ anyMarked: ids.length > 0, marked: (it: { id: string }) => ids.indexOf(it.id) >= 0 });
    await open(undefined, only("f1"));
    await until(() => find(root, "kn-favs-f1"));
    await open(undefined, only("f1", "f2"));
    await until(() => find(root, "kn-favs-f2"));
    await open(undefined, only("f2"));
    await until(() => !find(root, "kn-favs-f1") && find(root, "kn-favs-f2"));
    const ru = kinoWords().clips as string;
    document.documentElement.lang = "en";
    const en = kinoWords().clips as string;
    expect(en).not.toBe(ru);
    await open(undefined, only("f2"));
    await until(() => said(root).indexOf(`${en} r0`) >= 0);
    expect(said(root)).not.toContain(`${ru} r`);
  });
});
