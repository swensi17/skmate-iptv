import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { favKey } from "../state/favorites";
import { keepPlayList, startupList } from "./LiveView";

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
  it("forgets an older list after a channel opened from a search", () => {
    keepPlayList(all[1]!, [all[1]!, all[2]!], all, favs, []);
    keepPlayList(all[1]!, [all[1]!], all, favs, []);
    expect(startupList(all[1]!, all, favs, [])).toBe(all);
  });
});
