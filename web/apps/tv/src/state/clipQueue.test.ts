import { describe, expect, it, vi } from "vitest";
import type { Movie } from "@skmate/core";
vi.mock("./clipFacts", () => ({ clipName: () => "x", clipFacts: async () => ({ channel: "UC2" }) }));
import { clipItem, type KinoHall, type KinoItem, type KinoTube } from "./kino";
import { clipQueue } from "./clipQueue";

const clip = (n: number) => clipItem([`key${String(n).padStart(8, "0")}`, `Ролик ${n}`, 60, "2026-12"]);
const tube = (id: string, from: number, n: number, count = n): KinoTube => ({ id, name: id, count, items: Array.from({ length: n }, (_, i) => clip(from + i)) });
const hall = (...tubes: KinoTube[]) => async () => ({ films: [], studios: [], sets: [], tubes }) as KinoHall;
const names = (x: { prev: Movie | null; next: Movie | null }) => [x.prev?.name ?? null, x.next?.name ?? null];

describe("следующий ролик", () => {
  it("идёт по порядку списка, у краёв соседа нет", async () => {
    const h = hall(tube("UC1", 0, 3)), read = vi.fn(async () => undefined);
    expect(names(await clipQueue(clip(1) as Movie, h, read))).toEqual(["Ролик 0", "Ролик 2"]);
    expect(names(await clipQueue(clip(0) as Movie, h, read))).toEqual([null, "Ролик 1"]);
    expect(names(await clipQueue(clip(2) as Movie, h, read))).toEqual(["Ролик 1", null]);
    expect(read).not.toHaveBeenCalled();
  });
  it("дочитывает список в его конце, без сети остаётся с тем, что есть", async () => {
    const x = tube("UC1", 0, 2, 4);
    expect(names(await clipQueue(clip(1) as Movie, hall(x), async () => { throw new Error("нет сети"); }))).toEqual(["Ролик 0", null]);
    expect(names(await clipQueue(clip(1) as Movie, hall(x), async (t) => { t.items = tube("", 0, 4).items; }))).toEqual(["Ролик 0", "Ролик 2"]);
  });
  it("давно начатый ищет сначала в своём канале; у фильма очереди нет", async () => {
    const asked: string[] = [];
    const read = async (t: KinoTube) => { asked.push(t.id); if (t.id === "UC2") t.items = tube("", 50, 9).items; };
    expect(names(await clipQueue(clip(55) as Movie, hall(tube("UC1", 0, 2, 9), tube("UC2", 50, 2, 9)), read))).toEqual(["Ролик 54", "Ролик 56"]);
    expect(asked).toEqual(["UC2"]);
    expect(names(await clipQueue({ id: "m1", name: "Фильм", url: "a" } as unknown as KinoItem as Movie, hall(), read))).toEqual([null, null]);
  });
});
