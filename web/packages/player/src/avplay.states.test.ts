import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { avPicture, AvPlayEngine, pictureMoved, PlayFailure, PlayerLadder, type PlayerEngine, type TrackOption } from "./index";

type Track = { index: number; type: string; extra_info: string };
const V: Track = { index: 0, type: "VIDEO", extra_info: '{"fourCC":"H264","Width":"1920","Height":"1080"}' };
const A: Track = { index: 1, type: "AUDIO", extra_info: '{"language":"rus"}' };

/** Samsung's player with its states: a call out of turn throws, as on the TV (AVPlay API). Every call is written down. */
function tv() {
  let state = "NONE", at = 0;
  const calls: string[] = [];
  const x = { total: [V, A], current: [V, A], refuseRects: 0, rect: "", moving: true, prepared: [] as Array<() => void>, hold: false };
  const need = (name: string, ...ok: string[]) => { calls.push(name); if (!ok.includes(state)) throw new Error(`InvalidStateError: ${name} in ${state}`); };
  const av = {
    open(u: string) { need(`open ${u}`, "NONE", "IDLE"); state = "IDLE"; },
    close() { calls.push("close"); state = "NONE"; },
    stop() { calls.push("stop"); if (state !== "NONE") state = "IDLE"; },
    setListener() { need("setListener", "NONE", "IDLE", "READY", "PLAYING", "PAUSED"); },
    setDisplayMethod(m: string) { need(`method ${m.replace("PLAYER_DISPLAY_MODE_", "")}`, "IDLE", "READY", "PLAYING", "PAUSED"); },
    setDisplayRect(...b: number[]) {
      need(`rect ${b.join(",")}`, "IDLE", "READY", "PLAYING", "PAUSED");
      if (x.refuseRects > 0) { x.refuseRects--; throw new Error("InvalidStateError: not ready"); }
      if (b.some((n) => n < 0)) throw new Error("InvalidValuesError");
      x.rect = b.join(",");
    },
    setBufferingParam(o: string, _u: string, n: number) { need(`buffer ${o} ${n}`, "IDLE"); },
    prepareAsync(ok: () => void) { need("prepare", "IDLE"); const go = () => { state = "READY"; ok(); }; if (x.hold) x.prepared.push(go); else go(); },
    play() { need("play", "READY", "PLAYING", "PAUSED"); state = "PLAYING"; },
    getState: () => state,
    getCurrentTime: () => (x.moving ? (at += 2000) : at),
    getTotalTrackInfo: () => x.total,
    getCurrentStreamInfo: () => x.current,
    setSelectTrack(type: string, n: number) { need(`select ${type} ${n}`, "PLAYING"); },
  };
  return { av, calls, x, state: () => state };
}

let t: ReturnType<typeof tv>;
let box = { left: 0, top: 0, width: 1920, height: 1080 };
let fit = "contain";
let objects: Array<Record<string, unknown>>;
function screen(): HTMLVideoElement {
  const host = {
    offsetWidth: 1920, getBoundingClientRect: () => ({ left: 0, top: 0, width: 1920, height: 1080 }),
    insertBefore: (o: Record<string, unknown>) => { o.parentElement = host; objects.push(o); }, removeChild: (o: Record<string, unknown>) => { objects = objects.filter((y) => y !== o); },
  };
  const v = new EventTarget() as unknown as HTMLVideoElement;
  return Object.assign(v, { style: {}, parentElement: host, getBoundingClientRect: () => box }) as HTMLVideoElement;
}

beforeEach(() => {
  vi.useFakeTimers();
  t = tv(); objects = []; box = { left: 0, top: 0, width: 1920, height: 1080 }; fit = "contain";
  vi.stubGlobal("window", { webapis: { avplay: t.av }, tizen: {}, innerWidth: 1920 });
  vi.stubGlobal("document", { createElement: () => { const o: Record<string, unknown> = { style: {}, attrs: {} as Record<string, string> }; o.setAttribute = (n: string, v: string) => { (o.attrs as Record<string, string>)[n] = v; }; return o; } });
  vi.stubGlobal("getComputedStyle", () => ({ objectFit: fit }));
});
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

