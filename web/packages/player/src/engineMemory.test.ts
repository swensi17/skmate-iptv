import { describe, expect, it } from "vitest";
import { EngineMemory, streamKey } from "./engineMemory";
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
});
