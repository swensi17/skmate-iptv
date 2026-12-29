import { describe, expect, it, vi } from "vitest";
import { choices, clipOf, indexOf, isPicked, kindOf, kinoOff, NO_PICK, ownItem, partsOf, picked, rowsOf, setKinoOff, toItem, type KinoFilm, type KinoRow, type KinoTiles } from "./kino";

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
    const rows = rowsOf(all, { top: "Топ-10" }) as KinoRow[];
    expect(rows[0]).toMatchObject({ name: "Топ-10", look: "top" });
    expect(rows[0]?.items).toHaveLength(10);
    expect(rows.some((r) => r.id === "war")).toBe(false);
    const rest = rows.flatMap((r) => r.items.map((x) => x.id));
    expect(new Set(rest).size).toBe(rest.length);
  });
  it("studios and collections are tiles, New Year films come forward in the holidays only", () => {
    const all = Array.from({ length: 40 }, (_, i) => film(i, { o: i < 5 ? ["a"] : ["b", "c"], x: i > 30 ? ["k-new"] : [], b: `/b${i}.jpg` })).map(toItem);
    const hall = { studios: ["a", "b", "c", "d"].map((id) => ({ id, name: id, pic: "" })), sets: [{ id: "k-new", name: "Новогоднее", look: "theme" }] };
    const jan = rowsOf(all, {}, hall, new Date(2027, 0, 3)), may = rowsOf(all, {}, hall, new Date(2027, 4, 3));
    expect((jan.find((r) => r.id === "studios") as KinoTiles).tiles.map((x) => x.id)).toEqual(["b", "c", "a"]);
    expect(jan.some((r) => r.id === "holiday")).toBe(true);
    expect(may.some((r) => r.id === "holiday")).toBe(false);
    expect(picked(all, { ...NO_PICK, studio: "a" })).toHaveLength(5);
    expect(picked(all, { ...NO_PICK, set: "k-new" })).toHaveLength(9);
  });
  it("a film of the viewer's library gets what is known of it and keeps its own id and link", () => {
    const known = indexOf([["m", "Дюна", "Dune", 2021, ["фантастика"], ["US"], 7.8, 12000, "/d.jpg", "/db.jpg", ["warner"], ["s-1"]], ["m", "Дюна", "Dune", 1984, ["фантастика"], ["US"], 6.2, 3000, "/o.jpg", 0, [], []]]);
    const it1 = ownItem({ id: "f:x@p1", name: "Дюна (2021) 4K", category: "UHD", url: "http://h/1.mkv" }, known);
    expect(it1).toMatchObject({ id: "f:x@p1", name: "Дюна", url: "http://h/1.mkv", kino: { y: 2021, s: "p1", o: ["warner"], r: 7.8 } });
    expect(ownItem({ id: "f:y@p1", name: "Dune 1984", category: "", url: "u" }, known).kino.y).toBe(1984);
    expect(ownItem({ id: "f:z@p1", name: "Домашнее видео", category: "", url: "u" }, known).kino).toMatchObject({ g: [], v: 0, r: null });
  });
  it("a place switched off is remembered", () => {
    const kept = new Map<string, string>();
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); } });
    setKinoOff("world", true); setKinoOff("world", true);
    expect(kinoOff()).toEqual(["world"]);
    setKinoOff("world", false);
    expect(kinoOff()).toEqual([]);
    vi.unstubAllGlobals();
  });
});
