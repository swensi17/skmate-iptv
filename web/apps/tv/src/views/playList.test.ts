import { afterEach, describe, expect, it, vi } from "vitest";
import type { Channel } from "@skmate/core";
import { favKey } from "../state/favorites";
import { keepPlayList, leavePlace, livePlace, rememberLivePlace, startupList, turnPlaylist } from "./LiveView";

const ch = (id: string, group: string): Channel => ({ id, name: id, group, url: id }) as Channel;
const all = [ch("a", "News"), ch("b", "News"), ch("c", "Kids")];
const favs = new Set<string>([favKey(all[1]!), favKey(all[2]!)]);

describe("the list the last channel was watched from", () => {
  it("plays on in favourites", () => {
    const list = [all[1]!, all[2]!];
    keepPlayList(all[1]!, list, all, favs, []);
    expect(startupList(all[1]!, all, favs, [])).toEqual(list);
  });
  it("plays on in a group", () => {
    keepPlayList(all[0]!, [all[0]!, all[1]!], all, new Set(), []);
    expect(startupList(all[0]!, all, new Set(), [])).toEqual([all[0], all[1]]);
  });
  it("plays on in favourites when the provider gave its channels new addresses (#5589)", () => {
    const at = (n: string, key: string) => ({ ...ch(n, "News"), url: `http://tv.example/${n}?token=${key}` }) as Channel;
    const was = [at("a", "1"), at("b", "1"), at("c", "1")], now = [at("a", "2"), at("b", "2"), at("c", "2")];
    const kept = new Set<string>([favKey(was[1]!), favKey(was[2]!)]);
    keepPlayList(was[1]!, [was[1]!, was[2]!], was, kept, []);
    // The start comes in the same moment as the playlist: the favourites on hand are still the ones saved.
    expect(startupList(now[1]!, now, kept, [])).toEqual([now[1], now[2]]);
  });
  it("stays the category it was opened in when another holds the same channels", () => {
    const every = new Set<string>(all.map(favKey));
    rememberLivePlace("~fav", "a");
    keepPlayList(all[0]!, all, all, every, []);
    expect(livePlace().group).toBe("~fav");
    rememberLivePlace("Kids", "c");
    keepPlayList(all[2]!, [all[2]!], all, new Set([favKey(all[2]!)]), []);
    expect(livePlace().group).toBe("Kids");
  });
  it("forgets an older list after a channel opened from a search", () => {
    keepPlayList(all[1]!, [all[1]!, all[2]!], all, favs, []);
    keepPlayList(all[1]!, [all[1]!], all, favs, []);
    expect(startupList(all[1]!, all, favs, [])).toBe(all);
  });
});

describe("the place the channels screen opens on after the player", () => {
  afterEach(() => vi.unstubAllGlobals());
  it("is a list that shows the channel, also when its group is hidden (#4857)", () => {
    keepPlayList(all[0]!, all, all, new Set(), []);
    vi.stubGlobal("localStorage", { getItem: (k: string) => (k.startsWith("skmate.liveCategories") ? JSON.stringify({ hidden: ["Kids"], order: [] }) : null), setItem: () => undefined });
    leavePlace(all[2]!, all, favs, []);
    expect(livePlace()).toMatchObject({ group: "~fav", channel: "c" });
    leavePlace(all[0]!, all, new Set(), []);
    expect(livePlace()).toMatchObject({ group: "~all", channel: "a" });
    leavePlace(all[2]!, all, new Set(), [all[2]!]);
    expect(livePlace()).toMatchObject({ group: "~recent", channel: "c" });
  });
  it("stays in its category while the playlist is still being read (#5472)", () => {
    rememberLivePlace("Kids", "a");
    leavePlace(all[2]!, all.slice(0, 2), new Set(), []);
    expect(livePlace()).toMatchObject({ group: "Kids", channel: "c" });
  });
  it("is each playlist's own (#5472)", () => {
    turnPlaylist("1");
    rememberLivePlace("Kids", "c");
    leavePlace(all[2]!, all, new Set(), []);
    expect(turnPlaylist("1")).toBe(false);
    expect(turnPlaylist("2")).toBe(true);
    expect(livePlace()).toMatchObject({ group: "~all", channel: null });
    expect(turnPlaylist("1")).toBe(true);
    expect(livePlace().group).toBe("Kids");
  });
});
