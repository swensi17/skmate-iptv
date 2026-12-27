import { describe, expect, it } from "vitest";
import { GuideIndex, likeness } from "./match";
import { normalizeForEpg } from "./normalize";

describe("the index of a guide's names, built in slices", () => {
  const names = Array.from({ length: 200 }, (_, i) => ({ id: `ch${i}`, name: `Спорт Канал ${i}` }));
  it("offers the thread back every few names and finds what the index built at once finds", async () => {
    let pauses = 0;
    const sliced = await GuideIndex.build(names, () => { pauses++; });
    expect(pauses).toBeGreaterThanOrEqual(names.length / 30);
    const whole = new GuideIndex(names);
    for (const q of ["Спорт Канал 7 HD", "спорт-канал 199", "нет такого"]) expect(sliced.best(q)).toEqual(whole.best(q));
  });
});

describe("the list a guide is picked from by hand", () => {
  const others = ["Телекафе", "Телеканал Футбол", "Теледом", "Кинопоказ", "Кино ТВ", "НТВ", "Первый музыкальный", "Россия К", "А1", "Амедиа"];
  const top = (asked: string, names: string[]) => {
    const me = normalizeForEpg(asked);
    return names.map((n) => ({ n, s: likeness(me, normalizeForEpg(n)) })).sort((x, y) => y.s - x.s)[0]?.n;
  };
  it("has the channel itself on top, whatever the provider wrote around its name", () => {
    for (const [asked, own] of [
      ["RU: Россия 1 FHD", "Россия 1"], ["Рен ТВ +2", "РЕН ТВ HD"], ["Первый канал +4", "Первый канал"],
      ["Телеканал Звезда", "Звезда"], ["Кино | Мосфильм HD", "Мосфильм"], ["12. Пятница", "Пятница"],
    ] as const) expect(top(asked, [...others, own])).toBe(own);
  });
  it("does not take a piece of a word for the name", () => {
    expect(likeness("нтв", "тв")).toBeLessThan(0.8);
  });
});
