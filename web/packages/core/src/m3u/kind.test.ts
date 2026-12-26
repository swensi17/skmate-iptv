import { describe, expect, it } from "vitest";
import { asKind, kindOf } from "./kind";
import { parseM3U } from "./parse";
import { m3uLibrary, parseEpisodeName } from "../vod";

const list = (...rows: Array<[string, string, string?]>) =>
  parseM3U("#EXTM3U\n" + rows.map(([name, group, extra], i) => `#EXTINF:-1 group-title="${group}"${extra ?? ""},${name}\nhttp://a/${i}.m3u8`).join("\n"));
const media = (l: ReturnType<typeof parseM3U>) => l.map((c) => c.media ?? "live");

describe("what a playlist holds (#5059, #5152, #5174)", () => {
  it("tells films and episodes given as streams by the group and the name", () => {
    const l = list(["Блиндаж (2024)", "Фильмы"], ["Друзья 1 сезон 5 серия", "Сериалы"], ["Friends S01E05", "Series"], ["Первый канал", "Эфирные"]);
    expect(media(asKind(l, "auto"))).toEqual(["movie", "series", "series", "live"]);
  });
  it("leaves channels of films among the channels", () => {
    const l = list(["Дом Кино HD", "Кино"], ["VF Сериалы", "Сериалы"], ["Кинозал (2024)", "Кинозалы", ' tvg-id="k1"'], ["ТВ 1000", "Фильмы", ' tvg-rec="7"'], ["Итоги (2024)", "Новости"]);
    expect(asKind(l, "auto")).toBe(l);
  });
  it("does as the viewer said, whatever the entries look like, and gives it back", () => {
    const l = list(["Первый", "ТВ"], ["Блиндаж (2024)", "Фильмы"]);
    expect(media(asKind(l, "movies"))).toEqual(["movie", "movie"]);
    expect(media(asKind(list(["Сигма", "Кино"], ["Друзья S01E02", "Кино"]), "movies"))).toEqual(["movie", "series"]);
    expect(media(asKind(asKind(l, "movies"), "live"))).toEqual(["live", "live"]);
    expect(m3uLibrary(asKind(l, "movies")).movies.map((m) => m.name)).toEqual(["Первый", "Блиндаж (2024)"]);
  });
  it("sorts each playlist of a joined list its own way", () => {
    const l = list(["А", "x"], ["Б", "x"]);
    expect(media(asKind(l, (c) => (c.name === "Б" ? "movies" : "auto")))).toEqual(["live", "movie"]);
  });
  it("numbers episodes named in Russian", () => {
    expect(parseEpisodeName("Друзья 2 сезон 5 серия")).toMatchObject({ show: "Друзья", season: 2, episode: 5 });
    expect(parseEpisodeName("Друзья. Сезон 2, серия 5")).toMatchObject({ show: "Друзья", season: 2, episode: 5 });
  });
  it("takes anything unknown for auto", () => { expect([kindOf(undefined), kindOf("x"), kindOf("movies")]).toEqual(["auto", "auto", "movies"]); });
});
