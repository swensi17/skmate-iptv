import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { fitBar, hasSport, isShown, savedFilled, saveFilled } from "./sections";

const ch = (name: string, group = ""): Channel => ({ id: name, name, group, url: "x" });
describe("empty sections (#5163)", () => {
  const none = { movies: false, series: false, sport: false };
  it("are not in the menu, the others always are", () => {
    expect(["live", "sport", "movies", "series", "guide", "search"].filter((s) => isShown(s, none, false))).toEqual(["live", "guide", "search"]);
    expect(["sport", "movies", "series"].filter((s) => isShown(s, { ...none, movies: true }, false))).toEqual(["movies"]);
  });
  it("are there for who asked for them", () => {
    expect(["sport", "movies", "series"].every((s) => isShown(s, none, true))).toBe(true);
  });
  it("sport is told by the channels and their groups", () => {
    expect(hasSport([ch("Первый", "Эфирные"), ch("Рен ТВ", "Эфирные")])).toBe(false);
    expect(hasSport([ch("Матч! ТВ", "Эфирные")])).toBe(true);
    expect(hasSport([ch("Канал 1", "Спорт")])).toBe(true);
  });
  it("the menu opens as it was, for the same playlist only", () => {
    let kept: string | null = null;
    const store = { getItem: () => kept, setItem: (_: string, v: string) => { kept = v; } };
    saveFilled("1", { ...none, sport: true }, store);
    expect(savedFilled("1", store)).toEqual({ ...none, sport: true });
    expect(savedFilled("2", store)).toBeNull();
  });
});

describe("a phone's bar", () => {
  const nav = (...ids: string[]) => ids.map((id) => [id] as const);
  it("keeps four places beside More, Sport leaves first", () => {
    const { bar, more } = fitBar(nav("live", "sport", "guide", "kino", "search"));
    expect(bar.map((x) => x[0])).toEqual(["live", "guide", "kino", "search"]);
    expect(more.map((x) => x[0])).toEqual(["sport"]);
    expect(fitBar(nav("live", "sport", "movies", "series", "guide", "kino", "search")).bar.map((x) => x[0])).toEqual(["live", "guide", "kino", "search"]);
  });
  it("leaves a bar that fits as it is", () => { expect(fitBar(nav("live", "guide", "kino", "search")).more).toEqual([]); });
});
