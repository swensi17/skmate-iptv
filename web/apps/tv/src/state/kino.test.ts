import { describe, expect, it, vi } from "vitest";
import { choices, clipOf, FAVS, HERE, indexOf, isPicked, kindOf, kinoOff, NO_PICK, ownFilms, ownItem, partsOf, picked, rowsOf, setKinoOff, toItem, type KinoFilm, type KinoRow, type KinoTiles } from "./kino";

const film = (n: number, o: Partial<KinoFilm> = {}): KinoFilm => ({ id: `m${n}`, k: "m", n: `Фильм ${n}`, y: 1950 + n, g: ["комедия"], c: ["SU"], m: 90, r: 7, v: 100 - n, p: "/p.jpg", b: "/b.jpg", d: "", s: "Мосфильм", yt: [`key${n}`], ...o });

describe("the film hall", () => {
  it("a programme from a site opens in the site's player and keeps its own picture", () => {
    const it1 = toItem(film(7, { yt: undefined, l: ["web:https://rutube.ru/play/embed/1", "yt:abc"], k: "s", p: "https://pic.rutube.ru/1.jpg" }));
    expect(partsOf(it1).map((x) => clipOf(x.url))).toEqual(["https://rutube.ru/play/embed/1", "abc"]);
    expect(it1.poster).toBe("https://pic.rutube.ru/1.jpg");
    const mine = toItem(film(8, { w: "mine", v: 0, r: null })), row = rowsOf([mine, ...Array.from({ length: 30 }, (_, i) => toItem(film(i + 10)))], {}).find((x) => x.id === "added") as KinoRow;
    expect(row.items).toEqual([mine]);
  });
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
  it("collections stand by kind, the most looked for first, each in one row", () => {
    const made = (from: number, o: Partial<KinoFilm>) => [0, 1, 2, 3].map((i) => film(from + i, { p: `/${from + i}.jpg`, ...o }));
    const items = [
      ...made(1, { o: ["mosfilm"], h: 1 }), ...made(11, { o: ["ctb"], h: 50 }), ...made(21, { o: ["hbo"] }), ...made(31, { o: ["a24"] }),
      ...made(41, { x: ["s-1"], g: ["мультфильм"] }), ...made(51, { o: ["pixar"], g: ["мультфильм"] }), ...made(61, { k: "s", x: ["sh-adv"] }), ...made(71, { k: "s", x: ["sh-med"] }),
    ].map(toItem);
    const mark = (id: string, group = "") => ({ id, name: id, pic: "", group }), hall = { studios: [mark("mosfilm", "ru"), mark("ctb", "ru"), mark("hbo"), mark("a24"), mark("pixar", "kid")], sets: [{ id: "s-1", name: "Шрек", look: "set" }, { id: "sh-adv", name: "Приключения", look: "show" }, { id: "sh-med", name: "Про врачей", look: "show" }] };
    const of = (id: string) => (rowsOf(items, {}, hall, new Date(2026, 5, 1)).find((r) => r.id === id) as KinoTiles | undefined)?.tiles;
    expect(of("home")?.map((x) => x.id)).toEqual(["ctb", "mosfilm"]);
    expect(of("abroad")?.map((x) => x.id).sort()).toEqual(["a24", "hbo"]);
    expect(of("kidsets")?.map((x) => x.id).sort()).toEqual(["pixar", "s-1"]);
    expect(of("shows")?.map((x) => [x.n, x.shows, x.fan?.length])).toEqual([[4, 4, 3], [4, 4, 3]]);
    expect(of("parts")).toBeUndefined();
  });
  it("the open playlist's films stand by their category, those for adults only when asked for", async () => {
    vi.stubGlobal("fetch", () => Promise.reject(new Error("no net")));
    const movies = [1, 2, 3, 4, 5, 6, 7].map((n) => ({ id: `x${n}`, name: `Фильм ${n} (2020)`, category: "7", url: "u" })), shows = [{ id: "s1", name: "Шоу", category: "7" }];
    const adult = { id: "a1", name: "Ночь", category: "9", url: "u" };
    const all = await ownFilms({ folders: true, categories: async (k) => (k === "movie" ? [{ id: "7", name: "Кино UZ" }, { id: "9", name: "XXX" }] : [{ id: "7", name: "Сериалы UZ" }]), movies: async () => [...movies, adult], shows: async () => shows, episodes: async () => [] });
    vi.unstubAllGlobals();
    expect(all.map((x) => x.kino.s)).toEqual(all.map(() => HERE));
    expect(rowsOf(all, {}).map((r) => r.name)).toEqual(["Кино UZ"]);
    expect(picked(all, { ...NO_PICK, from: HERE }).length).toBe(8);
    expect(picked(all, { ...NO_PICK, cat: "Сериалы UZ" }).map((x) => x.id)).toEqual(["s1"]);
    expect(picked(all, { ...NO_PICK, cat: "XXX" }).map((x) => x.id)).toEqual(["a1"]);
    expect(picked(all, { ...NO_PICK, cat: FAVS }, (x) => x.id === "x2").map((x) => x.id)).toEqual(["x2"]);
  });

  it("a film added or taken out on the server is seen at the next question, and nothing is loaded without a change", async () => {
    vi.resetModules();
    const box = new Map<string, string>();
    vi.stubGlobal("localStorage", { getItem: (k: string) => box.get(k) ?? null, setItem: (k: string, v: string) => void box.set(k, v) });
    let films = [film(1), film(2)], v = "a", asked: string[] = [], down = false;
    const ask = async (url: string) => {
      asked.push(url.split("/").pop() as string);
      if (down) throw new Error("no network");
      return url.endsWith("version") ? JSON.stringify({ v }) : JSON.stringify({ films });
    };
    const first = await import("./kino");
    expect((await first.kinoHall(ask)).films).toHaveLength(2);
    expect((await first.kinoNews(ask))?.films).toHaveLength(2);
    asked = [];
    expect(await first.kinoNews(ask)).toBeNull();
    expect(asked).toEqual(["version"]);
    films = [film(2)]; v = "b";
    expect((await first.kinoNews(ask))?.films.map((x) => x.name)).toEqual(["Фильм 2"]);
    expect((await first.kinoFilms()).map((x) => x.name)).toEqual(["Фильм 2"]);
    down = true;
    await expect(first.kinoNews(ask)).rejects.toThrow();
    // The next start shows the kept list at once, without the network, and asks only for the mark after that.
    vi.resetModules();
    const second = await import("./kino");
    asked = [];
    expect((await second.kinoHall(ask)).films).toHaveLength(1);
    expect(asked).toEqual([]);
    down = false;
    expect(await second.kinoNews(ask)).toBeNull();
    expect(asked).toEqual(["version"]);
    vi.unstubAllGlobals();
  });
});

