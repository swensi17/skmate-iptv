import { afterEach, describe, expect, it, vi } from "vitest";

const repaint = vi.hoisted(() => vi.fn());
vi.mock("./repaint", () => ({ repaintVideo: repaint }));
import { installVideoPlane } from "./videoPlane";

/** One playing picture on a page small enough to be made by hand. */
function page() {
  const classes = new Set<string>();
  const heard: Record<string, (e: unknown) => void> = {};
  const css = { display: "block", visibility: "visible", opacity: "1" };
  const video = {
    paused: false, ended: false, readyState: 4, videoWidth: 0, parentElement: null,
    getBoundingClientRect: () => ({ left: 0, top: 0, right: 1920, bottom: 1080, width: 1920, height: 1080 }),
  };
  const objects: unknown[] = [];
  const root = {
    classList: { add: (c: string) => classes.add(c), remove: (c: string) => classes.delete(c), contains: (c: string) => classes.has(c) },
    style: { setProperty: () => undefined, removeProperty: () => undefined },
  } as unknown as HTMLElement;
  vi.stubGlobal("document", { hidden: false, getElementsByTagName: (n: string) => (n === "video" ? [video] : objects), addEventListener: (n: string, f: (e: unknown) => void) => { heard[n] = f; } });
  vi.stubGlobal("window", { innerWidth: 1920, innerHeight: 1080, getComputedStyle: () => css, addEventListener: () => undefined });
  installVideoPlane(root, false);
  return { video, objects, css, on: () => classes.has("video-on"), say: (n: string) => heard[n]?.({}) };
}

describe("installVideoPlane", () => {
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); repaint.mockClear(); });

  it("draws the picture again when the page opens over it, not only at playing", () => {
    vi.useFakeTimers();
    const p = page();
    p.say("playing"); // the size is not known yet
    expect(p.on()).toBe(false);
    expect(repaint).not.toHaveBeenCalled();
    p.video.videoWidth = 1920;
    vi.advanceTimersByTime(500);
    expect(p.on()).toBe(true);
    expect(repaint).toHaveBeenCalledTimes(1);
    vi.advanceTimersByTime(5000);
    expect(repaint).toHaveBeenCalledTimes(1);
  });

  it("opens over Samsung's own player too: its object stands for the empty, hidden video", () => {
    const p = page();
    p.video.readyState = 0; // AVPlay plays, the page's element has nothing
    let plays: string | null = null;
    p.objects.push({ parentElement: null, getAttribute: (n: string) => (n === "data-plane" ? plays : null), getBoundingClientRect: p.video.getBoundingClientRect });
    p.say("playing");
    expect(p.on()).toBe(false); // still opening: the page stays closed
    plays = "on";
    p.say("playing");
    expect(p.on()).toBe(true);
    p.objects.length = 0;
    p.say("emptied");
    expect(p.on()).toBe(false);
  });

  it("looks again at once at a picture that was still fading in", () => {
    vi.useFakeTimers();
    const p = page();
    p.video.videoWidth = 1920;
    p.css.opacity = "0";
    p.say("playing");
    expect(p.on()).toBe(false);
    p.css.opacity = "1";
    vi.advanceTimersByTime(500);
    expect(p.on()).toBe(true);
  });
});
