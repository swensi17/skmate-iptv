import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { forgetRutube, lookTube, PROBE_MS, rutubeStill, setTubeClosed, tubeClosed } from "./rutube";
import { kinoHall, kinoSource, onHall, playsHere, remindRutube, rowsOf, tubeAll, tubeHere, tubeMore, tubeWhole, type KinoFilm, type KinoRow, type KinoTube } from "./kino";
import { clipQueue } from "./clipQueue";
import { cameAs, knownWay, pictureWays } from "./tmdbVia";
import type { Movie } from "@skmate/core";
vi.mock("./clipFacts", () => ({ clipName: () => null, clipFacts: async () => null }));

const RT = (n: number) => `web:https://rutube.ru/play/embed/${n.toString(16).padStart(32, "0")}`, RP = (n: number) => `https://pic.rutubelist.ru/${n}.jpg`;
const key = (n: number) => `key${String(n).padStart(8, "0")}`;
const film = (n: number, x: Partial<KinoFilm> = {}): KinoFilm => ({ id: `f${n}`, k: "m", n: `Фильм ${n}`, y: 1970, g: ["драма"], c: ["SU"], m: 90, r: 6, v: 100, p: "/a.jpg", b: null, d: "", s: "studios", o: ["ru-x"], yt: [`f${key(n).slice(1)}`], ...x });
const clip = (n: number): [string, string, number, string] => [key(n), `Ролик ${n}`, 60, "2026-12"];
/** Фильмы 0..5 и 20..23 только YouTube, 6 с rt, 7 своя ссылка, 8 две части, на Rutube одна. Каналы: старые на Rutube, ни одного, один фильм автора. */
const LIST = JSON.stringify({
  films: [...[20, 21, 22, 23, 0, 1, 2, 3, 4, 5].map((n) => film(n, { g: ["комедия"] })), film(6, { rt: [RT(6)], rp: [RP(6)] }), film(7, { yt: undefined, u: ["https://archive.org/a.mp4"], s: "world" }), film(8, { yt: [key(81), key(82)], rt: ["", RT(82)], rp: ["", ""] })],
  studios: [["ru-x", "Студия", "1", "ru"]], sets: [],
  tubes: [
    { id: "UC1", n: "Старый", c: 130, v: [clip(1), clip(2)], rn: 30, rv: [clip(50), clip(52)], rvt: [RT(50), RT(52)], rvp: [RP(50), ""] },
    { id: "UC2", n: "Без Rutube", c: 9, v: [clip(200)] },
    { id: "c-0000aaaa", n: "С фильмом", c: 0, f: ["f0", "f6"], v: [] },
    { id: "c-0000bbbb", n: "Только YouTube", c: 0, f: ["f1"], v: [] },
  ],
});
const get = () => kinoHall(async () => LIST);

let shots: Array<{ src?: string; onload?: (() => void) | null; onerror?: (() => void) | null }>;
beforeEach(() => {
  const m = new Map<string, string>();
  vi.stubGlobal("localStorage", { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => m.set(k, v), removeItem: (k: string) => m.delete(k) });
  shots = [];
  vi.stubGlobal("Image", class { constructor() { shots.push(this); } });
  vi.stubGlobal("navigator", { onLine: true, userAgent: "" });
  vi.useFakeTimers();
  forgetRutube();
});
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

describe("открывается ли YouTube", () => {
  it("картинка пришла: открыт, прошлый ответ снят сразу", async () => {
    setTubeClosed(true);
    const net = vi.fn(async () => null), done = lookTube(net);
    expect(shots[0]?.src).toMatch(/^https:\/\/www\.youtube\.com\/favicon\.ico\?\d+$/);
    shots[0]?.onload?.();
    await done;
    expect(tubeClosed()).toBe(false);
    expect(net).not.toHaveBeenCalled();
  });
  it("закрыт только после двух проб подряд и при ответившем каталоге", async () => {
    const done = lookTube(async () => null);
    shots[0]?.onerror?.();
    await vi.advanceTimersByTimeAsync(0);
    expect(tubeClosed()).toBe(false);
    expect(shots).toHaveLength(2);
    await vi.advanceTimersByTimeAsync(PROBE_MS);
    await done;
    expect(tubeClosed()).toBe(true);
  });
  it("нет сети: остаётся прошлое, и спрашивается снова сразу", async () => {
    for (const was of [false, true]) {
      forgetRutube(); setTubeClosed(was); shots = [];
      const done = lookTube(async () => { throw new Error("нет сети"); });
      await vi.advanceTimersByTimeAsync(PROBE_MS * 2);
      await done;
      expect(tubeClosed()).toBe(was);
      void lookTube(async () => null);
      expect(shots).toHaveLength(3);
      await vi.advanceTimersByTimeAsync(PROBE_MS * 2);
    }
  });
  it("открыт: раз в десять минут, закрыт: раз в минуту", async () => {
    const at = Date.now(), look = async (ms: number, ok: boolean) => { const n = shots.length, d = lookTube(async () => null, at + ms); for (let i = n; i < shots.length; i++) { ok ? shots[i]?.onload?.() : shots[i]?.onerror?.(); await vi.advanceTimersByTimeAsync(0); } await d; return shots.length - n; };
    expect(await look(0, true)).toBe(1);
    expect(await look(9 * 60_000, true)).toBe(0);
    expect(await look(11 * 60_000, false)).toBe(2);
    expect(await look(11.5 * 60_000, true)).toBe(0);
    expect(await look(12.1 * 60_000, true)).toBe(1);
    expect(tubeClosed()).toBe(false);
  });
});

