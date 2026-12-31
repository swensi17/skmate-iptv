import { expect, it } from "vitest";
import type { EnginePreference } from "@skmate/player";
import { needOf } from "./streamLibrary";

const list = (...urls: string[]) => urls.map((url) => ({ url }));
const live = list("http://a.example/live/1.m3u8", "http://a.example/live/2.m3u8", "http://b.example/live/3.m3u8");
const need = (channels: Parameters<typeof needOf>[0], known: Record<string, string> = {}, own = true, engine: EnginePreference = "auto", tizen = false) =>
  needOf(channels, engine, own, tizen, { get: () => null, ofServer: (url) => known[url.split("/")[2] as string] ?? null });

it("is not made ready where others play the channels", () => {
  expect(need(live, { "a.example": "native", "b.example": "avplay" })).toBe("none");
  expect(need(list("http://a.example/1.ts", "http://a.example/2.ts"), {}, false)).toBe("none");
  expect(need([], {}, false)).toBe("none");
});
it("only its file is brought near while nobody knows who plays them", () => {
  expect(need(live)).toBe("fetch");
  expect(need(live, { "a.example": "native" })).toBe("fetch");
  expect(need(live, { "a.example": "hlsjs" }, true, "native")).toBe("fetch"); // the player chosen by hand goes first
});
it("is started where it opens them", () => {
  expect(need(live, {}, false)).toBe("run"); // the page's decoder takes no playlist
  expect(need(live, { "a.example": "native", "b.example": "hlsjs" })).toBe("run");
  expect(need(live, { "a.example": "native" }, true, "hls")).toBe("run");
  expect(need([{ url: "http://a.example/1.m3u8", headers: { Referer: "http://x" } }])).toBe("run"); // <video> sends no headers
});
it("a Samsung sends the one header it can by its own player", () => {
  const agent = [{ url: "http://a.example/1.m3u8", headers: { "User-Agent": "X" } }];
  expect(need(agent, { "a.example": "avplay" }, true, "auto", true)).toBe("none");
  expect(need(agent, { "a.example": "avplay" })).toBe("run");
});
