import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { historyKey } from "./history";
import { joinPlaylists } from "./playlists";
import { claim, forgetPlaylist, recentSeen, unwatched, watched, type Seen } from "./seen";

const ch = (id: string, name: string, url: string, tvgId?: string): Channel => ({ id, name, url, group: "", ...(tvgId ? { tvgId } : {}) });
// One provider, two logins: the same names at the same host. Each playlist counts its channels from 1.
const a = [ch("1", "Первый", "http://p.tv/live/ann/1.ts", "one"), ch("2", "Матч ТВ", "http://p.tv/live/ann/2.ts")];
const b = [ch("1", "Первый", "http://p.tv/live/bob/1.ts", "one"), ch("2", "Матч ТВ", "http://p.tv/live/bob/2.ts")];
const none: Seen = { keys: [], of: {} };
const names = (l: readonly Channel[]) => l.map((c) => c.url);
const all = joinPlaylists([{ playlist: "1", channels: a }, { playlist: "2", channels: b }]);

describe("the history belongs to the playlist it was watched in", () => {
  const seen = watched(none, a[0] as Channel, "1");
  it("does not turn up in another playlist of the same provider, and is back with its own", () => {
    expect(recentSeen(b, "2", seen)).toEqual([]);
    expect(names(recentSeen(a, "1", seen))).toEqual([a[0]?.url]);
  });
  it("among all playlists it is the channel of its own one", () => {
    expect(recentSeen(all, "*all", seen).map((c) => c.id)).toEqual(["1@1"]);
    const two = watched(seen, all[2] as Channel, "*all"); // the other login's, watched among all
    expect(names(recentSeen(b, "2", two))).toEqual([b[0]?.url]);
    expect(names(recentSeen(a, "1", two))).toEqual([a[0]?.url]);
  });
  it("one address in two playlists is remembered in both, and stays when one is deleted", () => {
    const both = watched(watched(none, a[0] as Channel, "1"), a[0] as Channel, "3");
    expect(both.keys).toHaveLength(1);
    const left = forgetPlaylist(both, a, "1", "3", 1);
    expect(recentSeen(a, "1", left)).toHaveLength(1);
    expect(recentSeen(a, "3", left)).toHaveLength(0);
  });
  it("watched in the later of two playlists with one channel, it is found in the earlier one among all", () => {
    const joined = joinPlaylists([{ playlist: "1", channels: a }, { playlist: "3", channels: a }]);
    expect(joined).toHaveLength(2);
    expect(recentSeen(joined, "*all", watched(none, a[0] as Channel, "3")).map((c) => c.id)).toEqual(["1@1"]);
  });
  it("a deleted playlist takes its records along, and nothing is left with the last one", () => {
    const two = watched(seen, b[1] as Channel, "2");
    const left = forgetPlaylist(two, b, "2", "1", 1);
    expect(left.keys).toEqual([historyKey(b[1] as Channel)]);
    expect(Object.keys(left.of)).toEqual(left.keys);
    expect(forgetPlaylist(left, b, "2", "2", 0)).toEqual(none);
  });
  it("survives a new token, a new login and a new address of the same playlist", () => {
    for (const url of ["http://p.tv/live/ann/1.ts?t=NEW", "http://p.tv/live/other/1.ts", "https://moved.tv/x/77.m3u8"]) {
      expect(names(recentSeen([ch("9", "Первый", url)], "1", seen))).toEqual([url]);
    }
  });
  it("never guesses among several of one name at a new address", () => {
    expect(recentSeen([ch("1", "Первый", "http://m.tv/1"), ch("2", "Первый", "http://m.tv/2")], "1", seen)).toEqual([]);
  });
  it("takes one channel off and keeps the other playlist's", () => {
    const two = watched(seen, b[0] as Channel, "2");
    expect(unwatched(two, b, "2", b[0] as Channel).keys).toEqual([historyKey(a[0] as Channel)]);
  });
});

describe("a history from before it knew the playlist", () => {
  const old: Seen = { keys: [historyKey(a[0] as Channel), "one", "Матч ТВ|http://p.tv/live/gone/2.ts"], of: {} };
  it("is still found, and gets its playlist by the very stream", () => {
    expect(recentSeen(a, "1", old)).toHaveLength(2);
    const known = claim(old, a, "1", 2);
    expect(known.of).toEqual({ [old.keys[0] as string]: ["1"] });
    expect(names(recentSeen(b, "2", { ...known, keys: known.keys.slice(0, 1) }))).toEqual([]);
    expect(claim(known, a, "1", 2)).toBe(known);
  });
  it("with one playlist all that is found is its own", () => {
    expect(Object.keys(claim(old, a, "1", 1).of)).toHaveLength(3);
  });
  it("goes with the open playlist it is found in", () => {
    expect(forgetPlaylist(old, a, "1", "1", 1).keys).toEqual([]);
    expect(forgetPlaylist(old, a, "1", "2", 1).keys).toEqual(old.keys);
  });
});