describe("the sound on Samsung's player", () => {
  it("is chosen with the first moment it plays: the TV refuses it before", async () => {
    t.x.total = [V, { ...A, extra_info: '{"language":"eng"}' }, { ...A, index: 2 }];
    t.x.current = [V, t.x.total[1] as Track];
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u", sound: (list) => list.find((x) => x.lang === "rus") ?? null });
    expect(t.calls[t.calls.indexOf("play") + 1]).toBe("select AUDIO 2");
    expect(e.tracks()?.audio().map((x) => x.selected)).toEqual([false, true]);
    e.stop();
  });
  const ENG = { ...A, extra_info: '{"language":"eng"}' }, RUS = { ...A, index: 2 };
  const rus = (list: readonly TrackOption[]) => list.find((x) => x.lang === "rus" && !x.selected) ?? null;
  const asked = () => t.calls.filter((c) => c === "select AUDIO 2").length;
  it("is listed late: looked for again after the picture is there (#6651)", async () => {
    t.x.total = [V];
    const e = new AvPlayEngine(), own = e.tracks();
    await e.start(screen(), { url: "u" });
    const seen: number[] = [];
    own?.watch(() => seen.push(own.audio().length));
    vi.advanceTimersByTime(3_000);
    t.x.total = [V, ENG, RUS];
    vi.advanceTimersByTime(1_000);
    expect(seen).toEqual([0, 2]);
    e.stop();
  });
  it("is asked for once more when the TV let the first word pass (#6651)", async () => {
    t.x.total = [V, ENG, RUS]; t.x.current = [V, ENG];
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u", sound: rus });
    expect(asked()).toBe(1);
    const select = t.av.setSelectTrack;
    t.av.setSelectTrack = (type, n) => { select(type, n); t.x.current = [V, RUS]; };
    vi.advanceTimersByTime(20_000);
    expect(asked()).toBe(2);
    e.stop();
  });
  it("is left alone on a TV that took it, and after the channel is left", async () => {
    t.x.total = [V, ENG, RUS]; t.x.current = [V, ENG];
    const gone = new AvPlayEngine();
    await gone.start(screen(), { url: "u", sound: rus });
    gone.stop();
    vi.advanceTimersByTime(20_000);
    expect(asked()).toBe(1);
    t.av.setSelectTrack = () => { t.x.current = [V, RUS]; };
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u", sound: rus });
    vi.advanceTimersByTime(20_000);
    expect(asked()).toBe(1);
    e.stop();
  });
  it("a TV that never names the new track is asked once more and no further, on this channel and the next", async () => {
    t.x.total = [V, ENG, RUS]; t.x.current = [V, ENG];
    for (const n of [2, 3]) {
      const e = new AvPlayEngine();
      await e.start(screen(), { url: "u", sound: rus });
      vi.advanceTimersByTime(20_000);
      expect(asked()).toBe(n);
      e.stop();
    }
  });
});

