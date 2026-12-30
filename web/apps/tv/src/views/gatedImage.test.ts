import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { testDocument, type TestNode } from "../testDom";

const tmdb = (n: number) => `https://image.tmdb.org/t/p/w342/picture${String(n).padStart(4, "0")}.jpg`;

describe("a poster already on the page", () => {
  let root: TestNode;
  beforeEach(() => {
    vi.resetModules();
    vi.stubGlobal("document", testDocument());
    vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => undefined, removeItem: () => undefined });
    vi.stubGlobal("Image", class { onload = () => {}; onerror = () => {}; set src(u: string) { if (u) setTimeout(() => this.onload(), 0); } });
    root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
  });
  afterEach(() => { render(null, root as unknown as Element); vi.unstubAllGlobals(); });

  it("stays drawn after hundreds of others have come, and gives its address to no other picture", async () => {
    const { useGatedImage } = await import("./gatedImage");
    const { loadPicture } = await import("../state/tmdbVia");
    let now!: ReturnType<typeof useGatedImage>;
    const Probe = (p: { src: string }) => { now = useGatedImage(p.src, true); return null; };
    const draw = (src: string) => render(h(Probe, { src }), root as unknown as Element);
    draw(tmdb(0));
    await vi.waitFor(() => expect(now.ready).toBe(true), { timeout: 5000, interval: 10 });
    now.finish(true);
    await Promise.all(Array.from({ length: 700 }, (_, i) => loadPicture(tmdb(i + 1))));
    draw(tmdb(0));
    expect([now.ready, now.from]).toEqual([true, tmdb(0)]);
    draw(tmdb(9000));
    expect([now.ready, now.from]).toEqual([false, undefined]);
  });
});
