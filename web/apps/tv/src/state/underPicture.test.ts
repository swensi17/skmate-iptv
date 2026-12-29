import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("./journal", () => ({ note: () => undefined }));
let platform = "webos";
vi.mock("../platform", () => ({ detectPlatform: () => platform }));
import { NativeEngine } from "@skmate/player";
import { cameThrough, canTake, give, lostOnTheWay, resetHandOver, runs, take, want } from "./handOver";
import { goUnder, isUnder, lies, resetUnder, under } from "./underPicture";

/** Elements that know their parent and count how often they were put somewhere. */
class Node {
  parentNode: Node | null = null;
  kids: Node[] = [];
  attrs = new Set<string>();
  style: Record<string, string> = {};
  className = "";
  puts = 0;
  paused = false; readyState = 4; currentTime = 3; muted = false;
  box = { left: 0, top: 0, width: 1920, height: 1080 };
  get parentElement(): Node | null { return this.parentNode; }
  get firstChild(): Node | null { return this.kids[0] ?? null; }
  getBoundingClientRect() { return this.box; }
  cloneNode() { return new Node(); }
  setAttribute(n: string) { this.attrs.add(n); }
  removeAttribute(n: string) { this.attrs.delete(n); }
  hasAttribute(n: string) { return this.attrs.has(n); }
  play() { return Promise.resolve(); }
  removeChild(n: Node) { this.kids = this.kids.filter((x) => x !== n); n.parentNode = null; }
  appendChild(n: Node) { n.parentNode?.removeChild(n); this.kids.push(n); n.parentNode = this; n.puts++; }
  insertBefore(n: Node) { this.appendChild(n); }
}
const el = (n: Node) => n as unknown as HTMLVideoElement;
const screen = (box: Partial<Node["box"]> = {}) => { const c = new Node(), own = new Node(); own.box = { ...own.box, ...box }; c.appendChild(own); return { c, own }; };

describe("a TV that loses the picture as it moves (#5959, #6080)", () => {
  let kept: Map<string, string>;
  beforeEach(() => {
    platform = "webos";
    kept = new Map();
    vi.useFakeTimers();
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); } });
    vi.stubGlobal("document", { body: new Node(), createElement: () => new Node(), addEventListener() {}, removeEventListener() {} });
  });
  afterEach(() => { resetHandOver(); resetUnder(); vi.useRealTimers(); vi.unstubAllGlobals(); });

  it("after two in a row it stays in one place, at the next starts too; lost there as well, that is given up", () => {
    lostOnTheWay("a", "native");
    expect(isUnder()).toBe(false);
    lostOnTheWay("a", "native");
    expect(isUnder()).toBe(true);
    runs("a");
    expect(canTake("a")).toBe(true);
    expect(kept.get("skmate.pictureUnder")).toBe("1");
    lostOnTheWay("a", "native"); lostOnTheWay("a", "native");
    expect([isUnder(), canTake("a"), goUnder()]).toEqual([false, false, false]);
  });
  it("a move that does work, back to the full screen, does not make up for the one that never does", () => {
    lostOnTheWay("a", "native", true);
    cameThrough(false);
    lostOnTheWay("a", "native", true);
    expect(isUnder()).toBe(true);
  });
  it("one that worked the next time was chance", () => {
    lostOnTheWay("a", "native", true);
    cameThrough(true);
    lostOnTheWay("a", "native", true);
    expect(isUnder()).toBe(false);
  });
  it("does not chase itself when the page spells a size its own way", () => {
    const s = screen({ left: 0.1234567 });
    const v = under(el(s.own)) as unknown as Node;
    Object.defineProperty(v.style, "left", { get: () => "0.123457px", set: () => undefined });
    expect(() => vi.advanceTimersByTime(300)).not.toThrow();
  });
  it("only on LG", () => {
    platform = "tizen";
    lostOnTheWay("a", "native"); lostOnTheWay("a", "native");
    expect([isUnder(), canTake("a")]).toEqual([false, false]);
  });
  it("goes from the full screen into the window without being moved, its box alone follows", async () => {
    const full = screen(), card = screen({ left: 1200, top: 100, width: 640, height: 360 });
    const v = under(el(full.own)) as unknown as Node;
    expect([v.style.width, full.c.hasAttribute("data-under")]).toEqual(["1920px", true]);
    const close = vi.fn();
    runs("a"); want("a");
    give({ url: "a", el: el(v), engine: { id: "native" } as never, close });
    expect(take("a", el(card.own), () => true)?.el).toBe(el(v));
    await Promise.resolve(); await Promise.resolve();
    expect([v.puts, lies(v as never), v.style.left, v.style.width]).toEqual([1, true, "1200px", "640px"]);
    expect([full.c.hasAttribute("data-under"), card.c.hasAttribute("data-under")]).toEqual([false, true]);
    card.own.box = { ...card.own.box, top: 40 }; // the pane scrolls
    vi.advanceTimersByTime(100);
    expect(v.style.top).toBe("40px");
    expect(close).not.toHaveBeenCalled();
  });
  it("the sound is chosen on the element under the page and stays as the window takes it", async () => {
    const full = screen(), card = screen({ left: 1200, top: 100, width: 640, height: 360 });
    const v = under(el(full.own)) as unknown as Node;
    const tracks = [{ id: "0", label: "", language: "eng", enabled: true }, { id: "1", label: "", language: "rus", enabled: false }];
    const heard: Record<string, () => void> = {};
    Object.assign(v, { audioTracks: tracks, addEventListener: (n: string, f: () => void) => { heard[n] = f; }, removeEventListener: () => undefined, pause: () => undefined, load: () => undefined });
    const engine = new NativeEngine();
    const opened = engine.start(el(v), { url: "a", sound: (l) => l.find((x) => x.lang === "rus" && !x.selected) ?? null });
    heard.loadedmetadata?.();
    expect(tracks.map((x) => x.enabled)).toEqual([false, true]);
    heard.playing?.();
    await opened;
    engine.tracks()?.selectAudio(0); // picked by hand over the whole screen
    runs("a"); want("a");
    give({ url: "a", el: el(v), engine, close: vi.fn() });
    const over = take("a", el(card.own), () => true);
    expect([over?.engine.tracks?.()?.audio().map((x) => x.selected), v.puts]).toEqual([[true, false], 1]);
  });
});
