import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const HOME = "https://nutrokstore.xyz/skmate/tv/kino/", COPY = "https://skmate.uz/zal/kino/";
const LIST = '{"films":[{"id":"m1","n":"Фильм","y":2020,"g":[],"c":[],"p":"/a.jpg","yt":["abcdefghijk"]}]}';
const good = (text: string) => ({ ok: true, status: 200, text: () => Promise.resolve(text) });

describe("запасной адрес каталога", () => {
  let asked: string[] = [], answer: (url: string) => Promise<unknown>;
  const never = () => new Promise<never>(() => {});
  const start = async () => { vi.resetModules(); return { ways: await import("./kinoWays"), kino: await import("./kino") }; };
  beforeEach(() => {
    vi.useFakeTimers();
    const kept = new Map<string, string>();
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); } });
    asked = [];
    vi.stubGlobal("fetch", (u: string) => { asked.push(u); return answer(u); });
  });
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

  it("пока сервер отвечает, копию не спрашивают", async () => {
    const { ways } = await start();
    answer = () => Promise.resolve(good(LIST));
    expect(await ways.askHall("v1.json")).toBe(LIST);
    await vi.advanceTimersByTimeAsync(10_000);
    expect(asked).toEqual([`${HOME}v1.json`]);
  });

  it("молчит четыре секунды: спрошена и копия, дальше она первая и после перезапуска", async () => {
    const { ways } = await start();
    answer = (u) => (u.indexOf(HOME) === 0 ? never() : Promise.resolve(good(LIST)));
    const got = ways.askHall("v1.json");
    await vi.advanceTimersByTimeAsync(3_900);
    expect(asked).toEqual([`${HOME}v1.json`]);
    await vi.advanceTimersByTimeAsync(200);
    expect(await got).toBe(LIST);
    asked = [];
    const next = await start();
    expect(await next.ways.askHall("known.json")).toBe(LIST);
    expect(asked).toEqual([`${COPY}known.json`]);
  });

  it("отказ, чужая страница и обрубок: копия сразу", async () => {
    for (const bad of [() => Promise.reject(new TypeError("closed")), () => Promise.resolve(good("<html>Доступ закрыт</html>")), () => Promise.resolve(good(LIST.slice(0, 60))), () => Promise.resolve({ ok: false, status: 451 })]) {
      localStorage.removeItem("skmate.kino.way.v1");
      const { ways } = await start();
      answer = (u) => (u.indexOf(HOME) === 0 ? bad() : Promise.resolve(good(LIST)));
      expect(await ways.askHall("v1.json")).toBe(LIST);
    }
  });

  it("не ответил никто: ошибка, а не вечное ожидание", async () => {
    const { ways } = await start();
    answer = never;
    const got = ways.askHall("v1.json").then(() => "ok", () => "ошибка");
    await vi.advanceTimersByTimeAsync(61_000);
    expect(await got).toBe("ошибка");
  });

  it("чего в копии нет, у неё не просят", async () => {
    const { ways } = await start();
    answer = () => Promise.reject(new TypeError("closed"));
    await expect(ways.askHall("skip-yt-abcdefghijk.json")).rejects.toThrow();
    expect(asked).toEqual([`${HOME}skip-yt-abcdefghijk.json`]);
  });

  it("через сутки сервер спрашивают снова, никто этого не ждёт", async () => {
    let { ways } = await start();
    answer = (u) => (u.indexOf(HOME) === 0 ? Promise.reject(new TypeError("closed")) : Promise.resolve(good(LIST)));
    await ways.askHall("v1.json");
    expect(ways.hallWay()).toBe(1);
    ({ ways } = await start());
    vi.setSystemTime(Date.now() + 25 * 3_600_000);
    asked = [];
    answer = (u) => Promise.resolve(good(/version$/.test(u) ? '{"v": "b"}' : LIST));
    await ways.askHall("v1.json");
    expect(asked.sort()).toEqual([`${HOME}version`, `${COPY}v1.json`].sort());
    await vi.advanceTimersByTimeAsync(10);
    expect(ways.hallWay()).toBe(0);
  });

  it("сломанный ответ не заменяет сохранённый каталог", async () => {
    let { kino } = await start();
    answer = () => Promise.resolve(good(LIST));
    expect((await kino.kinoHall()).films).toHaveLength(1);
    ({ kino } = await start());
    answer = (u) => Promise.resolve(good(/version$/.test(u) ? '{"v":"new"}' : '{"films":[]}'));
    await expect(kino.kinoNews()).rejects.toThrow();
    expect((await kino.kinoHall()).films).toHaveLength(1);
    ({ kino } = await start());
    expect((await kino.kinoHall()).films).toHaveLength(1);
  });

  it("метка от сервера, а список уже от копии: ждём следующего вопроса", async () => {
    const { kino } = await start();
    answer = () => Promise.resolve(good(LIST));
    await kino.kinoHall();
    answer = (u) => (u === `${HOME}version` ? Promise.resolve(good('{"v":"b"}')) : u.indexOf(HOME) === 0 ? Promise.reject(new TypeError("closed")) : Promise.resolve(good(/version$/.test(u) ? '{"v":"a"}' : LIST)));
    expect(await kino.kinoNews()).toBeNull();
    expect((await kino.kinoNews())?.films).toHaveLength(1);
    expect(await kino.kinoNews()).toBeNull();
  });
});