describe("the box of Samsung's picture", () => {
  it("is asked for again when the TV refused it", async () => {
    t.x.refuseRects = 4; // the whole and its part on the screen, before it plays and once it does
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    expect(t.x.rect).toBe("");
    vi.advanceTimersByTime(400);
    expect(t.x.rect).toBe("0,0,1920,1080");
    const n = t.calls.length;
    vi.advanceTimersByTime(4000);
    expect(t.calls.length).toBe(n); // set once, nothing more to pay
    e.stop();
  });
  it("waits for a box that is not laid out yet", async () => {
    box = { left: 0, top: 0, width: 0, height: 0 };
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    expect(t.calls.some((c) => c.startsWith("rect"))).toBe(false);
    box = { left: 1180, top: 133, width: 711, height: 400 };
    vi.advanceTimersByTime(400);
    expect(t.x.rect).toBe("1180,133,711,400");
    expect((objects[0]?.style as Record<string, string>).left).toBe("1180px"); // the object goes with it
    e.stop();
  });
  it("a window's object lies on the page, in the page's pixels, not in the scaled stage", async () => {
    box = { left: 980, top: 133, width: 912, height: 513 };
    const put: Array<Record<string, unknown>> = [];
    const body: Record<string, unknown> = { removeChild: (o: Record<string, unknown>) => { put.splice(put.indexOf(o), 1); } };
    body.appendChild = (o: Record<string, unknown>) => { o.parentElement = body; put.push(o); };
    (document as unknown as { body: unknown }).body = body;
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    expect(objects).toHaveLength(0);
    expect(put[0]?.style).toMatchObject({ position: "fixed", left: "980px", top: "133px", width: "912px", height: "513px" });
    expect(t.x.rect).toBe("980,133,912,513");
    e.stop();
    expect(put).toHaveLength(0);
    // The whole screen: beside the video, as before.
    box = { left: 0, top: 0, width: 1920, height: 1080 };
    await e.start(screen(), { url: "u" });
    expect(objects).toHaveLength(1);
    e.stop();
  });
  it("goes from the whole screen into a window and back with the stream untouched, its object with it (#5312, #5543)", async () => {
    const put: Array<Record<string, unknown>> = [];
    let least = 9;
    const count = () => { least = Math.min(least, put.length + objects.length); };
    const body: Record<string, unknown> = { removeChild: (o: Record<string, unknown>) => { put.splice(put.indexOf(o), 1); count(); } };
    body.appendChild = (o: Record<string, unknown>) => { o.parentElement = body; put.push(o); };
    (document as unknown as { body: unknown }).body = body;
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    expect([objects.length, put.length]).toEqual([1, 0]);
    box = { left: 980, top: 133, width: 912, height: 513 };
    vi.advanceTimersByTime(400);
    expect([objects.length, put.length]).toEqual([0, 1]);
    expect(put[0]?.style).toMatchObject({ position: "fixed", left: "980px", top: "133px", width: "912px", height: "513px" });
    expect((put[0]?.attrs as Record<string, string>)["data-plane"]).toBe("on");
    expect(t.x.rect).toBe("980,133,912,513");
    box = { left: 0, top: 0, width: 0, height: 0 }; // between two screens: the picture stays where it was
    e.moved();
    expect(t.x.rect).toBe("980,133,912,513");
    box = { left: 0, top: 0, width: 1920, height: 1080 };
    vi.advanceTimersByTime(400);
    expect([objects.length, put.length]).toEqual([1, 0]);
    expect(t.x.rect).toBe("0,0,1920,1080");
    expect(least).toBeGreaterThan(0); // the TV's player is never left without an object
    expect(t.calls.filter((c) => c.startsWith("open"))).toHaveLength(1);
    e.stop();
  });
  it("told its place changed: grows at once, shrinks when the page has been drawn (#5696)", async () => {
    const body: Record<string, unknown> = { removeChild: () => undefined };
    body.appendChild = (o: Record<string, unknown>) => { o.parentElement = body; };
    (document as unknown as { body: unknown }).body = body;
    const frames: Array<() => void> = [];
    vi.stubGlobal("requestAnimationFrame", (f: () => void) => { frames.push(f); return 1; });
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    box = { left: 980, top: 133, width: 912, height: 513 };
    pictureMoved();
    expect(t.x.rect).toBe("0,0,1920,1080"); // the list is not on the screen yet
    frames.shift()?.();
    expect(t.x.rect).toBe("0,0,1920,1080");
    frames.shift()?.();
    expect(t.x.rect).toBe("980,133,912,513");
    box = { left: 0, top: 0, width: 1920, height: 1080 };
    pictureMoved();
    expect(t.x.rect).toBe("0,0,1920,1080");
    e.stop();
    box = { left: 980, top: 133, width: 912, height: 513 };
    pictureMoved();
    expect(t.x.rect).toBe("0,0,1920,1080"); // stopped: it follows nothing
  });
  it("grown past the screen (a crop) takes the screen: the TV refuses a negative corner", async () => {
    box = { left: -320, top: -180, width: 2560, height: 1440 };
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    expect(t.x.rect).toBe("0,0,1920,1080");
    e.stop();
  });
  it("opens stretched where the zoom says so", async () => {
    fit = "fill";
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    expect(t.calls.filter((c) => c.startsWith("method")).pop()).toBe("method FULL_SCREEN");
    e.stop();
  });

  const LIST = { left: 980, top: 133, width: 912, height: 513 };
  /** A picture in a forced shape, then the channel list over it and back; what the TV was asked for meanwhile. */
  async function list(shape: typeof box, size: string | null) {
    t.x.current = [{ ...V, extra_info: size === null ? "" : `{"Width":"${size.split("x")[0]}","Height":"${size.split("x")[1]}"}` }, A];
    fit = "fill"; box = shape;
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    const from = t.calls.length;
    fit = "contain"; box = LIST;
    vi.advanceTimersByTime(400);
    const inList = t.x.rect;
    fit = "fill"; box = shape;
    vi.advanceTimersByTime(400);
    const methods = t.calls.slice(from).filter((c) => c.startsWith("method"));
    e.stop();
    return { inList, back: t.x.rect, methods };
  }
  it.each([
    ["2.39:1", { left: 0, top: 138, width: 1920, height: 803 }, "0,138,1920,803"],
    ["4:3", { left: 240, top: 0, width: 1440, height: 1080 }, "240,0,1440,1080"],
    ["16:9 and stretched", { left: 0, top: 0, width: 1920, height: 1080 }, "0,0,1920,1080"],
  ])("%s: the list over the picture leaves the display method alone (#5273)", async (_n, shape, back) => {
    for (const size of ["3840x2160", "1920x1080", null]) expect(await list(shape, size)).toEqual({ inList: "980,133,912,513", back, methods: [] });
  });
  it("a picture of another shape keeps it in the list's window", async () => {
    expect((await list({ left: 0, top: 138, width: 1920, height: 803 }, "1440x1080")).inList).toBe("1094,133,684,513");
  });
  it("SD goes by the TV's own letterbox: its pixels are not square", async () => {
    expect((await list({ left: 0, top: 138, width: 1920, height: 803 }, "720x576")).methods).toEqual(["method LETTER_BOX", "method FULL_SCREEN"]);
  });
});