describe("каналы YouTube", () => {
  const memory = () => { const m = new Map<string, string>(); vi.stubGlobal("localStorage", { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); }, removeItem: (k: string) => { m.delete(k); } }); };
  const clip = (n: number) => [`key${String(n).padStart(8, "0")}`, `Ролик ${n}`, 60 * n, "2026-12"];
  const film = { id: "m1", k: "m", n: "Фильм", y: 2000, g: [], c: [], m: 90, r: null, v: 0, p: "/a.jpg", b: null, d: "", s: "studios", yt: ["abcdefghijk"] };
  const list = JSON.stringify({ films: [film], tubes: [{ id: "UC1", n: "Топлес", c: 130, v: Array.from({ length: 20 }, (_, i) => clip(i)) }] });
  it("первый канал стоит рядом широких карточек, без него каталог прежний", async () => {
    vi.resetModules();
    memory();
    const k = await import("./kino"), hall = await k.kinoHall(async () => list), rows = k.rowsOf(hall.films, {}, hall);
    const row = rows.find((r) => r.id === "tube-UC1") as import("./kino").KinoRow;
    expect([row.name, row.look, row.items.length, row.tube?.count]).toEqual(["Топлес", "wide", 20, 130]);
    expect(k.isClip(row.items[0] as object)).toBe(true);
    expect((row.items[0] as { url?: string }).url).toBe("yt:key00000000");
    expect(k.rowsOf(hall.films, {}, { studios: [], sets: [] }).some((r) => r.id.indexOf("tube-") === 0)).toBe(false);
  });
  it("страницы догружаются по одной, без повторов, и после обрыва просятся снова", async () => {
    vi.resetModules();
    memory();
    const k = await import("./kino"), x = (await k.kinoHall(async () => list)).tubes?.[0] as import("./kino").KinoTube, asked: string[] = [];
    const ask = async (url: string) => { asked.push(url.replace(/.*tube-/, "")); const n = Number(/-(\d+)\.json/.exec(url)?.[1]); return JSON.stringify({ c: 130, v: Array.from({ length: n === 2 ? 10 : 60 }, (_, i) => clip(n * 60 + i)) }); };
    await expect(k.tubeMore(x, async () => { throw new Error("нет сети"); })).rejects.toThrow();
    expect(k.tubeHere(x)).toHaveLength(20);
    expect(await Promise.all([k.tubeMore(x, ask), k.tubeMore(x, ask)])).toEqual([true, true]);
    expect(await k.tubeMore(x, ask)).toBe(true);
    expect(await k.tubeMore(x, ask)).toBe(false);
    expect(await k.tubeMore(x, ask)).toBe(false);
    expect(asked).toEqual(["UC1-0.json", "UC1-1.json", "UC1-2.json"]);
    expect(new Set(k.tubeHere(x).map((it) => it.id)).size).toBe(130);
  });
  it("категории стоят так, как их расставил автор", async () => {
    vi.resetModules();
    memory();
    const films = Array.from({ length: 30 }, (_, i) => ({ ...film, id: `m${i}`, n: `Фильм ${i}`, y: i === 0 ? 1927 : 2000 + (i % 20), g: [i % 2 ? "комедия" : "драма"], b: "/b.jpg", v: 100 - i, r: 5 }));
    const text = JSON.stringify({ since: 1990, films, tubes: [
      { id: "UC1", n: "Топлес", c: 2, v: [clip(1), clip(2)] },
      { id: "c-0000aaaa", n: "Вечер", c: 1, f: ["m0", "m1"], v: [[...clip(3), "юмор"]] },
      { id: "c-0000bbbb", n: "Только фильмы", c: 0, f: ["m3"], v: [] },
      { id: "comedy", n: "Смешное", c: 2, f: [], v: [clip(4), clip(5)] },
    ], rows: ["c-0000bbbb", "drama", "comedy", "c-0000aaaa", "UC1", "rest"], hid: ["rest"], names: { drama: "Драма" } });
    const k = await import("./kino"), hall = await k.kinoHall(async () => text), rows = k.rowsOf(hall.films, {}, hall) as Array<import("./kino").KinoRow>;
    expect(rows.map((r) => [r.id, r.name, r.look])).toEqual([["tube-c-0000bbbb", "Только фильмы", "poster"], ["drama", "Драма", "poster"], ["comedy", "comedy", "wide"], ["tube-c-0000aaaa", "Вечер", "wide"], ["tube-UC1", "Топлес", "wide"]]);
    const names = (id: string) => rows.find((r) => r.id === id)?.items.map((it) => it.name) ?? [];
    expect(names("tube-c-0000aaaa")).toEqual(["Фильм 0", "Фильм 1", "Ролик 3"]); // 1927: выбран автором, год не мешает
    expect(names("comedy").slice(0, 2)).toEqual(["Ролик 4", "Ролик 5"]);
    expect(names("comedy")).not.toContain("Фильм 1"); // уже стоит в своей категории
    const own = hall.tubes?.[1] as import("./kino").KinoTube;
    expect(own.items[0]?.kino.g).toEqual(["юмор"]);
    expect(k.shelfHere(own)).toHaveLength(3);
  });
  it("reads a channel whole for its end, and shows one video begun twice once", async () => {
    const k = await import("./kino");
    const x = { id: "UCall", name: "Канал", count: 3, items: [], genres: ["наука"] };
    await k.tubeAll(x, async () => JSON.stringify({ c: 3, v: [1, 2, 3].map((n) => [`keyall0000${n}`, `Ролик ${n}`, 60, "2026-12"]) }));
    expect(k.tubeHere(x).length).toBe(3);
    expect(k.tubeHere(x)[0]?.kino.g).toEqual(["наука"]);
    expect(await k.tubeMore(x, async () => { throw new Error("не спрашивается"); })).toBe(false);
    const one = { item: { url: "yt:a" }, n: 1 }, same = { item: { url: "yt:a" }, n: 2 }, show = { item: {}, n: 3 };
    expect(k.begunOnce([one, same, show, show]).map((r) => r.n)).toEqual([1, 3, 3]);
  });
  it("a server that never answers ends as a failure, and the next question is a new one", async () => {
    vi.resetModules();
    vi.useFakeTimers();
    vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => undefined });
    let n = 0;
    vi.stubGlobal("fetch", () => { n++; return new Promise(() => undefined); });
    const k = await import("./kino");
    const said = k.kinoHall().then(() => "here", () => "failed"), news = k.kinoNews().then(() => "here", () => "failed");
    await vi.advanceTimersByTimeAsync(21_000);
    expect(await said).toBe("failed");
    await vi.advanceTimersByTimeAsync(21_000);
    expect(await news).toBe("failed");
    const before = n;
    void k.kinoNews().catch(() => undefined);
    await vi.advanceTimersByTimeAsync(1);
    expect(n).toBe(before + 1);
    await vi.advanceTimersByTimeAsync(60_000);
    vi.useRealTimers(); vi.unstubAllGlobals();
  });
});

describe("the still of a large card", () => {
  it("is 780 wide on a TV, the larger one only on a finer screen", async () => {
    const { bigStill } = await import("./kino");
    expect([1280, 1920, 2560, 3840].map(bigStill)).toEqual(["w780", "w780", "w1280", "w1280"]);
  });
});
