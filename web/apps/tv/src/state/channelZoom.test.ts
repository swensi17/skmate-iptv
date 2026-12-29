import { afterEach, expect, it, vi } from "vitest";
import type { Channel } from "@skmate/core";
import { itemPrefs } from "@skmate/player";
import { channelZoom, keepChannelZoom } from "./channelZoom";

const ch = (name: string, url: string): Channel => ({ id: name, name, url, group: "g", tvgId: "one" }) as Channel;
const s = { zoomMode: "fit", aspect: "fit" } as Parameters<typeof channelZoom>[1];
const kept = new Map<string, string>();
vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => void kept.set(k, v), removeItem: (k: string) => void kept.delete(k) });
afterEach(() => kept.clear());

it("a shape picked on a channel is its own, though its copies share the tvg-id", () => {
  const hd = ch("Кино HD", "http://h/1.ts"), sd = ch("Кино SD", "http://h/2.ts");
  keepChannelZoom(hd, "stretch");
  expect([channelZoom(hd, s), channelZoom(sd, s)]).toEqual(["stretch", "fit"]);
  keepChannelZoom(sd, "crop");
  expect([channelZoom(hd, s), channelZoom(sd, s)]).toEqual(["stretch", "crop"]);
});
it("stays when the provider puts a new token into the address", () => {
  keepChannelZoom(ch("Кино", "http://h/1.m3u8?token=a1"), "stretch");
  expect(channelZoom(ch("Кино", "http://h/1.m3u8?token=b2"), s)).toBe("stretch");
});
it("what was kept by the tvg-id before still counts", () => {
  itemPrefs.rememberZoom("one", "crop");
  expect(channelZoom(ch("Кино", "http://h/1.ts"), s)).toBe("crop");
});
