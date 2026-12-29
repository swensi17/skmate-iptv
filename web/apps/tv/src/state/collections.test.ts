import { describe, expect, it } from "vitest";
import type { Movie } from "@skmate/core";
import { collectionsOf, filmsOf, matched, type Catalog, type Known } from "./collections";
import { pickResult } from "./filmFacts";

const film = (name: string, more: Partial<Movie> = {}): Movie => ({ id: name, name, category: "c", url: "http://h/1.mp4", ...more });
const known = (name: string, year: number, more: Partial<Known> = {}): Known => ({ names: [name], year, genres: [], mark: 0, poster: null, ...more });
const words = { now: "Сейчас", fresh: "Новинки", best: "Лучшее", added: "Добавлены" };
const now = new Date(2026, 11, 29).getTime();
const many = (n: number, f: (i: number) => Movie) => Array.from({ length: n }, (_, i) => f(i));

describe("matched", () => {
  const catalog: Catalog = { at: 0, genres: {}, films: [known("дюна часть вторая", 2024), known("елки", 2010), known("маска", 1994), known("маска", 1985)] };
  it("knows a film without its colon, with its quality, a year apart", async () => {
    const a = film("Дюна: Часть вторая (2024) 4K"), b = film("Ёлки (2011)"), c = film("Ёлки (2014)");
    const m = await matched([a, b, c], catalog);
    expect([m.get(a)?.year, m.get(b)?.year, m.get(c)]).toEqual([2024, 2010, undefined]);
  });
  it("takes no film by its name alone when there are two of it", async () => {
    const a = film("Маска"), b = film("Маска (1994)");
    const m = await matched([a, b], catalog);
    expect([m.get(a), m.get(b)?.year]).toEqual([undefined, 1994]);
  });
});

describe("collectionsOf", () => {
  it("makes rows of the playlist's own years, marks and dates without TMDB", () => {
    const items = [...many(10, (i) => film(`Новый ${i} (2026)`)), ...many(10, (i) => film(`Старый ${i} (1990)`, { rating: 8 + i / 10 })), ...many(10, (i) => film(`Свежий ${i} (2001)`, { addedAt: now - i * 3_600_000 }))];
    const rows = collectionsOf(items, new Map(), {}, words, now);
    expect(rows.map((r) => r.id)).toEqual(["new", "added", "best"]);
    expect(rows[2]!.items[0]!.name).toBe("Старый 9 (1990)");
  });
  it("one film in three qualities stands once, a short row is not shown, a small playlist has none", () => {
    const items = [...many(9, (i) => film(`Кино ${i % 3} (2026) ${["4K", "HD", "FHD"][Math.floor(i / 3)]}`)), ...many(20, (i) => film(`Иное ${i} (1990)`))];
    expect(collectionsOf(items, new Map(), {}, words, now)).toEqual([]);
    expect(collectionsOf(many(20, (i) => film(`Новый ${i} (2026)`)), new Map(), {}, words, now)).toEqual([]);
  });
  it("genres by how many films they have, at most twenty in a row", () => {
    const items = many(40, (i) => film(`Ф ${i} (2000)`)), map = new Map(items.map((x, i) => [x, known(`ф ${i}`, 2000, { genres: i < 30 ? [35] : [18], mark: 5 })] as const));
    const rows = collectionsOf(items, map, { 35: "комедия", 18: "драма" }, words, now);
    expect(rows.map((r) => [r.name, r.items.length])).toEqual([["Комедия", 20], ["Драма", 10]]);
  });
});

it("filmsOf believes no mark of a handful of viewers", () => {
  const got = filmsOf("movie", { results: [{ id: 1, title: "А", original_title: "A", release_date: "2020-01-01", vote_average: 9.9, vote_count: 3, genre_ids: [1] }, { id: 2, title: "Б", adult: true }] });
  expect(got).toEqual([{ names: ["а", "a"], year: 2020, genres: [1], mark: 0, poster: null }]);
});

it("the film's page finds a name without its colon", () => {
  const r = { id: 5, type: "movie" as const, title: "Дюна: Часть третья", original: "Dune: Part Three", year: 2026, overview: null, poster: null, popularity: 1, animation: false };
  expect(pickResult("Дюна часть третья", 2026, [r])?.id).toBe(5);
});
