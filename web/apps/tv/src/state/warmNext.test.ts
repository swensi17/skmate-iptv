import { afterEach, describe, expect, it, vi } from "vitest";
import { canWarm } from "@skmate/player";
import { loginIn, mayWarm, roomFor } from "./warmNext";

const says = (info: object) => vi.fn(async (_u: string) => new Response(JSON.stringify({ user_info: info })));
afterEach(() => vi.unstubAllGlobals());

describe("a second stream beside the one on screen", () => {
  it("reads the account in a channel's address", () => {
    expect(loginIn("http://p.example:8080/live/user/pass/12.m3u8")).toEqual({ base: "http://p.example:8080", user: "user", pass: "pass" });
    expect(loginIn("https://cdn.example/news/index.m3u8")).toBeNull();
  });
  it("takes no address the waking of slow servers takes: the next channel is asked for by one of the two", () => {
    const xtream = ["http://p.example:8080/live/user/pass/12.m3u8", "http://p.example/user/pass/12.m3u8", "https://p.example/live/user/pass/12.m3u8?x=1"];
    const keyed = ["http://a.example/8522/video.m3u8?token=x", "https://a.example/iptv/K7F3A9QX21/301/index.m3u8"];
    const open = ["https://a.example/hls/301/index.m3u8", "https://cdn.example/news/index.m3u8"];
    for (const u of xtream) expect([u, !!loginIn(u), canWarm(u)]).toEqual([u, true, false]);
    for (const u of keyed) expect([u, !!loginIn(u), canWarm(u)]).toEqual([u, false, false]);
    for (const u of open) expect([u, !!loginIn(u), canWarm(u)]).toEqual([u, false, true]);
  });
  it("asks for none where the provider allows one, or does not say", () => {
    expect(roomFor({ max_connections: "1", active_cons: "0" })).toBe(false);
    expect(roomFor({ max_connections: "2", active_cons: "1" })).toBe(true);
    expect(roomFor({ max_connections: "2", active_cons: "2" })).toBe(false);
    expect(roomFor({ max_connections: null, active_cons: "1" })).toBe(false);
    expect(roomFor({ max_connections: "3" })).toBe(false);
    expect(roomFor(undefined)).toBe(false);
  });
  it("only an account that answers it has room is taken at its word", async () => {
    const net = says({ max_connections: "3", active_cons: "1" });
    vi.stubGlobal("fetch", net);
    expect(await mayWarm("http://x.example/iptv/AB12CD34EF56/206/index.m3u8")).toBe(false);
    expect(net).not.toHaveBeenCalled();
    expect(await mayWarm("http://a.example/live/u/p/1.m3u8")).toBe(true);
    expect(await mayWarm("http://a.example/live/u/p/2.m3u8")).toBe(true);
    expect(net).toHaveBeenCalledTimes(1);
    vi.stubGlobal("fetch", says({ max_connections: "1", active_cons: "1" }));
    expect(await mayWarm("http://b.example/live/u/p/1.m3u8")).toBe(false);
    vi.stubGlobal("fetch", vi.fn(async () => { throw new Error("cors"); }));
    expect(await mayWarm("http://c.example/live/u/p/1.m3u8")).toBe(false);
  });
});
