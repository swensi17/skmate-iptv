import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { clipItem, toItem, type KinoFilm } from "./kino";
import { forgetRutube, playersOf, rutubeOf, rutubeStill, setTubeClosed, tubeClosed, watchTube } from "./rutube";

const ID = "97251d193ac780c0138596f3aea972c0", ID2 = "14b14870cf637d5c479bee60f8a6c71b", RT = `https://rutube.ru/play/embed/${ID}`;
const film = (more: Partial<KinoFilm>): KinoFilm => ({ id: "m1", k: "m", n: "Афоня", y: 1975, g: [], c: [], m: 92, r: 8, v: 9, p: "/a.jpg", b: null, d: "", s: "studios", ...more });

describe("тот же ролик на Rutube", () => {
  let probe: { onload?: (() => void) | null; onerror?: (() => void) | null; src?: string } = {};
  beforeEach(() => {
    vi.useFakeTimers();
    const kept = new Map<string, string>();
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); } });
    vi.stubGlobal("Image", class { constructor() { probe = this as typeof probe; } });
    forgetRutube();
  });
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

  it("поле rt идёт в ногу с роликами, пустое и чужое не берётся", () => {
    toItem(film({ yt: ["aaaaaaaaaaa", "bbbbbbbbbbb"], rt: [`web:${RT}`, ""] }));
    expect(rutubeOf("aaaaaaaaaaa")).toBe(RT);
    expect(rutubeOf("bbbbbbbbbbb")).toBeNull();
    toItem(film({ yt: ["ccccccccccc"], rt: [`web:${RT}`, `web:${RT}`] }));
    toItem(film({ yt: ["ddddddddddd"], rt: ["web:https://rutube.ru.evil.tv/play/embed/1"] }));
    toItem(film({ l: ["yt:eeeeeeeeeee", "web:https://ok.ru/1"], rt: [`web:https://rutube.ru/play/embed/${ID2}`, ""] }));
    expect(["ccccccccccc", "ddddddddddd", "eeeeeeeeeee"].map(rutubeOf)).toEqual([null, null, `https://rutube.ru/play/embed/${ID2}`]);
  });

  it("ролик канала помнит свой адрес, и его кадр берётся с Rutube", () => {
    const it = clipItem(["fffffffffff", "Ролик", 60, "2026-12"], [], "", `web:${RT}`, "https://pic.rutubelist.ru/1.jpg");
    expect(it.kino.rt).toEqual([`web:${RT}`]);
    expect(rutubeStill("https://i.ytimg.com/vi/fffffffffff/hqdefault.jpg")).toBe("https://pic.rutubelist.ru/1.jpg");
    expect(rutubeStill("https://i.ytimg.com/vi/ggggggggggg/hqdefault.jpg")).toBeNull();
  });

  it("закрытость помнится сутки, и тогда Rutube первый", () => {
    toItem(film({ yt: ["aaaaaaaaaaa"], rt: [`web:${RT}`] }));
    expect(playersOf("aaaaaaaaaaa")).toEqual(["aaaaaaaaaaa", RT]);
    setTubeClosed(true);
    expect(playersOf("aaaaaaaaaaa")).toEqual([RT, "aaaaaaaaaaa"]);
    expect(playersOf("zzzzzzzzzzz")).toEqual(["zzzzzzzzzzz"]);
    expect(playersOf(RT)).toEqual([RT]);
    forgetRutube(); // перезапуск
    expect(tubeClosed()).toBe(true);
    expect(tubeClosed(Date.now() + 25 * 3_600_000)).toBe(false);
  });

  it("плеер молчит восемь секунд: закрыт", () => {
    const shut = vi.fn();
    watchTube(true, "https://y/f.ico", shut);
    vi.advanceTimersByTime(7_900);
    expect(shut).not.toHaveBeenCalled();
    vi.advanceTimersByTime(200);
    expect(shut).toHaveBeenCalledTimes(1);
    expect(tubeClosed()).toBe(true);
  });

  it("сам адрес не открылся: закрыт сразу", () => {
    const shut = vi.fn();
    watchTube(true, "https://y/f.ico", shut);
    expect(probe.src).toBeUndefined();
    vi.advanceTimersByTime(2_600);
    expect(probe.src).toBe("https://y/f.ico");
    probe.onerror?.();
    expect(shut).toHaveBeenCalledWith(true);
    vi.advanceTimersByTime(10_000);
    expect(shut).toHaveBeenCalledTimes(1);
  });

  it("любое слово плеера, и отказ самого ролика, закрытостью не считается", () => {
    const shut = vi.fn(), w = watchTube(true, "https://y/f.ico", shut);
    w.spoke();
    vi.advanceTimersByTime(30_000);
    expect(w.late()).toBe(false);
    expect(shut).not.toHaveBeenCalled();
    expect(tubeClosed()).toBe(false);
  });

  it("второго плеера нет: медленному телевизору всё время, если адрес открывается", () => {
    const shut = vi.fn(), w = watchTube(false, "https://y/f.ico", shut);
    vi.advanceTimersByTime(3_000);
    probe.onload?.();
    vi.advanceTimersByTime(10_000);
    expect(shut).not.toHaveBeenCalled();
    expect(w.late()).toBe(true);
    expect(shut).toHaveBeenCalledWith(true);
    const other = vi.fn();
    watchTube(false, "https://y/f.ico", other);
    vi.advanceTimersByTime(8_100);
    expect(other).toHaveBeenCalledWith(true);
  });

  it("пошёл фильм с YouTube: закрытость забыта, а без интернета не запоминается", () => {
    setTubeClosed(true);
    watchTube(false, "https://y/f.ico", () => undefined).played();
    expect(tubeClosed()).toBe(false);
    vi.stubGlobal("navigator", { onLine: false, userAgent: "" });
    const shut = vi.fn();
    watchTube(true, "https://y/f.ico", shut);
    vi.advanceTimersByTime(8_100);
    expect(shut).toHaveBeenCalledWith(false);
    expect(tubeClosed()).toBe(false);
  });
});
