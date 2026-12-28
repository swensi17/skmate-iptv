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
  it("nudges the picture only while it is coming; one that stands is drawn over, never made see-through (#5881)", () => {
    vi.useFakeTimers();
    let nudges = 0;
    const el = { style: { get opacity() { return ""; }, set opacity(v: string) { if (v === "0.999") nudges++; } }, getBoundingClientRect: () => ({ left: 980, top: 133, width: 912, height: 513 }) } as unknown as HTMLVideoElement;
    const sheets: Array<{ style: { cssText: string }; parentNode: unknown }> = [];
    let laid = 0;
    const body = { appendChild: (d: (typeof sheets)[number]) => { laid++; d.parentNode = body; sheets.push(d); }, removeChild: () => { sheets.pop(); } };
    vi.stubGlobal("document", { body, createElement: () => ({ style: { cssText: "" }, setAttribute: () => undefined, parentNode: null }) });
    vi.stubGlobal("requestAnimationFrame", (fn: () => void) => setTimeout(fn, 16));
    repaintOpening(el, "tizen");
    vi.advanceTimersByTime(300);
    expect([nudges, laid]).toEqual([2, 0]);
    vi.advanceTimersByTime(5000);
    expect([nudges, laid]).toEqual([2, REPAINT_AT.length - 2]);
    expect(sheets).toEqual([]);
    // Come over from another screen: it stood there already.
    repaintOpening(el, "tizen", true);
    vi.advanceTimersByTime(1);
    expect(sheets[0]?.style.cssText).toContain("left:980px;top:133px;width:912px;height:513px");
    vi.advanceTimersByTime(5000);
    expect([nudges, laid]).toEqual([2, REPAINT_AT.length * 2 - 2]);
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });
  it("stops when the channel is left", () => {
    vi.useFakeTimers();
    let nudges = 0;
    const el = { style: { get opacity() { return ""; }, set opacity(v: string) { if (v === "0.999") nudges++; } } } as unknown as HTMLVideoElement;
    vi.stubGlobal("requestAnimationFrame", () => 0);
    const stop = repaintOpening(el, "tizen");
    vi.advanceTimersByTime(100);
    stop();
    vi.advanceTimersByTime(5000);
    expect(nudges).toBe(1);
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });
});