describe("медиатека, где YouTube закрыт", () => {
  it("открыт: видно всё, закрыт: только то, что играет, снова открыт: опять всё", async () => {
    expect((await get()).films).toHaveLength(13);
    expect((await get()).tubes?.map((x) => x.id)).toEqual(["UC1", "UC2", "c-0000aaaa", "c-0000bbbb"]);
    const heard = vi.fn(), off = onHall(heard);
    setTubeClosed(true);
    const shut = await get();
    expect(shut.films.map((x) => x.kino.id)).toEqual(["f6", "f7", "f8"]);
    expect(shut.tubes?.map((x) => [x.id, x.count, x.items.length, x.films?.length])).toEqual([["UC1", 30, 2, 0], ["c-0000aaaa", 0, 0, 1]]);
    expect(await get()).toBe(shut);
    expect((await kinoSource().movies(null)).length).toBe(2); // поиск и похожие берут отсюда же
    setTubeClosed(false);
    expect((await get()).films).toHaveLength(13);
    expect(heard).toHaveBeenCalledTimes(2);
    off();
  });
  it("закрыт: видны фильмы любых лет, открылся: граница года снова действует", async () => {
    const all = JSON.parse(LIST) as { films: KinoFilm[] };
    const old = [30, 31, 32, 33].map((n) => film(n, { y: 1965, rt: [RT(n)], rp: [""] })), young = film(34, { y: 2001 });
    const { kinoHall: hall } = await (vi.resetModules(), import("./kino")), shut = (await import("./rutube")).setTubeClosed;
    const own = () => hall(async () => JSON.stringify({ ...all, since: 1990, tubes: [], films: [...old, young], top: ["f30", "f31", "f32", "f34"] }));
    const ids = async () => (await own()).films.map((x) => x.kino.id);
    expect(await ids()).toEqual(["f34"]);
    shut(true);
    expect(await ids()).toEqual(["f30", "f31", "f32", "f33"]);
    shut(false);
    expect(await ids()).toEqual(["f34"]);
    expect((await own()).top?.map((x) => x.kino.id)).toEqual(["f30", "f31", "f32", "f34"]);
  });
  it("пустых рядов и плиток нет", async () => {
    const rows = async () => { const h = await get(); return rowsOf(h.films, {}, h, new Date(2026, 5, 1)).map((r) => r.id); };
    expect(await rows()).toEqual(expect.arrayContaining(["comedy", "tube-UC2", "tube-c-0000bbbb"]));
    setTubeClosed(true);
    const now = await rows();
    expect(now).toEqual(expect.arrayContaining(["tube-UC1", "tube-c-0000aaaa"]));
    for (const id of ["comedy", "tube-UC2", "tube-c-0000bbbb"]) expect(now).not.toContain(id);
    const h = await get(), row = rowsOf(h.films, {}, h, new Date(2026, 5, 1)).find((r) => r.id === "tube-UC1") as KinoRow;
    expect(row.items.map((x) => x.name)).toEqual(["Ролик 50", "Ролик 52"]);
  });
  it("канал целиком: с тем же отбором, следующий ролик тоже", async () => {
    setTubeClosed(true);
    const x = (await get()).tubes?.[0] as KinoTube, all = Array.from({ length: 130 }, (_, i) => clip(i)), rt = all.map((_, i) => (i >= 50 && i % 2 === 0 && i < 110 ? RT(i) : ""));
    const ask = vi.fn(async (_: string) => JSON.stringify({ c: 130, v: all, rt, rp: rt.map((r, i) => (r ? RP(i) : "")) }));
    expect(tubeWhole(x)).toBe(false);
    expect(await tubeMore(x, ask)).toBe(false);
    expect(ask.mock.calls[0]?.[0]).toMatch(/tube-UC1-all\.json$/);
    expect(tubeHere(x)).toHaveLength(30);
    expect(tubeWhole(x)).toBe(true);
    await tubeAll(x, ask);
    expect(ask).toHaveBeenCalledTimes(1);
    const next = await clipQueue(tubeHere(x)[3] as Movie, get, async () => undefined);
    expect([next.prev?.name, next.next?.name]).toEqual(["Ролик 54", "Ролик 58"]);
    setTubeClosed(false);
    expect(tubeHere((await get()).tubes?.[0] as KinoTube)).toHaveLength(130);
  });
  it("начатое не удаляется, а своё у зрителя видно всегда", async () => {
    const h = await get();
    setTubeClosed(true);
    expect(h.films.map(playsHere)).toEqual([...Array.from({ length: 10 }, () => false), true, true, true]);
    expect(playsHere({ id: "m1", name: "Свой", url: "http://a/1.mp4" })).toBe(true);
    // Начатое давно: каталог этого ролика ещё не называл, но в записи есть rt.
    forgetRutube(); setTubeClosed(true);
    expect(playsHere({ kino: film(6, { rt: [RT(6)] }) })).toBe(true);
  });
  it("картинка ролика: с Rutube, а нет её, обычная заглушка", async () => {
    (await get()).tubes?.[0]?.ru?.items.forEach(remindRutube);
    const url = (n: number) => `https://i.ytimg.com/vi/${key(n)}/hqdefault.jpg`;
    expect(rutubeStill(url(50))).toBe(RP(50));
    expect(rutubeStill(url(52))).toBeNull();
    expect(pictureWays(url(50))).toEqual([url(50), RP(50)]);
    setTubeClosed(true);
    expect(pictureWays(url(50))).toEqual([RP(50)]);
    expect(knownWay(url(50))).toBe(RP(50));
    // Нарисованная остаётся на месте, когда YouTube открылся.
    cameAs(url(50), RP(50));
    setTubeClosed(false);
    expect(knownWay(url(50))).toBe(RP(50));
    setTubeClosed(true);
    expect(pictureWays(url(52))).toEqual([url(52)]);
  });
});
