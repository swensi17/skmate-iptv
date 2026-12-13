import { afterEach, describe, expect, it, vi } from "vitest";
import { installWebBack } from "./webBack";

afterEach(() => vi.unstubAllGlobals());

class FakeKey {
  defaultPrevented = false;
  constructor(readonly type: string, readonly init: { key: string }) {}
}

/** A page with a player open, as MSX shows it: history, listeners and the Escape the app gets. */
function page(open = true) {
  vi.stubGlobal("KeyboardEvent", FakeKey);
  const on: Record<string, ((e: unknown) => void)[]> = {};
  const add = (t: string, f: (e: unknown) => void) => { (on[t] ??= []).push(f); };
  const escapes: string[] = [];
  const history = { state: null as unknown, pushState: vi.fn((s: unknown) => { history.state = s; }) };
  const doc = {
    documentElement: { getAttribute: () => "keys" },
    querySelector: () => (open ? {} : null),
    activeElement: { dispatchEvent: (e: FakeKey) => { escapes.push(e.init.key); return true; } },
    addEventListener: add,
    removeEventListener: vi.fn(),
  };
  const w = { document: doc, history, addEventListener: add, removeEventListener: vi.fn(), setTimeout: () => 0, clearTimeout: vi.fn() };
  const fire = (t: string, e: unknown = {}) => on[t]?.forEach((f) => f(e));
  const back = () => { history.state = null; fire("popstate"); };
  return { w: w as unknown as Window, history, escapes, fire, back };
}

describe("Back from Media Station X", () => {
  it("closes what is open instead of leaving the app", () => {
    const p = page();
    installWebBack(p.w, "browser", true);
    p.fire("keydown", { key: "ArrowDown", keyCode: 40, isTrusted: true });
    expect(p.history.pushState).toHaveBeenCalledOnce();
    p.back();
    expect(p.escapes).toEqual(["Escape"]);
  });

  it("runs a Back the page already saw once only", () => {
    const p = page();
    installWebBack(p.w, "browser", true);
    p.fire("keydown", { key: "ArrowDown", keyCode: 40, isTrusted: true });
    p.fire("keydown", { key: "GoBack", keyCode: 461, isTrusted: true });
    p.back();
    expect(p.escapes).toEqual([]);
  });

  it("leaves history alone at the top of the app", () => {
    const p = page(false);
    installWebBack(p.w, "browser", true);
    p.fire("keydown", { key: "ArrowDown", keyCode: 40, isTrusted: true });
    expect(p.history.pushState).not.toHaveBeenCalled();
  });

  it("outside MSX a remote's keys leave history as it was", () => {
    const p = page();
    installWebBack(p.w, "browser", false);
    p.fire("keydown", { key: "ArrowDown", keyCode: 40, isTrusted: true });
    expect(p.history.pushState).not.toHaveBeenCalled();
  });
});
