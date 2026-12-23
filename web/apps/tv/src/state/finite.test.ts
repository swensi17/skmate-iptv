import { describe, expect, it } from "vitest";
import { FiniteWatch, STANDS_MS, STANDS_SOON_MS, type FiniteLook } from "./finite";

const x = (o: Partial<FiniteLook>): FiniteLook => ({ duration: 5400, at: 1, engine: "native", url: "http://x/play/1", guided: false, ...o });

describe("a film opened as a channel (#4551)", () => {
  it("is known at once from hls.js and from a file's address", () => {
    expect(new FiniteWatch().look(x({ engine: "hlsjs" }), 0)).toBe(5400);
    expect(new FiniteWatch().look(x({ url: "http://x/a.mp4?t=1" }), 0)).toBe(5400);
  });
  it("on the TV's own player is known once its length stands still while the picture moves", () => {
    const w = new FiniteWatch();
    expect(w.look(x({ at: 1 }), 1000)).toBeNull();
    expect(w.look(x({ at: 3 }), 3000)).toBeNull();
    expect(w.look(x({ at: 4 }), 1000 + STANDS_SOON_MS)).toBe(5400);
    expect(w.look(x({ at: 0 }), 9000)).toBe(5400); // wound back to its start
    const clip = new FiniteWatch();
    clip.look(x({ duration: 200, at: 1 }), 1000);
    expect(clip.look(x({ duration: 200, at: 6 }), 6000)).toBeNull();
    expect(clip.look(x({ duration: 200, at: 13 }), 1000 + STANDS_MS)).toBe(200);
  });
  it("is never a live stream: endless, growing, a window the picture runs past, or a channel with a guide", () => {
    const endless = new FiniteWatch();
    expect(endless.look(x({ engine: "hlsjs", duration: Infinity }), 0)).toBeNull();
    expect(endless.look(x({ engine: "hlsjs", duration: 90 }), 9000)).toBeNull(); // the broadcast ended: it was live
    const grows = new FiniteWatch();
    grows.look(x({ duration: 90, at: 60 }), 0);
    expect(grows.look(x({ duration: 96, at: 66 }), 6000)).toBeNull();
    expect(grows.look(x({ duration: 96, at: 80 }), 60_000)).toBeNull();
    const slides = new FiniteWatch();
    slides.look(x({ duration: 60, at: 55 }), 0);
    expect(slides.look(x({ duration: 60, at: 62 }), 7000)).toBeNull();
    expect(slides.look(x({ duration: 60, at: 70 }), 15_000)).toBeNull();
    const guided = new FiniteWatch();
    guided.look(x({ guided: true }), 0);
    expect(guided.look(x({ guided: true, at: 30 }), 30_000)).toBeNull();
  });
  it("waits for Samsung's own player to learn the length", () => {
    const w = new FiniteWatch();
    expect(w.look(x({ engine: "avplay", duration: Infinity }), 0)).toBeNull();
    w.look(x({ engine: "avplay", at: 1 }), 1000);
    expect(w.look(x({ engine: "avplay", at: 4 }), 4000)).toBe(5400);
  });
  it("does not count a picture that stands", () => {
    const w = new FiniteWatch();
    w.look(x({ at: 5 }), 0);
    expect(w.look(x({ at: 5 }), 60_000)).toBeNull();
  });
});
