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
    const page = (ok: boolean) => {
      const good = { sheet: {} };
      const swapped: unknown[] = [];
      const bad = { sheet: null, href: "a.css", cloneNode: () => ({ addEventListener: (type: string, f: () => void) => { if (type === (ok ? "load" : "error")) setTimeout(f, 0); } }),
        parentNode: { replaceChild: (to: unknown, from: unknown) => swapped.push([to, from]) } };
      vi.stubGlobal("document", { querySelectorAll: () => [good, bad] });
      return swapped;
    };
    let asked = 0;
    const load = async () => { if (++asked === 1) throw new Error("css"); return 1; };
    const swapped = page(true);
    await expect(loadTwice(load, 0)).resolves.toBe(1);
    expect(swapped).toHaveLength(1);
    asked = 0;
    page(false);
    await expect(loadTwice(load, 0)).rejects.toThrow("stylesheet not loaded: a.css");
  });
});
