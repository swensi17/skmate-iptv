import { h, render } from "preact";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { TestNode, testDocument } from "../testDom";

const focused = vi.fn();
vi.mock("@skmate/ui", async (original) => ({ ...(await original<typeof import("@skmate/ui")>()), focusFirst: (...a: unknown[]) => focused(...a) }));
vi.mock("../state/journal", () => ({ note: () => undefined }));

type Live = TestNode & { on?: Record<string, (e: unknown) => void> };
const proto = TestNode.prototype as unknown as Record<string, unknown>, had = proto.addEventListener;
const reload = vi.fn();
let root: TestNode, keys: Array<(e: unknown) => void>, online: boolean;
const words = (n: TestNode): string => n.data + n.childNodes.map(words).join(" ");
const button = (n: Live): Live | null => { if (n.localName === "button") return n; for (const c of n.childNodes) { const b = button(c); if (b) return b; } return null; };
const until = (what: () => unknown) => vi.waitFor(() => { if (!what()) throw new Error("not yet"); }, { timeout: 3000, interval: 5 });
const press = () => { const b = button(root) as Live; for (const k of ["click", "Click"]) b.on?.[k]?.call(b, { type: k }); };

beforeEach(() => {
  keys = []; online = true;
  vi.stubGlobal("window", { addEventListener: (type: string, f: (e: unknown) => void) => { if (type === "keydown") keys.push(f); }, removeEventListener: () => undefined });
  vi.stubGlobal("document", { ...testDocument(), querySelector: () => null, querySelectorAll: () => [], documentElement: { lang: "ru", dataset: {} } });
  vi.stubGlobal("location", { protocol: "https:", href: "https://tv.example/#x", reload });
  vi.stubGlobal("fetch", async () => { if (!online) throw new Error("no line"); return { ok: true }; });
  proto.addEventListener = function (this: Live, k: string, f: (e: unknown) => void) { (this.on ??= {})[k] = f; };
  root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
});
afterEach(() => { render(null, root as unknown as Element); proto.addEventListener = had; vi.unstubAllGlobals(); reload.mockClear(); focused.mockClear(); });

const show = async (load: () => Promise<never>, props: object = {}) => {
  const { lazyView } = await import("./lazyView");
  render(h(lazyView(load, 0) as never, props as never), root as unknown as Element);
};
const Screen = () => h("p", null, "the screen");

it("a part that failed once is fetched again without a word", async () => {
  let asked = 0;
  await show(async () => { if (++asked === 1) throw new Error("dropped"); return Screen as never; });
  await until(() => words(root).includes("the screen"));
  expect(asked).toBe(2);
});

it("a part that does not come is said, with a button under the remote; by hand it is tried again", async () => {
  let asked = 0, there = false;
  await show(async () => { asked++; if (!there) throw new Error("404"); return Screen as never; });
  await until(() => button(root));
  expect(asked).toBe(2);
  expect(words(root)).toContain("Экран не загрузился");
  await until(() => focused.mock.calls.length > 0);
  there = true;
  press();
  await until(() => words(root).includes("the screen"));
  expect(reload).not.toHaveBeenCalled();
});

it("a newer version is out: the second refusal opens the app anew, but never without a line", async () => {
  online = false;
  let asked = 0;
  await show(async () => { asked++; throw new Error("404"); });
  await until(() => button(root));
  press();
  await until(() => asked === 4);
  await until(() => button(root));
  expect(reload).not.toHaveBeenCalled();
  online = true;
  press();
  await until(() => reload.mock.calls.length > 0);
});

it("Back closes a screen over the page that did not come, and leaves a section to the app", async () => {
  const onExit = vi.fn(), e = { key: "Escape", keyCode: 27, preventDefault: vi.fn(), stopImmediatePropagation: vi.fn() };
  await show(async () => { throw new Error("404"); }, { onExit });
  await until(() => button(root));
  keys.forEach((f) => f(e));
  expect(onExit).toHaveBeenCalledTimes(1);
  render(null, root as unknown as Element);
  keys.length = 0; e.preventDefault.mockClear();
  await show(async () => { throw new Error("404"); });
  await until(() => button(root));
  keys.forEach((f) => f(e));
  expect(e.preventDefault).not.toHaveBeenCalled();
});

it("a package on the TV is always there to be opened anew", async () => {
  const { canReopen } = await import("./lazyView");
  online = false;
  expect(await canReopen({ protocol: "file:", href: "file:///app/index.html" })).toBe(true);
  expect(await canReopen({ protocol: "https:", href: "https://tv.example/" })).toBe(false);
});

/** Where the app can count how often it opened itself anew. */
const counted = () => {
  const kept = new Map<string, string>();
  const store = { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => void kept.set(k, v) };
  vi.stubGlobal("sessionStorage", store);
  return store;
};

it("an engine that remembers the failure gets a new page by itself, without the message", async () => {
  counted();
  await show(async () => { throw new Error("remembered"); });
  await until(() => reload.mock.calls.length > 0);
  expect(words(root)).not.toContain("Экран не загрузился");
});

it("without a line the app does not reload by itself", async () => {
  counted(); online = false;
  await show(async () => { throw new Error("no line"); });
  await until(() => button(root));
  expect(reload).not.toHaveBeenCalled();
});

it("a part broken for good is said after two new pages", async () => {
  const { mayReopen } = await import("./lazyView");
  const store = counted();
  expect(mayReopen(1_000, store)).toBe(true);
  expect(mayReopen(2_000, store)).toBe(true);
  expect(mayReopen(3_000, store)).toBe(false);
  expect(mayReopen(200_000, store)).toBe(true);
  expect(mayReopen(1_000, null)).toBe(false);
  store.setItem("skmate.reopened.v1", JSON.stringify([Date.now(), Date.now()]));
  await show(async () => { throw new Error("gone"); });
  await until(() => button(root));
  expect(reload).not.toHaveBeenCalled();
});
