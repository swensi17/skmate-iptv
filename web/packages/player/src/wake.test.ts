import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { canWarm, StreamWarmer, WARM_BLAME_MS, WARM_BLAMED_MS, WARM_FAST_REST_MS, WARM_FAST_RUN, WARM_FRESH_MS, WARM_GAP_MS, WARM_REFUSED_MS, WARM_SLOW_FOR_MS, WARM_SLOW_MS } from "./wake";

const ch = (n: number, host = "a.tv") => `https://${host}/ch${n}/video.m3u8`;

describe("canWarm", () => {
  it("takes a playlist whose address is the same for everybody", () => {
    for (const u of ["http://a.tv/8522/video.m3u8", "https://a.tv/hls/first-channel/index.m3u8", "http://a.tv/s/301/index.m3u8?quality=hd"]) expect(canWarm(u), u).toBe(true);
  });
  it("leaves an address with the viewer's key alone: the provider counts what the key opens (#5451)", () => {
    for (const u of ["http://a.tv/8522/video.m3u8?token=x", "https://a.tv/iptv/K7F3A9QX21/301/index.m3u8", "https://a.tv/iptv/ABCDEFGH/301/index.m3u8", "http://a.tv/301/index.m3u8?a=9f8e7d6c5b4a"]) expect(canWarm(u), u).toBe(false);
  });
  it("leaves accounts that count connections, raw streams and own headers alone", () => {
    for (const u of ["http://a.tv/live/u/p/1.m3u8", "http://a.tv:8080/u/p/123.m3u8", "http://a.tv/x.m3u8?username=u&password=p", "http://u:p@a.tv/x.m3u8", "http://a.tv/1.ts", "http://a.tv/play/1", "rtmp://a.tv/x.m3u8"]) expect(canWarm(u), u).toBe(false);
    expect(canWarm(ch(1), { Referer: "x" })).toBe(false);
  });
});

describe("StreamWarmer", () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.useRealTimers(); });
  const make = (status = 200, took = 2000, slow = ["a.tv", "b.tv"]) => {
    const asked: string[] = [];
    const signals: AbortSignal[] = [];
    const w = new StreamWarmer((u, s) => { asked.push(u); signals.push(s); return new Promise((r) => { setTimeout(() => r(status), took); }); });
    for (const h of slow) w.opened(ch(0, h), WARM_SLOW_MS);
    return { w, asked, signals };
  };

  it("asks nothing of a server whose channels open quickly, until one is slow", async () => {
    const { w, asked } = make(200, 2000, []);
    w.opened(ch(0), WARM_SLOW_MS - 1);
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(3000);
    expect(asked).toHaveLength(0);
    w.opened(ch(0), WARM_SLOW_MS);
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(3000);
    expect(asked).toHaveLength(1);
    await vi.advanceTimersByTimeAsync(WARM_SLOW_FOR_MS);
    w.soon(ch(2), undefined, 0); await vi.advanceTimersByTimeAsync(3000);
    expect(asked).toHaveLength(1);
  });

  it("asks only for the channel the cursor stopped on", async () => {
    const { w, asked } = make();
    for (let i = 0; i < 5; i++) { w.soon(ch(i), undefined, 350); await vi.advanceTimersByTimeAsync(100); }
    await vi.advanceTimersByTimeAsync(400);
    expect(asked).toEqual([ch(4)]);
  });

  it("keeps a pause between requests and one request at a time", async () => {
    const { w, asked, signals } = make();
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(1);
    w.soon(ch(2), undefined, 0); await vi.advanceTimersByTimeAsync(WARM_GAP_MS - 10);
    expect(asked).toHaveLength(1);
    await vi.advanceTimersByTimeAsync(20);
    expect(asked).toHaveLength(2);
    expect(signals[0]!.aborted).toBe(true);
    expect(signals[1]!.aborted).toBe(false);
  });

  it("does not ask again for a channel still awake", async () => {
    const { w, asked } = make();
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(5000);
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(5000);
    expect(asked).toHaveLength(1);
    await vi.advanceTimersByTimeAsync(WARM_FRESH_MS);
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(5000);
    expect(asked).toHaveLength(2);
  });

  it("leaves a server that refused alone", async () => {
    const { w, asked } = make(403);
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(5000);
    w.soon(ch(2), undefined, 0); await vi.advanceTimersByTimeAsync(5000);
    expect(asked).toHaveLength(1);
    w.soon(ch(2, "b.tv"), undefined, 0); await vi.advanceTimersByTimeAsync(5000);
    expect(asked).toHaveLength(2);
    await vi.advanceTimersByTimeAsync(WARM_REFUSED_MS);
    w.soon(ch(3), undefined, 0); await vi.advanceTimersByTimeAsync(5000);
    expect(asked).toHaveLength(3);
  });

  it("stops asking a server that answers at once", async () => {
    const { w, asked } = make(200, 100);
    for (let i = 0; i < WARM_FAST_RUN + 3; i++) { w.soon(ch(i), undefined, 0); await vi.advanceTimersByTimeAsync(2000); }
    expect(asked).toHaveLength(WARM_FAST_RUN);
    await vi.advanceTimersByTimeAsync(WARM_FAST_REST_MS);
    w.soon(ch(99), undefined, 0); await vi.advanceTimersByTimeAsync(2000);
    expect(asked).toHaveLength(WARM_FAST_RUN + 1);
  });

  it("lets the opened channel's request go on and drops another's", async () => {
    const { w, signals } = make();
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(10);
    w.cancel(ch(1)); expect(signals[0]!.aborted).toBe(false);
    w.cancel(ch(2)); expect(signals[0]!.aborted).toBe(true);
  });

  it("leaves a server alone for a day when the picture broke right after a neighbour was woken", async () => {
    const { w, asked } = make();
    w.soon(ch(2), undefined, 0); await vi.advanceTimersByTimeAsync(3000);
    w.blame(ch(1, "b.tv")); // another server's trouble
    w.soon(ch(3), undefined, 0); await vi.advanceTimersByTimeAsync(3000);
    expect(asked).toHaveLength(2);
    w.blame(ch(1));
    w.soon(ch(4), undefined, 0); await vi.advanceTimersByTimeAsync(3000);
    expect(asked).toHaveLength(2);
    await vi.advanceTimersByTimeAsync(WARM_BLAMED_MS);
    w.soon(ch(4), undefined, 0); await vi.advanceTimersByTimeAsync(3000);
    expect(asked).toHaveLength(3);
  });

  it("does not take the blame for a break long after", async () => {
    const { w, asked } = make();
    w.soon(ch(2), undefined, 0); await vi.advanceTimersByTimeAsync(WARM_BLAME_MS + 1000);
    w.blame(ch(1));
    w.soon(ch(3), undefined, 0); await vi.advanceTimersByTimeAsync(3000);
    expect(asked).toHaveLength(2);
  });

  it("wakes nothing for a screen already left", async () => {
    const { w, asked, signals } = make();
    w.soon(ch(1), undefined, 0); await vi.advanceTimersByTimeAsync(10);
    w.soon(ch(2), undefined, 2500); w.forget(); await vi.advanceTimersByTimeAsync(5000);
    expect(asked).toEqual([ch(1)]);
    expect(signals[0]!.aborted).toBe(false);
  });
});
