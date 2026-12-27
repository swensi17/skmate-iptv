import { describe, expect, it, vi } from "vitest";
import { PlayFailure, type PlayerEngine, type Source } from "./engine";
import { PlayerLadder } from "./ladder";

const video = {} as HTMLVideoElement;
const src: Source = { url: "http://h/1.m3u8" };

function fake(id: string, behaviour: "ok" | "fail" | "hang" | "unsupported"): PlayerEngine & { stops: number } {
  const e = {
    id, stops: 0,
    supports: () => behaviour !== "unsupported",
    start: () => behaviour === "ok" ? Promise.resolve()
      : behaviour === "fail" ? Promise.reject(new PlayFailure(id, "error"))
      : new Promise<void>(() => undefined),
    stop() { e.stops++; },
  };
  return e;
}

describe("PlayerLadder", () => {
  it("plays with the first engine that works", async () => {
    const a = fake("a", "ok");
    const ladder = new PlayerLadder([a, fake("b", "ok")]);
    expect((await ladder.play(video, src)).id).toBe("a");
    expect(ladder.current?.id).toBe("a");
  });

  it("moves to the next engine after a failure and stops the failed one", async () => {
    const a = fake("a", "fail");
    const b = fake("b", "ok");
    const fails: string[] = [];
    const ladder = new PlayerLadder([a, b], { onFail: (f) => fails.push(f.engineId) });
    expect((await ladder.play(video, src)).id).toBe("b");
    expect(fails).toEqual(["a"]);
    expect(a.stops).toBe(1);
  });

  it("skips engines that do not support the source", async () => {
    const tried: string[] = [];
    const ladder = new PlayerLadder([fake("a", "unsupported"), fake("b", "ok")], { onTry: (id) => tried.push(id) });
    await ladder.play(video, src);
    expect(tried).toEqual(["b"]);
  });

  it("gives up on an engine that hangs", async () => {
    vi.useFakeTimers();
    const ladder = new PlayerLadder([fake("a", "hang"), fake("b", "ok")], {}, { openTimeoutMs: 1000 });
    const result = ladder.play(video, src);
    await vi.advanceTimersByTimeAsync(1000);
    expect((await result).id).toBe("b");
    vi.useRealTimers();
  });

  it("gives the others only a short time once the server has refused the address", async () => {
    vi.useFakeTimers();
    const refused = { ...fake("a", "fail"), start: () => Promise.reject(new PlayFailure("a", "error", "manifestLoadError http error 403")) };
    const result = new PlayerLadder([refused, fake("b", "hang"), fake("c", "ok")], {}, { openTimeoutMs: 12_000 }).play(video, src);
    await vi.advanceTimersByTimeAsync(4_000);
    expect((await result).id).toBe("c");
    vi.useRealTimers();
  });

  it("reports the last failure when nothing plays", async () => {
    const ladder = new PlayerLadder([fake("a", "fail"), fake("b", "fail")]);
    await expect(ladder.play(video, src)).rejects.toMatchObject({ engineId: "b", reason: "error" });
  });

  it("reports unsupported when no engine can try", async () => {
    await expect(new PlayerLadder([fake("a", "unsupported")]).play(video, src)).rejects.toMatchObject({ reason: "unsupported" });
  });

  it("a newer request replaces the one in progress", async () => {
    vi.useFakeTimers();
    const slow = fake("slow", "hang");
    const ladder = new PlayerLadder([slow], {}, { openTimeoutMs: 1000 });
    const first = ladder.play(video, src).catch((e: PlayFailure) => e);
    ladder.stop();
    await vi.advanceTimersByTimeAsync(1000);
    expect(await first).toBeInstanceOf(PlayFailure);
    vi.useRealTimers();
  });
});

describe("two quick switches on one engine (webOS NATIVE, #1954)", () => {
  it("the start that was replaced does not stop the newer channel playing on the same engine", async () => {
    const pending: Array<() => void> = [];
    const e = {
      id: "native", stops: 0,
      supports: () => true,
      start: () => new Promise<void>((resolve) => { pending.push(resolve); }),
      stop() { e.stops++; },
    };
    const ladder = new PlayerLadder([e], {}, { openTimeoutMs: 60_000 });
    const first = ladder.play(video, src).catch((x: PlayFailure) => x);
    const second = ladder.play(video, { url: "http://h/2.m3u8" });
    expect(e.stops).toBe(1); // the first start was stopped by the newer request
    // The newer stream plays: the element's "playing" reaches both starts.
    pending.forEach((r) => r());
    expect(await second).toBe(e);
    expect(await first).toBeInstanceOf(PlayFailure);
    expect(e.stops).toBe(1);
    expect(ladder.current).toBe(e);
  });
});

describe("the look at a stream that does not name its type", () => {
  const bare = { url: "http://h/live/u/p/42" };
  const engine = (id: string, ok: boolean, plays?: "hls" | "ts") => ({ id, ...(plays ? { plays } : {}), supports: () => true, start: () => (ok ? Promise.resolve() : Promise.reject(new PlayFailure(id, "error"))), stop: () => undefined });
  it("is not taken while the TV's own decoder plays it", async () => {
    const probe = vi.fn(async () => "ts" as const);
    await new PlayerLadder([engine("native", true), engine("hlsjs", true, "hls")], {}, { probe }).play(video, bare);
    expect(probe).not.toHaveBeenCalled();
  });
  it("is taken once when the turn comes to an engine of one kind, and passes by the other", async () => {
    const probe = vi.fn(async () => "ts" as const);
    const played = await new PlayerLadder([engine("native", false), engine("hlsjs", true, "hls"), engine("mpegts", true, "ts")], {}, { probe }).play(video, bare);
    expect(played.id).toBe("mpegts");
    expect(probe).toHaveBeenCalledTimes(1);
  });
});

describe("a server that says there are too many viewings", () => {
  const engine = (id: string, says?: string) => ({ id, supports: () => true, start: vi.fn(() => (says ? Promise.reject(new PlayFailure(id, "error", says)) : Promise.resolve())), stop: () => undefined });
  it("is not asked by the other players (#5451)", async () => {
    for (const status of [429, 458, 509]) {
      const next = engine("native");
      await expect(new PlayerLadder([engine("hlsjs", `http error ${status}`), next]).play(video, src)).rejects.toBeInstanceOf(PlayFailure);
      expect(next.start).not.toHaveBeenCalled();
    }
  });
  it("refusing a channel on the player it just played on, is not asked by the others", async () => {
    const next = engine("native");
    await expect(new PlayerLadder([engine("hlsjs", "http error 403"), next], {}, { playedOn: "hlsjs" }).play(video, src)).rejects.toBeInstanceOf(PlayFailure);
    expect(next.start).not.toHaveBeenCalled();
  });
  it("refusing a channel that has not played, leaves the other players their turn", async () => {
    expect((await new PlayerLadder([engine("hlsjs", "http error 403"), engine("native")], {}, { playedOn: "native" }).play(video, src)).id).toBe("native");
  });
});
