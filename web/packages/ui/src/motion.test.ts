import { describe, expect, it } from "vitest";
import { applyMotion, roughRun, watchFrames } from "./motion";

/** A page whose frames and time are told by the test. */
function page() {
  let time = 1000, cb: ((t: number) => void) | null = null, slow = 0, asked = 0;
  const on = new Map<string, (e: unknown) => void>();
  const stop = watchFrames(() => { slow++; }, (f) => { cb = f; return ++asked; }, { addEventListener: (k: string, f: unknown) => { on.set(k, f as () => void); }, removeEventListener: (k: string) => { on.delete(k); } }, () => time);
  const frame = (gap: number) => { time += gap; const f = cb; cb = null; f?.(time); };
  /** A press, the frame of its work, then an animation of these frames. */
  const run = (gaps: number[], work = 60) => {
    on.get("keydown")?.({}); frame(10); frame(work);
    const start = time;
    gaps.forEach(frame);
    on.get("transitionend")?.({ elapsedTime: (time - start) / 1000 });
    frame(16);
  };
  return { run, frame, press: () => on.get("keydown")?.({}), stop, slow: () => slow, asked: () => asked, listens: () => on.size };
}
const SMOOTH = Array.from({ length: 10 }, () => 16), HALF = Array.from({ length: 5 }, () => 33.4), ROUGH = [16, 50, 50, 16, 16];

describe("the frames of an animation", () => {
  it("are rough with two dropped or one long stop, not with one late", () => {
    const at = (gaps: number[]) => gaps.reduce<number[]>((f, g) => [...f, (f[f.length - 1] as number) + g], [0]);
    const of = (gaps: number[]) => { const f = at(gaps); return roughRun(f, 0, f[f.length - 1] as number); };
    expect([of(SMOOTH), of(HALF), of(ROUGH), of([16, 45, 16, 16, 16]), of([16, 120, 16])]).toEqual([false, false, true, false, true]);
  });
  it("say nothing when they were not listened to from its beginning, are too few, or the page was put away", () => {
    expect([roughRun([50, 100, 150], 20, 150), roughRun([], 0, 100), roughRun([0, 40, 60], 0, 60), roughRun([0, 16, 5000], 0, 150)]).toEqual([null, null, null, null]);
  });
});

describe("the watch over the animations", () => {
  it("stops them after five rough ones of the last eight, once", () => {
    const p = page();
    for (let i = 0; i < 4; i++) p.run(ROUGH);
    expect(p.slow()).toBe(0);
    p.run(ROUGH);
    expect([p.slow(), p.listens()]).toEqual([1, 0]);
    for (let i = 0; i < 5; i++) p.run(ROUGH);
    expect(p.slow()).toBe(1);
  });
  it("leaves them where a rough one is now and then, and on a TV that draws 30 frames a second", () => {
    const p = page();
    for (let i = 0; i < 30; i++) p.run(i % 3 === 0 ? ROUGH : SMOOTH);
    for (let i = 0; i < 20; i++) p.run(HALF);
    expect(p.slow()).toBe(0);
  });
  it("does not hold the work of the press, or a heavy start, against them", () => {
    const p = page();
    for (let i = 0; i < 20; i++) p.run(SMOOTH, 300);
    p.press(); for (let i = 0; i < 40; i++) p.frame(90);
    expect(p.slow()).toBe(0);
  });
  it("asks for no frame while nothing is pressed", () => {
    const p = page();
    expect(p.asked()).toBe(0);
    p.run(SMOOTH); p.frame(800);
    const was = p.asked();
    p.frame(16); p.frame(16);
    expect(p.asked()).toBe(was);
    p.press();
    expect(p.asked()).toBe(was + 1);
  });
});

describe("what the page's root says", () => {
  it("follows the viewer first, then what was seen", () => {
    const root = { v: "", setAttribute(k: string, v: string) { if (k === "data-motion") this.v = v; } };
    const of = (s: "auto" | "on" | "off", t: boolean) => { applyMotion(s, t, root as unknown as HTMLElement); return root.v; };
    expect([of("auto", false), of("auto", true), of("on", true), of("off", false)]).toEqual(["on", "off", "on", "off"]);
  });
});
