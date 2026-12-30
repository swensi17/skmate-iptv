import { afterEach, describe, expect, it, vi } from "vitest";
import { exitApp } from "./index";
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

  it("sees what the key itself has opened: Back right after OK stays in the app", () => {
    vi.useFakeTimers();
    const p = page(false), w = p.w as unknown as { document: { querySelector: unknown }; setTimeout: unknown; clearTimeout: unknown };
    let open = false;
    w.document.querySelector = () => (open ? {} : null);
    w.setTimeout = setTimeout; w.clearTimeout = clearTimeout;
    installWebBack(p.w, "browser", true);
    p.fire("keydown", { key: "Enter", keyCode: 13, isTrusted: true });
    open = true; // the film's page is drawn a moment after OK
    vi.advanceTimersByTime(400);
    expect(p.history.pushState).toHaveBeenCalledOnce();
    p.back();
    expect(p.escapes).toEqual(["Escape"]);
    vi.useRealTimers();
  });

  it("does not stand guard again once the app has asked to leave", () => {
    vi.useFakeTimers();
    const p = page(), w = p.w as unknown as { setTimeout: unknown; clearTimeout: unknown };
    w.setTimeout = setTimeout; w.clearTimeout = clearTimeout;
    vi.stubGlobal("window", { history: { length: 1 }, close: () => undefined });
    installWebBack(p.w, "browser", true);
    p.fire("keydown", { key: "ArrowDown", keyCode: 40, isTrusted: true });
    p.back();
    exitApp("browser");
    vi.advanceTimersByTime(3000);
    expect(p.history.pushState).toHaveBeenCalledOnce();
    vi.useRealTimers();
  });

  it("outside MSX a remote's keys leave history as it was", () => {
    const p = page();
    installWebBack(p.w, "browser", false);
    p.fire("keydown", { key: "ArrowDown", keyCode: 40, isTrusted: true });
    expect(p.history.pushState).not.toHaveBeenCalled();
  });
});

describe("Back from a phone's browser", () => {
  /** The page with touch input; [open]: a panel is up; [toast]: the note about leaving stands. */
  const phone = (now: { open: boolean; toast: boolean }) => {
    vi.useFakeTimers();
    const p = page();
    const w = p.w as unknown as { document: { documentElement: unknown; querySelector: unknown; activeElement: unknown }; setTimeout: unknown; clearTimeout: unknown };
    w.document.documentElement = { getAttribute: () => "touch" };
    w.document.querySelector = (q: string) => (q === ".home-exit-toast" ? now.toast : now.open) ? {} : null;
    w.document.activeElement = { dispatchEvent: (e: FakeKey) => { e.defaultPrevented = true; p.escapes.push(e.init.key); return true; } };
    w.setTimeout = setTimeout; w.clearTimeout = clearTimeout;
    installWebBack(p.w, "browser", false);
    return p;
  };
  afterEach(() => vi.useRealTimers());

  it("a held finger counts as a touch: its menu closes, the site stays", () => {
    const p = phone({ open: true, toast: false });
    let up = () => {};
    p.fire("touchstart", { target: { addEventListener: (_t: string, f: () => void) => { up = f; } } });
    up(); vi.advanceTimersByTime(10);
    expect(p.history.state).toBeTruthy();
    p.back();
    expect(p.escapes).toEqual(["Escape"]);
  });

  it("stands guard again after every Back, except while the note about leaving is shown", () => {
    const now = { open: false, toast: false }, p = phone(now);
    p.fire("click");
    p.back(); vi.advanceTimersByTime(150);
    expect(p.history.state).toBeTruthy();
    now.toast = true;
    p.back(); vi.advanceTimersByTime(150);
    expect(p.history.state).toBeNull();
    vi.advanceTimersByTime(2300);
    expect(p.history.state).toBeTruthy();
  });
});
