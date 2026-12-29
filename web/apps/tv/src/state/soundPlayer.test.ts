import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setSoundSetting, soundWanted } from "./soundSetting";
import { playerFor, rememberPlayer } from "./soundPlayer";

describe("the player a picked track is heard on (#935)", () => {
  const data = new Map<string, string>();
  beforeEach(() => { data.clear(); vi.stubGlobal("localStorage", { getItem: (k: string) => data.get(k) ?? null, setItem: (k: string, v: string) => { data.set(k, v); } }); });
  afterEach(() => { vi.unstubAllGlobals(); });
  it("holds when the address gets a new token, and is not said of another channel", () => {
    rememberPlayer("Кино|http://a.tv/7/index.m3u8?token=aaa", "hls");
    expect(playerFor("Кино|http://a.tv/7/index.m3u8?token=bbb")).toBe("hls");
    expect(playerFor("Кино|http://a.tv/8/index.m3u8?token=bbb")).toBeNull();
  });
  it("reads what was written before 2.9.28", () => {
    data.set("skmate.hlsSubs.Кино|http://a.tv/7/index.m3u8?token=aaa", "1");
    expect(playerFor("Кино|http://a.tv/7/index.m3u8?token=aaa")).toBe("hls");
  });
  it("Samsung's own player is for Samsung only", () => {
    rememberPlayer("a", "avplay");
    expect(playerFor("a")).toBeNull();
  });
});

describe("the language of sound", () => {
  afterEach(() => { vi.unstubAllGlobals(); setSoundSetting("app"); });
  it("is the app's until another is chosen", () => {
    vi.stubGlobal("document", { documentElement: { lang: "kk" } });
    expect(soundWanted()).toBe("kk");
    setSoundSetting("stream");
    expect(soundWanted()).toBe("");
    setSoundSetting("rus");
    expect(soundWanted()).toBe("rus");
  });
});
