import { afterEach, describe, expect, it, vi } from "vitest";

const repaint = vi.hoisted(() => vi.fn());
vi.mock("./repaint", () => ({ repaintVideo: repaint }));
import { pictureMoved } from "@skmate/player";
import { installVideoPlane } from "./videoPlane";

/** One playing picture on a page small enough to be made by hand. */
function page() {
  const classes = new Set<string>();
  const heard: Record<string, (e: unknown) => void> = {};
  const css = { display: "block", visibility: "visible", opacity: "1" };
  const marks: Record<string, string> = {}, own: Record<string, string> = {}, vars: Record<string, string> = {};
  const frame = { parentElement: null, setAttribute: (n: string, v: string) => { marks[n] = v; }, removeAttribute: (n: string) => { delete marks[n]; } };
  const video = {
    paused: false, ended: false, readyState: 4, currentTime: 0, videoWidth: 0, parentElement: frame, getAttribute: (n: string) => own[n] ?? null,
    at: { left: 0, top: 0, right: 1920, bottom: 1080, width: 1920, height: 1080 },
    getBoundingClientRect: () => video.at,
  };
  const root = {
    classList: { add: (c: string) => classes.add(c), remove: (c: string) => classes.delete(c), contains: (c: string) => classes.has(c) },
    style: { setProperty: (n: string, v: string) => { vars[n] = v; }, removeProperty: () => undefined },
  } as unknown as HTMLElement;
  vi.stubGlobal("document", { hidden: false, getElementsByTagName: () => [video], addEventListener: (n: string, f: (e: unknown) => void) => { heard[n] = f; } });
  vi.stubGlobal("window", { innerWidth: 1920, innerHeight: 1080, getComputedStyle: () => css, addEventListener: () => undefined });
  installVideoPlane(root, false);
  return { root, has: (c: string) => classes.has(c), video, own, marks, vars, css, on: () => classes.has("video-on"), say: (n: string) => heard[n]?.({ type: n, target: video }) };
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

  it("stays closed while the TV has data but draws nothing yet, and open through a stall (#5543)", () => {
    vi.useFakeTimers();
    const p = page();
    p.video.videoWidth = 1920;
    p.say("loadeddata");
    vi.advanceTimersByTime(3000);
    expect(p.on()).toBe(false);
    p.say("playing");
    expect(p.on()).toBe(true);
    p.video.readyState = 2;
    vi.advanceTimersByTime(3000);
    expect(p.on()).toBe(true);
    p.video.videoWidth = 0; p.video.readyState = 0;
    p.say("emptied");
    expect(p.on()).toBe(false);
    p.video.videoWidth = 1920; p.video.readyState = 4; // the next channel is opening on the same element
    vi.advanceTimersByTime(1000);
    expect(p.on()).toBe(false);
    p.video.currentTime = 0.4; // a TV that never says "playing"
    vi.advanceTimersByTime(500);
    expect(p.on()).toBe(true);
  });

  it("draws the picture again once it moved into a window (#5273)", () => {
    vi.useFakeTimers();
    const p = page();
    p.video.videoWidth = 1920;
    p.say("playing");
    expect(repaint).toHaveBeenCalledTimes(1);
    p.video.at = { left: 980, top: 133, right: 1892, bottom: 646, width: 912, height: 513 };
    vi.advanceTimersByTime(500);
    expect(repaint).toHaveBeenCalledTimes(2);
    vi.advanceTimersByTime(5000);
    expect(repaint).toHaveBeenCalledTimes(2);
  });

  it("cuts a round hole of its own in the Windows and Linux app", () => {
    const p = page();
    vi.stubGlobal("window", { ...window, skmateMpv: {}, getComputedStyle: () => ({ ...p.css, borderTopLeftRadius: "28px" }) });
    (p.video.parentElement as unknown as { offsetWidth: number }).offsetWidth = 912;
    p.video.videoWidth = 1920;
    p.video.at = { left: 490, top: 66, right: 946, bottom: 323, width: 456, height: 257 }; // half of the page's size: so are the corners
    p.say("playing");
    expect(p.vars["--video-hole"]).toBe('path(evenodd, "M0 0H32000V32000H0ZM504 66H932A14 14 0 0 1 946 80V309A14 14 0 0 1 932 323H504A14 14 0 0 1 490 309V80A14 14 0 0 1 504 66Z")');
  });

  it("follows the picture the moment it is told, not half a second later (#5696)", () => {
    vi.useFakeTimers();
    const p = page();
    p.video.videoWidth = 1920;
    p.say("playing");
    p.video.at = { left: 980, top: 133, right: 1892, bottom: 646, width: 912, height: 513 };
    pictureMoved();
    expect(repaint).toHaveBeenCalledTimes(2); // cut anew at once
    expect(p.on()).toBe(true);
  });

  it("opens over Samsung's own player too: marked on the empty, hidden video", () => {
    const p = page();
    p.video.readyState = 0; // AVPlay plays, the page's element has nothing
    p.say("playing");
    expect(p.on()).toBe(false); // still opening: the page stays closed
    p.own["data-plane"] = "on";
    p.say("playing");
    expect(p.on()).toBe(true);
    delete p.own["data-plane"];
    p.say("emptied");
    expect(p.on()).toBe(false);
  });

  it("the window it stands in is marked while the picture is there: its ground and logo go (#5053)", () => {
    const p = page();
    p.video.videoWidth = 1920;
    p.say("playing");
    expect(p.marks).toEqual({ "data-see": "on" });
    p.video.paused = true;
    p.say("pause");
    expect(p.marks).toEqual({});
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

  it("stands strips around one picture on Samsung instead of cutting a hole (#5437)", () => {
    const p = page();
    const made: Array<{ style: Record<string, string>; setAttribute: () => void }> = [];
    const body = { firstChild: null, insertBefore: () => undefined };
    Object.assign(document, { body, createElement: () => { const d = { style: {} as Record<string, string>, setAttribute: () => undefined }; made.push(d); return d; } });
    installVideoPlane(p.root, false, true);
    p.video.videoWidth = 1920;
    p.video.at = { left: 64, top: 49, right: 775, bottom: 449, width: 711, height: 400 };
    p.say("playing");
    expect(p.has("video-framed")).toBe(true);
    const boxes = made.map((d) => [d.style.left, d.style.top, d.style.width, d.style.height].map((x) => parseInt(x as string, 10)));
    // Nothing of the page over the picture, and the whole page around it.
    for (const [x, y, w, h] of boxes as Array<[number, number, number, number]>) expect(x + w <= 64 || x >= 775 || y + h <= 49 || y >= 449).toBe(true);
    expect(boxes.reduce((n, b) => n + (b[2] as number) * (b[3] as number), 0)).toBe(1920 * 1080 - 711 * 400);
  });
});
