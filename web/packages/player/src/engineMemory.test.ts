import { describe, expect, it } from "vitest";
import { EngineMemory, streamKey, falseStart, putLast } from "./engineMemory";
import type { PlayerEngine } from "./engine";

const store = () => { const m = new Map<string, string>(); return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); } }; };
const e = (id: string) => ({ id }) as unknown as PlayerEngine;

describe("the engine that opened a stream", () => {
  it("is kept by the address without its token, and goes first next time", () => {
    const s = store();
    const mem = new EngineMemory(() => s);
    expect(streamKey("http://h/ch/1/index.m3u8?token=abc")).toBe("http://h/ch/1/index.m3u8");
    mem.remember("http://h/ch/1/index.m3u8?token=abc", "hlsjs");
    expect(mem.get("http://h/ch/1/index.m3u8?token=xyz")).toBe("hlsjs");
    expect(mem.order([e("native"), e("hlsjs"), e("mpegts")], "http://h/ch/1/index.m3u8?token=new").map((x) => x.id)).toEqual(["hlsjs", "native", "mpegts"]);
  });
  it("leaves the order alone for an unknown stream or an engine not in the list", () => {
    const s = store();
    const mem = new EngineMemory(() => s);
    expect(mem.order([e("native"), e("hlsjs")], "http://h/x").map((x) => x.id)).toEqual(["native", "hlsjs"]);
    mem.remember("http://h/x", "avplay");
    expect(mem.order([e("native"), e("hlsjs")], "http://h/x").map((x) => x.id)).toEqual(["native", "hlsjs"]);
  });
  it("puts the player of the server's last three streams first for a channel never opened, and only when they agree", () => {
    const s = store();
    const mem = new EngineMemory(() => s);
    const first = (url: string) => mem.order([e("native"), e("hlsjs")], url)[0]?.id;
    mem.remember("http://h:80/1.m3u8", "hlsjs");
    mem.remember("http://h:80/2.m3u8", "hlsjs");
    expect(first("http://h:80/9.m3u8")).toBe("native"); // two are not enough
    mem.remember("http://h:80/3.m3u8", "hlsjs");
    expect(first("http://h:80/9.m3u8?t=1")).toBe("hlsjs");
    expect(first("http://h:80/live/9")).toBe("native"); // the same server's raw streams are another matter
    expect(first("http://other/9.m3u8")).toBe("native");
    mem.remember("http://h:80/4.m3u8", "native");
    expect(first("http://h:80/9.m3u8")).toBe("native");
  });
});

describe("one bad open does not move a channel to another player for good", () => {
  const chain = ["native", "hlsjs", "mpegts", "avplay"].map(e);
  const fresh = () => { const s = store(); return { s, mem: new EngineMemory(() => s) }; };
  const first = (mem: EngineMemory, url: string) => mem.order(chain, url)[0]?.id;

  it("native, one fall to AVPlay on the return, then native goes first again", () => {
    const { mem } = fresh();
    mem.remember("http://h/1.ts", "native");
    mem.remember("http://h/1.ts", "avplay");
    expect(first(mem, "http://h/1.ts")).toBe("native");
    mem.remember("http://h/1.ts", "native"); // it opened: the fall is forgotten
    mem.remember("http://h/1.ts", "avplay");
    expect(first(mem, "http://h/1.ts")).toBe("native");
    mem.remember("http://h/1.ts", "avplay"); // twice in a row: that is how it opens
    expect(first(mem, "http://h/1.ts")).toBe("avplay");
  });
  it("AVPlay needs two opens on a new channel too, any other player takes its place at once", () => {
    const { mem } = fresh();
    mem.remember("http://h/1.ts", "avplay");
    expect(first(mem, "http://h/1.ts")).toBe("native");
    mem.remember("http://h/1.ts", "avplay");
    expect(first(mem, "http://h/1.ts")).toBe("avplay");
    mem.remember("http://h/1.ts", "mpegts");
    expect(first(mem, "http://h/1.ts")).toBe("mpegts");
  });
  it("three single falls to AVPlay do not send the whole server there", () => {
    const { mem } = fresh();
    for (const n of [1, 2, 3]) mem.remember(`http://h/${n}.ts`, "avplay");
    expect(first(mem, "http://h/9.ts")).toBe("native");
    for (const n of [1, 2, 3]) mem.remember(`http://h/${n}.ts`, "avplay");
    expect(first(mem, "http://h/9.ts")).toBe("avplay");
  });
  it("AVPlay kept by an older version, or a week ago, is asked again", () => {
    const { s, mem } = fresh();
    s.setItem("skmate.engineFor.v1", JSON.stringify({ "http://h/1.ts": "avplay", "http://h/2.ts": "avplay>avplay>100", "http://h/3.ts": "hlsjs" }));
    expect(["1", "2", "3"].map((n) => first(mem, `http://h/${n}.ts`))).toEqual(["native", "native", "hlsjs"]);
    mem.remember("http://h/2.ts", "avplay");
    expect(first(mem, "http://h/2.ts")).toBe("avplay");
  });
});

describe("a player that only said it plays", () => {
  it("is told from a break in the middle of watching", () => {
    expect(falseStart(20, 4)).toBe(true);
    expect(falseStart(20, 2)).toBe(false); // the network
    expect(falseStart(60_000, 4)).toBe(false);
  });
  it("goes last, the others keep their turn", () => {
    expect(putLast([{ id: "native" }, { id: "hls.js" }, { id: "mpegts.js" }], "native").map((e) => e.id)).toEqual(["hls.js", "mpegts.js", "native"]);
  });
  it("takes no hint from the server's channels for a recording, only its own last player", () => {
    const kept: Record<string, string> = {};
    const m2 = new EngineMemory(() => ({ getItem: (k) => kept[k] ?? null, setItem: (k, v) => { kept[k] = v; } }));
    for (const n of [1, 2, 3]) m2.remember(`http://h/ch${n}/index.m3u8`, "hlsjs");
    const engines = ["native", "hlsjs"].map((id) => ({ id })) as unknown as Parameters<typeof m2.order>[0];
    const archive = "http://h/ch1/archive-1797610000-3600.m3u8?token=a";
    expect(m2.order(engines, archive, true)[0]?.id).toBe("native");
    expect(m2.order(engines, archive)[0]?.id).toBe("hlsjs");
    m2.remember(archive, "hlsjs");
    expect(m2.order(engines, archive, true)[0]?.id).toBe("hlsjs");
  });
  it("gives a recording's first seconds longer: one lost there goes to the next player", () => {
    expect(falseStart(4_000, 3)).toBe(false);
    expect(falseStart(4_000, 3, true)).toBe(true);
    expect(falseStart(60_000, 3, true)).toBe(false);
    expect(falseStart(4_000, 2, true)).toBe(false);
  });
});