describe("how much is loaded before the picture", () => {
  it("is the TV's own amount unless one is given", async () => {
    const e = new AvPlayEngine();
    await e.start(screen(), { url: "u" });
    expect(t.calls.some((c) => c.startsWith("buffer"))).toBe(false);
    e.stop();
  });
  it("is set between open and prepare, for the start alone", async () => {
    const e = new AvPlayEngine(2);
    await e.start(screen(), { url: "u" });
    const at = t.calls.indexOf("buffer PLAYER_BUFFER_FOR_PLAY 2");
    expect(at).toBeGreaterThan(t.calls.indexOf("open u"));
    expect(at).toBeLessThan(t.calls.indexOf("prepare"));
    expect(t.calls.filter((c) => c.startsWith("buffer"))).toHaveLength(1);
    e.stop();
  });
  it("a TV that refuses it plays all the same", async () => {
    t.av.setBufferingParam = () => { throw new Error("NotSupportedError"); };
    const e = new AvPlayEngine(2);
    await e.start(screen(), { url: "u" });
    expect(t.state()).toBe("PLAYING");
    e.stop();
  });
});

describe("away from a channel and back", () => {
  it("every call in its turn, one object, marked while it plays", async () => {
    const v = screen();
    for (const u of ["a", "b", "a"]) {
      const e = new AvPlayEngine();
      await e.start(v, { url: u });
      expect(objects).toHaveLength(1);
      expect((objects[0]?.attrs as Record<string, string>)["data-plane"]).toBe("on");
      expect(v.style.visibility).toBe("hidden");
      e.stop();
      expect(objects).toHaveLength(0);
      expect(v.style.visibility).toBe("");
      expect(t.state()).toBe("NONE");
    }
  });
  it("a player stopped late does not close the one that took the TV's player over", async () => {
    const old = new AvPlayEngine(), next = new AvPlayEngine();
    await old.start(screen(), { url: "a" });
    await next.start(screen(), { url: "b" });
    old.stop();
    expect(t.state()).toBe("PLAYING");
    expect(objects).toHaveLength(1);
    next.stop();
    expect(t.state()).toBe("NONE");
  });
  it("the native player failing once hands the channel to AVPlay, which is the report's story", async () => {
    let bad = false;
    const native: PlayerEngine = { id: "native", supports: () => true, stop: () => undefined, start: () => (bad ? Promise.reject(new PlayFailure("native", "error", "4")) : Promise.resolve()) };
    const v = screen();
    const open = async () => { const said: string[] = []; const l = new PlayerLadder([native, new AvPlayEngine()], { onFail: (f) => said.push(f.message) }); const e = await l.play(v, { url: "a" }); l.stop(); return [e.id, ...said]; };
    expect(await open()).toEqual(["native"]);
    bad = true;
    expect(await open()).toEqual(["avplay", "native: error (4)"]);
  });
});

