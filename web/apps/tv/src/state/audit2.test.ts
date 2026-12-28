import { afterEach, describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import type { GuideData } from "@skmate/epg";
import { applyLanguage } from "../i18n";
import { hoursLabel } from "../views/ChannelMenu";
import { withGuide } from "../views/EpgPanel";
import { present } from "../views/SportView";
import { keepArchivePlace, resumeMoment } from "./archiveResume";
import { sportOnChannels } from "./guideSport";

const H = 3_600_000;

describe("the sports board", () => {
  const now = Date.UTC(2026, 11, 22, 18);
  const board = (name: string, title: string, link?: string) => {
    const c = { id: "a", name, url: "u", group: "" } as Channel;
    const data = { of: () => [{ start: now - H, stop: now + H, title }], links: new Map(link ? [["a", link]] : []) } as unknown as GuideData;
    return sportOnChannels([c], data, now).map((x) => x.sport);
  };
  it("takes a Russian title and a bare fixture from a sports channel only", () => {
    expect(board("Первый", "Хоккей. СКА – ЦСКА")).toEqual([]);
    expect(board("Матч ТВ", "Хоккей. СКА – ЦСКА")).toHaveLength(1);
    expect(board("BBC One", "Kiel – Magdeburg")).toEqual([]);
    expect(board("Sky Sport", "Kiel – Magdeburg")).toEqual(["OTHER"]);
  });
  it("lets go of a sport or a country that is no longer on", () => {
    const chosen = new Set(["a", "b"]);
    expect(present(chosen, () => true)).toBe(chosen);
    expect(Array.from(present(chosen, (x) => x === "b"))).toEqual(["b"]);
  });
});

describe("the viewer's own guides", () => {
  const g = (n: string) => ({ id: `own:${n}`, url: n });
  it("keeps an edited guide in its place", () => {
    expect(withGuide([g("a"), g("b"), g("c")], "own:a", g("x")).map((x) => x.url)).toEqual(["x", "b", "c"]);
    expect(withGuide([g("a"), g("b")], null, g("c")).map((x) => x.url)).toEqual(["a", "b", "c"]);
    expect(withGuide([g("a"), g("b")], "own:b", g("a")).map((x) => x.url)).toEqual(["a"]);
    expect(withGuide([g("a")], "own:a", g("a"))).toHaveLength(1);
  });
});

it("keeps the archive place of a channel with a small numeric id when the record is full", () => {
  let text = "{}";
  const store = { getItem: () => text, setItem: (_: string, v: string) => { text = v; } };
  for (let i = 0; i < 200; i++) keepArchivePlace(String(1000 + i), 10 * H, store);
  keepArchivePlace("5", 10 * H, store);
  expect(resumeMoment("5", { start: 9 * H, stop: 11 * H }, store)).toBe(10 * H);
  expect(Object.keys(JSON.parse(text) as object)).toHaveLength(200);
});

describe("the guide shift", () => {
  afterEach(() => applyLanguage("ru"));
  it("names the hours in the app's language", () => {
    applyLanguage("ru"); expect(hoursLabel(180)).toBe("+3 ч"); expect([hoursLabel(3), hoursLabel(-30)]).toEqual(["+3 мин", "−30 мин"]);
    applyLanguage("en"); expect(hoursLabel(-120)).toBe("−2 h");
  });
});
