import { beforeEach, describe, expect, it, vi } from "vitest";
import type { KinoFilm, KinoRow } from "./kino";

const film = (n: number, o: Partial<KinoFilm> = {}): KinoFilm => ({ id: `m${n}`, k: "m", n: `Фильм ${n}`, y: 2000 + n, g: ["комедия"], c: ["SU"], m: 90, r: 5, v: 100 - n, p: "/p.jpg", b: "/b.jpg", d: "", s: "studios", yt: [`key${n}`], ...o });
const FILMS = [...Array.from({ length: 24 }, (_, i) => film(i)), film(90, { y: 1965 }), film(91, { k: "s", yt: ["a", "b"] })];
const hallOf = async (top?: string[]) => {
  vi.resetModules();
  vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => undefined, removeItem: () => undefined });
  const kino = await import("./kino");
  const hall = await kino.kinoHall(() => Promise.resolve(JSON.stringify({ since: 1980, films: FILMS, ...(top ? { top } : {}) })));
  return { kino, hall, rows: kino.rowsOf(hall.films, { top: "Топ-10" }, hall) as KinoRow[] };
};
const ids = (row: KinoRow | undefined) => row?.items.map((x) => x.kino.id);
beforeEach(() => { vi.unstubAllGlobals(); });

describe("the ten most watched, by the server", () => {
  const TOP = ["m90", "m7", "gone", "m91", "m3", "m20", "m7", "m1", "m2", "m4", "m5", "m6", "m8", "m9"];
  it("stand in the server's order, whatever their mark, kind and year; what is not in the list is passed over", async () => {
    const { rows } = await hallOf(TOP);
    expect(rows[0]).toMatchObject({ id: "top", name: "Топ-10", look: "top" });
    expect(ids(rows[0])).toEqual(["m90", "m7", "m91", "m3", "m20", "m1", "m2", "m4", "m5", "m6"]);
  });
  it("one older than the server's year is in this row alone, and opens as any other", async () => {
    const { kino, hall, rows } = await hallOf(TOP);
    expect(rows.slice(1).some((r) => (r.items ?? []).some((x) => x.kino.id === "m90"))).toBe(false);
    expect(hall.films.some((x) => x.kino.id === "m90")).toBe(false);
    expect((await kino.kinoSource().movies(null)).some((x) => x.id === "f:kino:m90")).toBe(false);
    expect((rows[0]!.items[0] as { url?: string }).url).toBe("yt:key90");
    expect(kino.partsOf(rows[0]!.items[2]!)).toHaveLength(2);
  });
  it("none of them stands in another row of films", async () => {
    const { rows } = await hallOf(TOP);
    const all = rows.flatMap((r) => (r.items ?? []).map((x) => x.id));
    expect(new Set(all).size).toBe(all.length);
  });
  it("the hidden are passed over and the next come up", async () => {
    const { kino, hall } = await hallOf(TOP);
    const top = hall.top!.filter((x) => ["m90", "m3"].indexOf(x.kino.id) < 0);
    expect(ids(kino.rowsOf(hall.films, {}, { ...hall, top })[0] as KinoRow)).toEqual(["m7", "m91", "m20", "m1", "m2", "m4", "m5", "m6", "m8", "m9"]);
  });
  it("without the field, or with fewer than four of them, the row is made as before", async () => {
    const many = Array.from({ length: 12 }, (_, i) => film(i, { r: 8, h: i }));
    for (const top of [undefined, ["m1", "m2", "m3", "gone"]]) {
      const { kino, hall } = await hallOf(top);
      const row = kino.rowsOf(many.map(kino.toItem), {}, hall)[0] as KinoRow;
      expect(ids(row)).toEqual(["m11", "m10", "m9", "m8", "m7", "m6", "m5", "m4", "m3", "m2"]);
    }
  });
  it("the author's order and name of the row stay his", async () => {
    const { kino, hall } = await hallOf(TOP);
    const rows = kino.rowsOf(hall.films, {}, { ...hall, order: ["comedy", "top"], hid: [], names: { top: "Смотрят" } }) as KinoRow[];
    expect(rows.map((r) => r.id).slice(0, 2)).toEqual(["comedy", "top"]);
    expect(rows[1]!.name).toBe("Смотрят");
    expect(kino.rowsOf(hall.films, {}, { ...hall, order: ["top"], hid: ["top"] }).some((r) => r.id === "top")).toBe(false);
  });
});
