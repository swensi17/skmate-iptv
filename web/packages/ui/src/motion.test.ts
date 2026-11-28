import { describe, expect, it } from "vitest";
import { applyMotion, watchFrames } from "./motion";

function fakeRaf() {
  let cb: ((t: number) => void) | null = null;
  return { raf: (f: (t: number) => void) => { cb = f; return 1; }, frame: (t: number) => { const f = cb; cb = null; f?.(t); } };
}

describe("watchFrames", () => {
  it("fires after six slow frames in a row", () => {
    const r = fakeRaf();
    let slow = 0;
    watchFrames(() => slow++, r.raf);
    let t = 0;
    r.frame(t);
    for (let i = 0; i < 6; i++) r.frame((t += 80));
    expect(slow).toBe(1);
  });
  it("a fast frame resets the count", () => {
    const r = fakeRaf();
    let slow = 0;
    watchFrames(() => slow++, r.raf);
    let t = 0;
    r.frame(t);
    for (let i = 0; i < 5; i++) r.frame((t += 80));
    r.frame((t += 16));
    for (let i = 0; i < 5; i++) r.frame((t += 80));
    expect(slow).toBe(0);
  });
  it("stops asking for frames when nothing happens, and starts again on input", () => {
    const r = fakeRaf();
    let asked = 0;
    const raf = (f: (t: number) => void) => { asked++; return r.raf(f); };
    const listeners: Array<() => void> = [];
    const wake = { addEventListener: (_: string, f: unknown) => { listeners.push(f as () => void); }, removeEventListener: () => {} };
    watchFrames(() => {}, raf, wake);
    const start = performance.now();
    r.frame(start + 16);
    r.frame(start + 60_000); // long after the watch window: the loop ends here
    const before = asked;
    r.frame(start + 60_016);
    expect(asked).toBe(before);
    listeners[0]?.(); // a key press
    expect(asked).toBe(before + 1);
  });
});


describe("applyMotion", () => {
  it("writes the root's attributes only when they change", () => {
    const attrs: Record<string, string> = {};
    let writes = 0;
    const root = { getAttribute: (k: string) => attrs[k] ?? null, setAttribute: (k: string, v: string) => { writes++; attrs[k] = v; } } as unknown as HTMLElement;
    expect(applyMotion("auto", false, root)).toBe(true);
    expect(writes).toBe(2);
    for (let i = 0; i < 10; i++) applyMotion("auto", false, root);
    expect(writes).toBe(2);
    expect(applyMotion("auto", true, root)).toBe(false);
    expect(attrs["data-motion"]).toBe("off");
    expect(writes).toBe(3);
  });
});