describe("sound with no picture", () => {
  it("is told only by what the player itself says", () => {
    expect(avPicture([V, A], [V, A])).toBe("yes");
    expect(avPicture([A], [A])).toBe("yes"); // radio
    expect(avPicture([V, A], [A])).toBe("none");
    expect(avPicture([V, A], [{ ...V, extra_info: '{"Width":"0","Height":"0"}' }, A])).toBe("none");
    expect(avPicture([V, A], [{ ...V, extra_info: "" }, A])).toBe("yes");
    expect(avPicture([V, A], [])).toBe("unknown");
    expect(avPicture(undefined, undefined)).toBe("unknown");
  });
  const watch = async () => { const e = new AvPlayEngine(); await e.start(screen(), { url: "u" }); const said: boolean[] = []; e.watchPicture((s) => said.push(s)); return { e, said }; };

  it("sets the box again once, then gives the channel up", async () => {
    t.x.current = [A];
    const { said } = await watch();
    const rects = () => t.calls.filter((c) => c.startsWith("rect")).length;
    expect(rects()).toBe(2); // given with the address, and again once it plays
    vi.advanceTimersByTime(9_000);
    expect(rects()).toBe(3);
    expect(said).toEqual([]);
    vi.advanceTimersByTime(6_000);
    expect(said).toEqual([false]);
    vi.advanceTimersByTime(60_000);
    expect(said).toHaveLength(1);
  });
  it("one look is enough for a healthy channel and for radio", async () => {
    for (const total of [[V, A], [A]]) {
      t.x.total = t.x.current = total;
      const { e, said } = await watch();
      vi.advanceTimersByTime(2_000);
      expect(said).toEqual([true]);
      e.stop();
    }
  });
  it("leaves alone a slow start, a stream standing still and a model that says nothing", async () => {
    t.x.current = [A]; t.x.moving = false;
    const slow = await watch();
    vi.advanceTimersByTime(20_000);
    expect(slow.said).toEqual([]);
    t.x.current = [V, A]; t.x.moving = true;
    vi.advanceTimersByTime(2_000);
    expect(slow.said).toEqual([true]);
    slow.e.stop();
    t.x.current = [];
    const mute = await watch();
    vi.advanceTimersByTime(60_000);
    expect(mute.said).toEqual([true]);
    mute.e.stop();
  });
  it("says nothing once the channel is left", async () => {
    t.x.current = [A];
    const { e, said } = await watch();
    e.stop();
    vi.advanceTimersByTime(60_000);
    expect(said).toEqual([]);
  });
});

describe("a pause the TV did not keep (#5886)", () => {
  it("says at once that the stream is gone, so it is opened again at its place", async () => {
    const v = screen(), e = new AvPlayEngine(), why: string[] = [];
    await e.start(v, { url: "http://a/rec", fromStart: true });
    e.onBroken = (w) => why.push(w);
    v.pause();
    await v.play();
    expect(why).toEqual([]);
    v.pause();
    t.av.close(); // the app lay behind another one
    expect(v.paused).toBe(true); // OK plays on, it does not pause once more
    await v.play();
    expect(why).toEqual(["avplay: closed while paused"]);
    e.stop();
  });
});
