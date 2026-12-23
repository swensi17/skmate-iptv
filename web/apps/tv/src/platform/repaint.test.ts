import { describe, expect, it, vi } from "vitest";
import { REPAINT_AT, repaintOpening, repaintVideo } from "./repaint";

describe("repaintVideo", () => {
  it("nudges the opacity on Tizen and puts it back two frames later", () => {
    const frames: Array<() => void> = [];
    vi.stubGlobal("requestAnimationFrame", (fn: () => void) => { frames.push(fn); return frames.length; });
    const el = { style: { opacity: "" } } as unknown as HTMLVideoElement;
    repaintVideo(el, "tizen");
    expect(el.style.opacity).toBe("0.999");
    frames.shift()?.();
    frames.shift()?.();
    expect(el.style.opacity).toBe("");
    vi.unstubAllGlobals();
  });
  it("asked again while it is drawing, still puts the opacity back", () => {
    const frames: Array<() => void> = [];
    vi.stubGlobal("requestAnimationFrame", (fn: () => void) => { frames.push(fn); return frames.length; });
    const el = { style: { opacity: "" } } as unknown as HTMLVideoElement;
    repaintVideo(el, "tizen");
    repaintVideo(el, "tizen");
    while (frames.length) frames.shift()?.();
    expect(el.style.opacity).toBe("");
    vi.unstubAllGlobals();
  });
  it("does nothing elsewhere", () => {
    const el = { style: { opacity: "" } } as unknown as HTMLVideoElement;
    repaintVideo(el, "webos");
    repaintVideo(el, "browser");
    expect(el.style.opacity).toBe("");
  });
  it("goes on over the first seconds and stops when the channel is left", () => {
    vi.useFakeTimers();
    let nudges = 0;
    const el = { style: { get opacity() { return ""; }, set opacity(v: string) { if (v === "0.999") nudges++; } } } as unknown as HTMLVideoElement;
    vi.stubGlobal("requestAnimationFrame", () => 0);
    repaintOpening(el, "tizen");
    vi.advanceTimersByTime(5000);
    expect(nudges).toBe(REPAINT_AT.length);
    const stop = repaintOpening(el, "tizen");
    vi.advanceTimersByTime(450);
    stop();
    vi.advanceTimersByTime(5000);
    expect(nudges).toBe(REPAINT_AT.length + 3);
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });
});
