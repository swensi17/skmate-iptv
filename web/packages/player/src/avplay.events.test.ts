import { afterEach, describe, expect, it, vi } from "vitest";
import { AvPlayEngine } from "./engines/avplay";

/** Samsung's player and as much of a page as the engine touches. */
function stage() {
  let listener: Record<string, (x?: unknown) => void> = {};
  const av = {
    open: () => undefined, close: () => undefined, stop: () => undefined, play: () => undefined,
    prepareAsync: (ok: () => void) => ok(), setListener: (l: Record<string, () => void>) => { listener = l; },
    setDisplayRect: () => undefined, getTotalTrackInfo: () => [], getCurrentTime: () => 0,
  };
  const heard: string[] = [];
  const video = new EventTarget() as unknown as HTMLVideoElement;
  Object.assign(video, { style: {}, getBoundingClientRect: () => ({ left: 0, top: 0, width: 1920, height: 1080 }), parentElement: { insertBefore: () => undefined } });
  for (const n of ["loadedmetadata", "playing", "timeupdate", "ended", "waiting"]) video.addEventListener(n, () => heard.push(n));
  vi.stubGlobal("window", { webapis: { avplay: av }, tizen: {}, innerWidth: 1920 });
  vi.stubGlobal("document", { createElement: () => ({ setAttribute: () => undefined, style: {} }) });
  vi.stubGlobal("getComputedStyle", () => ({ objectFit: "contain" }));
  return { video, heard, say: (n: string, x?: unknown) => listener[n]?.(x) };
}
afterEach(() => vi.unstubAllGlobals());

describe("Samsung's own player speaks through the page's element", () => {
  it("says when it is ready, plays, moves on and ends; nothing once stopped", async () => {
    const s = stage();
    const e = new AvPlayEngine();
    await e.start(s.video, { url: "http://a/1.ts" });
    expect(s.heard).toEqual(["loadedmetadata", "playing"]);
    s.say("oncurrentplaytime"); s.say("oncurrentplaytime");
    s.say("onstreamcompleted");
    expect(s.heard).toEqual(["loadedmetadata", "playing", "timeupdate", "ended"]);
    e.stop();
    s.say("onstreamcompleted");
    expect(s.heard).toHaveLength(4);
  });

  it("says when it runs short of data and goes on, and when the stream broke", async () => {
    const s = stage();
    const e = new AvPlayEngine();
    const broken: string[] = [];
    e.onBroken = (why) => broken.push(why);
    await e.start(s.video, { url: "http://a/1.ts" });
    s.heard.length = 0;
    s.say("onbufferingcomplete"); // the opening's own
    s.say("onbufferingstart"); s.say("onbufferingcomplete");
    expect(s.heard).toEqual(["waiting", "playing"]);
    s.say("onerror", "PLAYER_ERROR_CONNECTION_FAILED");
    expect(broken).toEqual(["avplay: PLAYER_ERROR_CONNECTION_FAILED"]);
    e.stop();
    s.say("onerror", "late");
    expect(broken).toHaveLength(1);
  });
});
