import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("./journal", () => ({ note: () => undefined }));
import { onPictureMoved } from "@skmate/player";
import { cameThrough, canTake, give, lostOnTheWay, resetHandOver, runs, take, want } from "./handOver";

/** Just enough of a page: elements that know their parent. */
class Node {
  parentNode: Node | null = null;
  kids: Node[] = [];
  style: Record<string, string> = {};
  className = "";
  plays = 0;
  setAttribute(): void { /* not looked at */ }
  play(): Promise<void> { this.plays++; return Promise.resolve(); }
  removeChild(n: Node): void { this.kids = this.kids.filter((x) => x !== n); n.parentNode = null; }
  appendChild(n: Node): void { n.parentNode?.removeChild(n); this.kids.push(n); n.parentNode = this; }
  insertBefore(n: Node, at: Node): void { n.parentNode?.removeChild(n); this.kids.splice(this.kids.indexOf(at), 0, n); n.parentNode = this; }
}
const el = (n: Node) => n as unknown as HTMLVideoElement;
let body: Node;
const playing = (url: string, id = "native") => {
  const screen = new Node(), v = new Node(), close = vi.fn();
  screen.appendChild(v);
  return { v, close, it: { url, el: el(v), engine: { id } as never, close } };
};
const card = () => { const c = new Node(), own = new Node(); own.className = "pv hp-video on"; own.style.objectFit = "cover"; c.appendChild(own); return { c, own }; };

describe("the picture going from the full screen into the window (#5543)", () => {
  beforeEach(() => { vi.useFakeTimers(); body = new Node(); vi.stubGlobal("document", { body, createElement: () => new Node() }); });
  afterEach(() => { resetHandOver(); vi.useRealTimers(); vi.unstubAllGlobals(); });

  it("the same element plays on in the window, whichever screen is drawn first", async () => {
    for (const first of ["new", "old"]) {
      const p = playing("a"), w = card();
      p.v.style.left = "10px";
      runs("a");
      expect(canTake("a")).toBe(true);
      if (first === "new") { want("a"); give(p.it); } else { give(p.it); want("a"); }
      await Promise.resolve(); await Promise.resolve();
      expect(p.close).not.toHaveBeenCalled();
      expect(take("a", el(w.own), () => true)?.el).toBe(p.it.el);
      expect(w.c.kids).toEqual([p.v, w.own]);
      expect([p.v.className, p.v.style.objectFit, p.v.style.left]).toEqual(["pv hp-video on", "cover", ""]);
      expect(w.own.style.display).toBe("none");
      expect(p.v.plays).toBe(2); // moved twice, played on each time
      expect(body.kids).toEqual([]);
      vi.advanceTimersByTime(10_000);
      expect(p.close).not.toHaveBeenCalled();
    }
  });

  it("list, full screen, list: one stream all the way, each screen told once the picture stands in it (#5696)", async () => {
    const order: string[] = [];
    const p = playing("a"), full = card(), back = card();
    full.own.className = "video pv-video"; full.own.style.objectFit = "contain";
    const stop = onPictureMoved(() => order.push(p.v.parentNode === full.c ? "placed full" : p.v.parentNode === back.c ? "placed in the list" : "placed nowhere"));
    p.it.close.mockImplementation(() => { order.push("closed"); });
    for (const to of [full, back]) {
      runs("a");
      want("a"); order.push("drawn"); // the coming screen is drawn first, then the old one goes
      give(p.it); order.push("given");
      expect(take("a", el(to.own), () => true)?.el).toBe(p.it.el); // in the same go: nothing was painted between
      expect([p.v.className, p.v.style.objectFit]).toEqual([to.own.className, to.own.style.objectFit]);
    }
    await Promise.resolve(); await Promise.resolve();
    vi.advanceTimersByTime(10_000);
    expect(order).toEqual(["drawn", "given", "placed full", "drawn", "given", "placed in the list"]);
    stop();
  });

  it("is let go at once when no window wants it, or wants another channel", async () => {
    for (const wish of [null, "b"]) {
      const p = playing("a");
      runs("a");
      if (wish) want(wish);
      give(p.it);
      await Promise.resolve(); await Promise.resolve();
      expect(p.close).toHaveBeenCalledTimes(1);
      expect(canTake("a")).toBe(false);
      expect(body.kids).toEqual([]);
    }
  });

  it("is let go when the window may not have its player (no way to mute it), or never comes", async () => {
    const p = playing("a", "avplay");
    want("a"); give(p.it);
    expect(take("a", el(card().own), (id) => id !== "avplay")).toBeNull();
    expect(p.close).toHaveBeenCalledTimes(1);
    const q = playing("a");
    want("a"); give(q.it);
    vi.advanceTimersByTime(4_000);
    expect(q.close).toHaveBeenCalledTimes(1);
  });

  it("one picture that ran dry on the way does not end it, two in a row do", () => {
    lostOnTheWay("a", "native");
    runs("a");
    expect(canTake("a")).toBe(true);
    cameThrough();
    lostOnTheWay("a", "native");
    expect(canTake("a")).toBe(true);
    lostOnTheWay("a", "native");
    expect(canTake("a")).toBe(false);
  });

  it("is not tried again on a TV that lost the picture on the way", () => {
    lostOnTheWay("a", "native"); lostOnTheWay("a", "native");
    const p = playing("a");
    runs("a");
    expect(canTake("a")).toBe(false);
    want("a"); give(p.it);
    expect(p.close).toHaveBeenCalledTimes(1);
  });
});
