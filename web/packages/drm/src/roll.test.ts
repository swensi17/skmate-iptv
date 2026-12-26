import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { makeReader } from "./reader";
import { fakePage, FakeElement } from "./testing/page";
import { makeTicker } from "./ticker";

beforeEach(() => { vi.useFakeTimers(); vi.stubGlobal("document", fakePage().doc); vi.stubGlobal("getComputedStyle", () => ({ direction: "ltr" })); });
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });
const box = () => new FakeElement("div");
const asked = (e: FakeElement) => e as unknown as HTMLElement;

describe("a line longer than its box", () => {
  const line = (wide: number) => { const b = box(); b.clientWidth = 300; const t = makeTicker(asked(b)), i = t.inner as unknown as FakeElement; i.offsetWidth = wide; return { b, t, i }; };
  it("stands, runs to its last letter and begins again", () => {
    const { b, t, i } = line(520);
    t.run("long"); expect(i.style.transform).toBeUndefined();
    vi.advanceTimersByTime(1900); expect(i.style.transform).toBe("translate(-220px,0px)"); expect(b.classList.contains("roll")).toBe(true);
    vi.advanceTimersByTime(4000); expect(i.style.transform).toBe("none");
    vi.advanceTimersByTime(2000); expect(i.style.transform).toBe("translate(-220px,0px)");
  });
  it("goes on when the same words are written again, and starts anew with others", () => {
    const { t, i } = line(520);
    t.run("a"); vi.advanceTimersByTime(1900); t.run("a"); expect(i.style.transform).toBe("translate(-220px,0px)");
    t.run("b"); expect(i.style.transform).toBe("none");
  });
  it("never moves when it fits, and leaves nothing running once stopped", () => {
    const { b, t, i } = line(200);
    t.run("short"); vi.advanceTimersByTime(20000); expect(i.style.transform).toBeUndefined(); expect(b.classList.contains("roll")).toBe(false);
    t.run("other"); t.stop(); expect(vi.getTimerCount()).toBe(0);
  });
});

describe("a story longer than its room", () => {
  // The fake page gives every box 50 pixels: with lines of 10 the story has five.
  const story = (room: number, paged = false) => { const p = box(), r = makeReader(asked(p), "x"); r.set("words"); r.fit(room, 10, 0, paged); return { p, r, inner: p.all("d-read-in")[0]!, count: () => p.all("d-read-n")[0]?.textContent || "" }; };
  it("goes up line by line to its last one and comes back, without a page's number", () => {
    const { inner, count } = story(20), seen: string[] = [];
    expect(count()).toBe(""); expect(inner.style.transform).toBe("none");
    for (let i = 0; i < 16; i++) { vi.advanceTimersByTime(1000); const t = inner.style.transform as string; if (t !== seen[seen.length - 1]) seen.push(t); }
    expect(seen.slice(0, 5)).toEqual(["none", "translate(0px,-10px)", "translate(0px,-20px)", "translate(0px,-30px)", "none"]);
  });
  it("changes line by line at once on the oldest TVs: nothing glides beside a list there", () => {
    const p = box(), r = makeReader(asked(p), "x", true), inner = p.all("d-read-in")[0]!;
    r.set("words"); r.fit(20, 10, 0); vi.advanceTimersByTime(4100);
    expect(inner.style.top).toBe("-10px"); expect(inner.style.transform).toBeUndefined(); expect(inner.style.transition).toBeUndefined();
  });
  it("is not thrown back to its beginning by a redraw", () => {
    const { r, inner } = story(20);
    vi.advanceTimersByTime(4100); r.fit(20, 10, 0); expect(inner.style.transform).toBe("translate(0px,-10px)");
    r.set("other"); r.fit(20, 10, 0); expect(inner.style.transform).toBe("none");
  });
  it("stands still when it fits and stops with the page", () => {
    const { r, inner } = story(60);
    vi.advanceTimersByTime(60000); expect(inner.style.transform).toBe("none");
    r.fit(20, 10, 0); r.stop(); expect(vi.getTimerCount()).toBe(0);
  });
  it("turns by numbered pages where the keys turn it", () => {
    const { r, count } = story(30, true);
    expect(count()).toBe("1/3"); r.turn(1); expect(count()).toBe("2/3");
  });
});
