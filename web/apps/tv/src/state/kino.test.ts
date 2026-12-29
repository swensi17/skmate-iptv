import { describe, expect, it } from "vitest";
import { choices, clipOf, isPicked, kindOf, NO_PICK, partsOf, picked, rowsOf, toItem, type KinoFilm } from "./kino";

const film = (n: number, o: Partial<KinoFilm> = {}): KinoFilm => ({ id: `m${n}`, k: "m", n: `Фильм ${n}`, y: 1950 + n, g: ["комедия"], c: ["SU"], m: 90, r: 7, v: 100 - n, p: "/p.jpg", b: "/b.jpg", d: "", s: "Мосфильм", yt: [`key${n}`], ...o });

describe("the film hall", () => {
  it("a film in one part plays at once, one in two is opened by its parts", () => {
    const one = toItem(film(1)), two = toItem(film(2, { yt: ["a", "b"] }));
    expect(kindOf(one)).toBe("movie");
    expect(clipOf((one as { url: string }).url)).toBe("key1");
    expect(kindOf(two)).toBe("series");
    expect(two.film).toBe(true);
    expect(partsOf(two).map((e) => [e.episode, e.url])).toEqual([[1, "yt:a"], [2, "yt:b"]]);
  });
  it("filters go together, the order is applied last", () => {
    const all = [film(1), film(2, { g: ["драма"] }), film(12, { c: ["BY"] }), film(3, { k: "s" }), film(4, { g: ["комедия", "мультфильм"] })].map(toItem);
    expect(picked(all, { ...NO_PICK, genre: "комедия", type: "movies" }).map((x) => x.kino.id)).toEqual(["m1", "m12"]);
    expect(picked(all, { ...NO_PICK, decade: 1960 }).map((x) => x.kino.id)).toEqual(["m12"]);
    expect(picked(all, { ...NO_PICK, type: "toons" }).map((x) => x.kino.id)).toEqual(["m4"]);
    expect(picked(all, { ...NO_PICK, order: "new" })[0]?.kino.id).toBe("m12");
    expect(isPicked(NO_PICK)).toBe(false);
    expect(choices(all, (x) => x.kino.c, 2)).toEqual(["SU"]);
  });
  it("a film stands in one row; a short row is left out", () => {
    const all = Array.from({ length: 40 }, (_, i) => film(i, i > 30 ? { g: ["драма"] } : {})).concat(film(50, { g: ["военный"] })).map(toItem);
    const rows = rowsOf(all, { top: "Топ-10" });
    expect(rows[0]).toMatchObject({ name: "Топ-10", look: "top" });
    expect(rows[0]?.items).toHaveLength(10);
    expect(rows.some((r) => r.id === "war")).toBe(false);
    const rest = rows.flatMap((r) => r.items.map((x) => x.id));
    expect(new Set(rest).size).toBe(rest.length);
  });
});
