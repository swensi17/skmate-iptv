import { describe, expect, it } from "vitest";
import { ageMark, askedTitles, countryName, dollars, nameAndYear, parseFacts, pickResult } from "./filmFacts";
import { parseResults } from "./tmdb";

describe("the name of a film in a playlist as what TMDB is asked", () => {
  it("drops the year, the quality and the language mark, and splits two names", () => {
    expect(askedTitles("Дюна / Dune (2021) 4K")).toEqual({ titles: ["Дюна", "Dune"], year: 2021 });
    expect(askedTitles("RU | Брат 2 [2000] WEB-DL 1080p")).toEqual({ titles: ["Брат 2"], year: 2000 });
    expect(askedTitles("The Matrix 1999")).toEqual({ titles: ["The Matrix"], year: 1999 });
  });
  it("keeps a number that is the name", () => {
    expect(askedTitles("Blade Runner 2049").titles).toEqual(["Blade Runner 2049"]);
    expect(askedTitles("1917").titles).toEqual(["1917"]);
    expect(askedTitles("2012", 2009)).toEqual({ titles: ["2012"], year: 2009 });
  });
});

describe("which film is meant", () => {
  const found = parseResults("movie", { results: [
    { id: 1, title: "Дюна", original_title: "Dune", release_date: "1984-12-14", popularity: 90, poster_path: "/a.jpg" },
    { id: 2, title: "Дюна", original_title: "Dune", release_date: "2021-09-15", popularity: 50, poster_path: "/b.jpg" },
    { id: 3, title: "Дюна: Часть вторая", original_title: "Dune: Part Two", release_date: "2024-02-27", popularity: 99, poster_path: null },
  ] });
  it("goes by the year first, then by how known it is", () => {
    expect(pickResult("Дюна", 2021, found)?.id).toBe(2);
    expect(pickResult("Дюна", null, found)?.id).toBe(1);
    expect(pickResult("Дюна", 2024, found)?.id).toBe(3);
  });
  it("trusts the year where the names are of other letters", () => {
    const arabic = parseResults("movie", { results: [{ id: 9, title: "المصفوفة", original_title: "The Matrix", release_date: "1999-03-31", popularity: 9 }, { id: 8, title: "أخرى", original_title: "Other", release_date: "2003-01-01", popularity: 99 }] });
    expect(pickResult("Матрица", 1999, arabic)?.id).toBe(9);
    expect(pickResult("Матрица", null, arabic)).toBeNull();
    expect(pickResult("Matrix Zero", 1999, arabic)).toBeNull();
  });
  it("shows nothing rather than another film", () => {
    expect(pickResult("Дюна", 1999, found)).toBeNull();
    expect(pickResult("Дюна: Пророчество", null, found)).toBeNull();
  });
});

describe("the page's facts", () => {
  const body = {
    id: 5, title: "Фильм", tagline: "", overview: "О чём", release_date: "2026-12-16", status: "Released", runtime: 150, budget: 400000000, vote_average: 6.6,
    genres: [{ name: "Фантастика" }], production_countries: [{ iso_3166_1: "US", name: "United States of America" }], production_companies: [{ name: "Marvel Studios" }],
    keywords: { keywords: [{ name: "hero" }] }, backdrop_path: "/s.jpg", poster_path: null,
    release_dates: { results: [{ iso_3166_1: "US", release_dates: [{ certification: "" }, { certification: "PG-13" }] }] },
    credits: { cast: [{ name: "Актёр", profile_path: null }] },
  };
  it("reads a film", () => {
    const f = parseFacts("movie", body, "ru-RU");
    expect(f).toMatchObject({ year: 2026, state: "released", minutes: 150, budget: 400000000, age: "13+", tagline: null, genres: ["Фантастика"], makers: ["Marvel Studios"], tags: ["hero"], poster: null });
    expect(f?.cast).toEqual([{ id: null, name: "Актёр", photo: null }]);
  });
  it("reads a show, and what is missing stays out", () => {
    const f = parseFacts("tv", { id: 7, name: "Сериал", first_air_date: "", status: "Returning Series", episode_run_time: [], budget: 0, vote_average: 0, keywords: { results: [{ name: "x" }] }, content_ratings: { results: [{ iso_3166_1: "RU", rating: "18+" }] } }, "ru");
    expect(f).toMatchObject({ year: null, released: null, state: "returning", minutes: null, budget: null, rating: null, age: "18+", tags: ["x"], cast: [], countries: [] });
    expect(parseFacts("movie", { status_code: 34 }, "ru")).toBeNull();
    expect(parseFacts("movie", null, "ru")).toBeNull();
  });
  it("says ages, money and countries", () => {
    expect([ageMark("PG-13"), ageMark("TV-14"), ageMark("16"), ageMark("R"), ageMark(""), ageMark("Btl. (FSK)")]).toEqual(["13+", "14+", "16+", "R", null, null]);
    expect(dollars(1500000, "en")).toBe("$1,500,000");
    expect(countryName({ code: "", name: "Atlantis" }, "ru")).toBe("Atlantis");
  });
});

describe("the name under a poster", () => {
  it("leaves the year to the line below, once", () => {
    expect(nameAndYear("Интерстеллар (2014)", 2014)).toEqual({ name: "Интерстеллар", year: 2014 });
    expect(nameAndYear("Dune [2021] ")).toEqual({ name: "Dune", year: 2021 });
    expect(nameAndYear("Леон", 1994)).toEqual({ name: "Леон", year: 1994 });
    for (const n of ["1917", "Blade Runner 2049", "(2012)", "Мумия (HD)"]) expect(nameAndYear(n)).toEqual({ name: n, year: null });
  });
});

describe("the number a title of the library is listed under", () => {
  it("is taken from its id: t of a series, m of a film, none of a programme added by hand", async () => {
    const { numberOf } = await import("./filmFacts");
    const of = (id: string, type: "movie" | "tv") => numberOf({ id: `f:kino:${id}`, name: "x" } as never, type);
    expect([of("t238680", "tv"), of("s1396", "tv"), of("m278", "movie")]).toEqual([238680, 1396, 278]);
    expect([of("t238680", "movie"), of("m278", "tv"), of("x12", "movie"), of("tube-1", "tv")]).toEqual([null, null, null, null]);
  });
});
