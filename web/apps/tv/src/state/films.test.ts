import { describe, expect, it, vi } from "vitest";
import { filmsSource, isFilmId, joinSources } from "./films";
import type { VodSource } from "./library";
import type { PlaylistEntry } from "./playlists";

const films: PlaylistEntry[] = [{ id: "2", name: "Медиатека", url: "http://f.example/2", kind: "movies" }, { id: "3", name: "Ещё", url: "http://f.example/3", kind: "movies" }];
const text = (...rows: Array<[string, string]>) => `#EXTM3U\n${rows.map(([n, g], i) => `#EXTINF:-1 group-title="${g}",${n}\nhttp://x.example/${i}.m3u8`).join("\n")}\n`;
const own: VodSource = {
  categories: async () => [{ id: "Кино", name: "Кино" }],
  movies: async () => [{ id: "7", name: "Свой", category: "Кино", url: "http://x.example/7" }],
  shows: async () => [], episodes: async () => [],
};

describe("playlists marked as films and series (#5443)", () => {
  const read = async (p: PlaylistEntry) => (p.id === "2" ? text(["Блиндаж", "Кино"], ["Друзья S01E02", "Комедии"], ["Друзья S01E01", "Комедии"]) : text(["Блиндаж", "Кино"]));

  it("gives their films and series, by their groups, read once and only when asked", async () => {
    const asked = vi.fn(read), found = vi.fn();
    const s = filmsSource(films, asked, found);
    expect(asked).not.toHaveBeenCalled();
    expect((await s.categories("movie")).map((c) => c.id)).toEqual(["Кино"]);
    expect((await s.movies(null)).map((m) => m.name)).toEqual(["Блиндаж", "Блиндаж"]);
    const [show] = await s.shows("Комедии");
    expect((await s.episodes(show!)).map((e) => e.episode)).toEqual([1, 2]);
    expect(asked).toHaveBeenCalledTimes(2);
    expect(found.mock.calls).toEqual([["2", { movies: true, series: true }], ["3", { movies: true, series: false }]]);
  });

  it("keeps the same film of two playlists apart, and all of them apart from the open playlist's", async () => {
    const ids = (await filmsSource(films, read).movies(null)).map((m) => m.id);
    expect(new Set(ids).size).toBe(2);
    expect(ids.every(isFilmId)).toBe(true);
    expect(isFilmId("7")).toBe(false);
  });

  it("stands beside the open playlist's own films, a shared category named once", async () => {
    const both = joinSources(own, filmsSource(films, read))!;
    expect((await both.categories("movie")).map((c) => c.id)).toEqual(["Кино"]);
    expect((await both.movies("Кино")).map((m) => m.name)).toEqual(["Свой", "Блиндаж", "Блиндаж"]);
  });

  it("leaves the others when one does not answer, and asks again after none did", async () => {
    let up = false;
    const s = filmsSource(films, async (p) => (up ? read(p) : null));
    await expect(s.movies(null)).rejects.toThrow();
    expect((await joinSources(own, s)!.movies(null)).map((m) => m.name)).toEqual(["Свой"]);
    up = true;
    expect(await s.movies(null)).toHaveLength(2);
    expect(await filmsSource(films, async (p) => (p.id === "2" ? null : read(p))).movies(null)).toHaveLength(1);
  });
});
