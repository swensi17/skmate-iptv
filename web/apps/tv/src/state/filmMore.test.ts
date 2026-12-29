import { describe, expect, it, vi } from "vitest";
import type { Movie } from "@skmate/core";
import type { VodSource } from "./library";

const answers: Record<string, unknown> = {};
const asked: string[] = [];
vi.mock("./tmdbVia", () => ({
  askTmdb: (path: string) => { const p = path.split(/[?&]/)[0] as string; asked.push(p); return Promise.resolve({ ok: p in answers, json: () => Promise.resolve(answers[p]) }); },
  loadPicture: () => Promise.resolve(null), searchTmdb: () => Promise.resolve(null),
}));
const { creditsOf, filmsOfActor, inLibrary, moreOf, titleIndex } = await import("./filmMore");

const film = (id: string, name: string, more: Partial<Movie> = {}): Movie => ({ id, name, url: `http://x/${id}`, category: "c", ...more } as Movie);
const at = (title: string, year: number, more: object = {}) => ({ id: year, title, original_title: title, release_date: `${year}-01-01`, ...more });
const matrix = film("1", "Матрица (1999)"), list = [matrix, film("2", "Матрица: Перезагрузка (2003) 4K"), film("3", "Матрица Перезагрузка (2003)"), film("4", "Джон Уик", { year: 2014 }), film("5", "Дюна (1984)"), film("6", "Константин"), film("7", "Скорость (1994)")];
const source: VodSource = { categories: () => Promise.resolve([{ id: "c", name: "Боевики" }] as never), movies: () => Promise.resolve(list), shows: () => Promise.resolve([]), episodes: () => Promise.resolve([]) };
const s = { metadataOn: true, tmdbKey: "k", tmdbLanguage: "ru-RU" } as Parameters<typeof moreOf>[4];

describe("films under a film's page", () => {
  it("finds the library's own, once each, never the film itself or another of the same name", async () => {
    const index = await titleIndex(list);
    const known = creditsOf("movie", { cast: [at("Матрица", 1999, { media_type: "movie", vote_count: 9 }), at("Матрица: Перезагрузка", 2003, { media_type: "movie", vote_count: 8 }), at("Дюна", 2021, { media_type: "movie", vote_count: 7 }), at("Константин", 2005, { media_type: "movie", poster_path: "/k.jpg", vote_count: 1 }), at("Джон Уик", 2014, { media_type: "movie", vote_count: 5 }), { media_type: "tv", name: "Скорость", id: 1 }] });
    const got = inLibrary(known, index, matrix);
    expect(got.map((x) => x.id)).toEqual(["2", "4", "6"]);
    expect(got[2]!.poster).toMatch(/\/k\.jpg$/);
    expect(list[5]!.poster).toBeUndefined();
  });
  it("an actor's films; none in the library: an empty list", async () => {
    answers["person/5/combined_credits"] = { cast: [at("Скорость", 1994, { media_type: "movie" })] };
    answers["person/6/combined_credits"] = { cast: [at("Другой", 1994, { media_type: "movie" })] };
    expect((await filmsOfActor(5, matrix, "movie", source, s)).map((f) => f.item.id)).toEqual(["7"]);
    expect(await filmsOfActor(6, matrix, "movie", source, s)).toEqual([]);
  });
  it("the other parts by year, then films like it, then the category, no film twice", async () => {
    answers["movie/603"] = { belongs_to_collection: { id: 9 }, genres: [{ id: 28 }], recommendations: { results: [at("Матрица: Перезагрузка", 2003), at("Джон Уик", 2014)] } };
    answers["collection/9"] = { parts: [at("Матрица: Перезагрузка", 2003), at("Матрица", 1999)] };
    const rows = await moreOf(603, matrix, "movie", source, s);
    expect(rows.map((r) => [r.id, r.items.map((f) => f.item.id)])).toEqual([["parts", ["2"]], ["like", ["4"]], ["category", ["3", "5", "6", "7"]]]);
    expect(rows[2]!.name).toBe("Боевики");
  });
  it("without TMDB the category is there still, and nothing is asked", async () => {
    asked.length = 0;
    expect((await moreOf(null, matrix, "movie", source, { ...s, metadataOn: false })).map((r) => r.id)).toEqual(["category"]);
    expect(asked).toEqual([]);
  });
});
