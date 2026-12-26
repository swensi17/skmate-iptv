import { describe, expect, it } from "vitest";
import { parseM3U } from "@skmate/core";
import { foldersOf } from "./folders";
import { vodSourceOf } from "./library";

describe("the groups of a playlist of films as folders (#5203)", () => {
  const list = parseM3U('#EXTM3U\n' + [["Сигма", "Новинки кино", ""], ["Рэй Ганн", "Новинки кино", "http://p/2.jpg"], ["Блиндаж", "Films_4k", "http://p/3.jpg"]]
    .map(([n, g, l], i) => `#EXTINF:-1 group-title="${g}" tvg-logo="${l}",${n}\nhttp://a/${i}.mp4`).join("\n"));
  it("everything first, then each group with its number and first picture", async () => {
    const s = vodSourceOf("http://a/l.m3u", list, false)!;
    expect(s.folders).toBe(true);
    const f = foldersOf(await s.movies(null), [...(await s.categories("movie")), { id: "x", name: "Пустая" }], "Все");
    expect(f.map((x) => [x.name, x.count, x.poster])).toEqual([["Все", 3, "http://p/2.jpg"], ["Новинки кино", 2, "http://p/2.jpg"], ["Films_4k", 1, "http://p/3.jpg"]]);
  });
  it("stays so for a children's profile, and an Xtream login keeps its posters first", () => {
    expect(vodSourceOf("http://a/l.m3u", list, true)!.folders).toBe(true);
    expect(vodSourceOf("http://a/get.php?username=u&password=p", list, false)!.folders).toBeUndefined();
  });
});
