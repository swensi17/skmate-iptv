import { afterEach, describe, expect, it, vi } from "vitest";
import { forgetFailed, loadTwice } from "./again";

afterEach(() => { vi.unstubAllGlobals(); });

describe("a part of the app that did not load", () => {
  it("is asked for once more, not for ever", async () => {
    let asked = 0;
    await expect(loadTwice(async () => { if (++asked === 1) throw new Error("dropped"); return "screen"; }, 0)).resolves.toBe("screen");
    expect(asked).toBe(2);
    asked = 0;
    await expect(loadTwice(async () => { asked++; throw new Error("gone"); }, 0)).rejects.toThrow("gone");
    expect(asked).toBe(2);
  });

  it("is taken out of the loader of the old engines, what runs and what is on its way stays", () => {
    const registry = Symbol("registry");
    const run = { n: {}, e: null, C: {} }, coming = { n: {}, e: undefined, L: {} };
    const loads: Record<string, object> = { run, coming, failed: { n: {}, e: null, er: new Error("404"), L: {} }, parent: { n: {}, e: null, L: {} } };
    expect(forgetFailed({ [registry]: loads })).toBe(2);
    expect(Object.keys(loads)).toEqual(["run", "coming"]);
    expect(forgetFailed(undefined)).toBe(0);
  });

  it("gets its stylesheet linked anew; one that fails again is a failure, not a bare screen", async () => {
    let failed: ((e: unknown) => void) | undefined, there = false;
    vi.stubGlobal("document", { addEventListener: (_: string, f: (e: unknown) => void) => { failed = f; } });
    vi.resetModules();
    const { loadTwice: load2 } = await import("./again");
    const on: string[] = [];
    const link = (): Record<string, unknown> => ({ tagName: "LINK", rel: "stylesheet", href: "a.css", parentNode: { replaceChild: () => on.push("again") }, cloneNode: () => {
      const copy = link(), heard: Record<string, () => void> = {};
      copy.addEventListener = (type: string, f: () => void) => { heard[type] = f; };
      setTimeout(() => { if (there) heard.load?.(); else { failed?.({ target: copy }); heard.error?.(); } }, 0);
      return copy;
    } });
    const screen = async () => "screen";
    failed?.({ target: { tagName: "IMG" } });
    await expect(load2(screen, 0)).resolves.toBe("screen");
    expect(on).toHaveLength(0);
    // the script itself is there, only its stylesheet is not: twice asked, then said
    failed?.({ target: link() });
    await expect(load2(screen, 0)).rejects.toThrow("stylesheet not loaded: a.css");
    expect(on).toHaveLength(2);
    // asked for by hand later: the stylesheet comes before the screen does
    there = true;
    await expect(load2(screen, 0)).resolves.toBe("screen");
    expect(on).toHaveLength(3);
  });
});
