import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { cinemaCard, cinemaCategories, cinemaItems, cinemaTitle, KEEP_MS, loadAnswers, lookupTitle, saveAnswers, type ShowAnswer } from "./cinema";

const ch = (name: string, group: string, extra: Partial<Channel> = {}): Channel => ({ id: name, name, group, url: `http://x/${encodeURIComponent(name)}`, ...extra } as Channel);

describe("cinema channels as films and series", () => {
  it("takes the brand and the quality marks off a name", () => {
    expect(cinemaTitle("VF Друзья HD")).toBe("Друзья");
    expect(cinemaTitle("StrahTV Универ ТВ")).toBe("Универ");
    expect(cinemaTitle("Триколор Сваты")).toBe("Сваты");
    expect(cinemaTitle("Kino AM")).toBe("Kino");
    expect(cinemaTitle("Блиндаж (2024)")).toBe("Блиндаж");
  });

  it("puts each channel under a genre, cartoons first, and keeps news and sport out", () => {
    const items = cinemaItems([
      ch("Liberty Мульт ENG 4K", "Кинозалы"), ch("MM Ужасы HD", "Кинозалы"), ch("MM USSR Комедия HD", "Кинозалы"),
      ch("Дом Кино", "Кино"), ch("Зал 12", "Кинозалы"), ch("Первый канал", "Эфирные"), ch("Матч ТВ", "Спорт"),
    ], () => undefined);
    expect(items.map((i) => `${i.kind}:${i.category}`)).toEqual([
      "movie:Мультфильмы", "movie:Ужасы и мистика", "movie:Советское кино", "movie:Киноканалы", "movie:Кинозалы",
    ]);
  });

  it("shows one channel from several sources once", () => {
    expect(cinemaItems([ch("Дом Кино", "Кино"), ch("Дом Кино HD", "Кино"), ch("Дом Кино", "Кино", { id: "b" } as Partial<Channel>)], () => undefined)).toHaveLength(1);
  });

  it("moves a hall to Series once TMDB knows its title as a show, with the show's poster", () => {
    const answer: ShowAnswer = { at: 1, type: "tv", poster: "/friends.jpg", year: 1994, plot: "…", name: "Друзья" };
    const [item] = cinemaItems([ch("VF Друзья", "Кинозалы", { logo: "http://x/logo.png" } as Partial<Channel>)], (t) => (t === "Друзья" ? answer : undefined));
    expect(item?.kind).toBe("series");
    expect(item?.category).toBe("Сериалы");
    const card = cinemaCard(item!, answer);
    expect(card.poster).toBe("https://image.tmdb.org/t/p/w342/friends.jpg");
    expect(card.logo).toBeUndefined();
    expect(card.year).toBe(1994);
    expect(card).toMatchObject({ name: "Друзья", channelName: "VF Друзья" });
    // Without an answer the logo stands in, shown whole.
    expect(cinemaCard(item!, undefined)).toMatchObject({ poster: "http://x/logo.png", logo: true, name: "VF Друзья" });
  });

  it("shows one show running on several halls once", () => {
    const answer: ShowAnswer = { at: 1, type: "tv", poster: "/s.jpg", year: 2008, plot: null, name: "Сваты" };
    expect(cinemaItems([ch("Триколор Сваты", "Кинозалы"), ch("VF Сваты", "Кинозалы")], (t) => (t === "Сваты" ? answer : undefined))).toHaveLength(1);
  });

  it("puts an animated show under the cartoon series", () => {
    const answer: ShowAnswer = { at: 1, type: "tv", poster: "/s.jpg", year: 2004, plot: null, name: "Смешарики", animation: true };
    const [item] = cinemaItems([ch("Триколор Смешарики", "Кинозалы")], (t) => (t === "Смешарики" ? answer : undefined));
    expect(item).toMatchObject({ kind: "series", category: "Мультсериалы" });
  });

  it("asks TMDB only about names of a show or a film in a round-the-clock hall", () => {
    const of = (name: string, group = "Кинозалы") => lookupTitle(cinemaItems([ch(name, group)], () => undefined)[0]!);
    expect(of("VF Друзья")).toBe("Друзья");
    expect(of("Блиндаж (2024)", "Кино")).toBe("Блиндаж");
    expect(of("Дом Кино", "Кино")).toBeNull(); // a TV film channel never runs one show
    expect(of("MM Ужасы HD")).toBeNull(); // a genre
    expect(of("BCU Zombie")).toBeNull(); // one English word is a genre hall
    expect(of("Кинохит")).toBeNull(); // a brand
    expect(of("Зал 12")).toBeNull();
  });

  it("lists own films and shows first, genres by size, plain channels and halls last", () => {
    const items = cinemaItems([
      ch("Кинозал 1", "Кинозалы"), ch("MM Ужасы", "Кинозалы"), ch("VF Ужасы 2", "Кинозалы"), ch("MM Комедия", "Кинозалы"), ch("Блиндаж (2024)", "Кино"),
    ], () => undefined);
    expect(cinemaCategories(items, "movie").map((c) => c.name)).toEqual(["Фильмы", "Ужасы и мистика", "Комедии", "Кинозалы"]);
  });

  it("keeps TMDB's answers for a month, misses too", () => {
    const mem = new Map<string, string>();
    const store = { getItem: (k: string) => mem.get(k) ?? null, setItem: (k: string, v: string) => { mem.set(k, v); } };
    const now = 1_000_000_000_000;
    saveAnswers(store, new Map([["друзья", { at: now, type: "tv", poster: "/f.jpg", year: 1994, plot: null, name: "Друзья" }], ["время", { at: now - KEEP_MS - 1, type: "tv", poster: null, year: null, plot: null, name: null }]]));
    const back = loadAnswers(store, now);
    expect(back.get("друзья")?.poster).toBe("/f.jpg");
    expect(back.has("время")).toBe(false); // older than a month: asked again
  });
});
