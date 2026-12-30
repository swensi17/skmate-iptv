import { describe, expect, it, vi } from "vitest";
import { around, clipFacts, clipName, viewsText } from "./clipFacts";
import { clipItem, toItem } from "./kino";

const RU = { viewsM: "{n} млн просмотров", viewsK: "{n} тыс. просмотров", views: "Просмотров: {n}" };
const video = (n: number) => clipItem([`key0000000${n}`, `Ролик ${n}`, 600, "2026-12"]);

describe("страница ролика", () => {
  it("сайт спрашивается о ролике канала и о добавленном автором, о фильме нет", () => {
    expect(clipName(video(1))).toBe("tube-key00000001");
    const own = { id: "x382f76e631", k: "m" as const, n: "Выпуск", y: 2026, g: [], c: [], m: null, r: null, v: 0, p: "https://a/b.jpg", b: null, d: "", s: "studios", w: "mine", yt: ["key00000001"] };
    expect(clipName(toItem(own))).toBe("x382f76e631");
    expect(clipName(toItem({ ...own, id: "m20870" }))).toBeNull();
    expect(clipName({ id: "1", name: "Дюна", url: "http://a", category: "" } as never)).toBeNull();
  });
  it("ответ хранится, а молчание сайта спрашивается снова", async () => {
    const ask = vi.fn().mockRejectedValueOnce(new Error("HTTP 404")).mockResolvedValue('{"d":"О чём","a":"2026-12-29","v":5,"by":"Канал","c":"UC1"}');
    expect(await clipFacts("tube-a", ask)).toBeNull();
    expect(await clipFacts("tube-a", ask)).toMatchObject({ text: "О чём", at: "2026-12-29", by: "Канал", seconds: 0 });
    await clipFacts("tube-a", ask);
    expect(ask).toHaveBeenCalledTimes(2);
  });
  it("под роликом стоят другие ролики канала, без него самого", () => {
    const all = [1, 2, 3, 4].map(video);
    expect(around(all, all[1]!.id).map((x) => x.name)).toEqual(["Ролик 3", "Ролик 4", "Ролик 1"]);
    expect(around(all, "нет").length).toBe(4);
  });
  it("просмотры словами", () => {
    expect([1218840, 34714000, 63355, 5400, 7, 0].map((n) => viewsText(n, RU, ","))).toEqual(["1,2 млн просмотров", "34 млн просмотров", "63 тыс. просмотров", "5,4 тыс. просмотров", "Просмотров: 7", ""]);
  });
});
