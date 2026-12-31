import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { CALM_MS, forgetRutube, LATE_QUIET_MS, lookRutube, pictureOn, playersOf, READY_MS, rutubeHere, setRutubeHere, setTubeClosed, whenCalm } from "./rutube";
import { kinoHall, kinoSource, onHall, playsHere, remindRutube, rowsOf, tryRutube, type KinoFilm } from "./kino";

const DAY = 24 * 3_600_000, LG = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 Chrome/79.0.3945.79 Safari/537.36 WebAppManager", SAMSUNG = "Mozilla/5.0 (SMART-TV; LINUX; Tizen 6.0) AppleWebKit/537.36 Chrome/76.0.3809.146 TV Safari/537.36", PC = "Mozilla/5.0 (Windows NT 10.0) Chrome/140.0.0.0 Safari/537.36";
const RT = (n: number) => `https://rutube.ru/play/embed/${n.toString(16).padStart(32, "0")}`;
const film = (n: number, x: Partial<KinoFilm>): KinoFilm => ({ id: `f${n}`, k: "m", n: `Фильм ${n}`, y: 2010, g: ["драма"], c: ["US"], m: 90, r: 7, v: 100, p: "/a.jpg", b: "/b.jpg", d: "", s: "studios", o: ["big"], x: ["x-1"], ...x });
/** 0..19 только Rutube, 20..25 YouTube, 26 YouTube с копией на Rutube, 27 своя ссылка. */
const LIST = JSON.stringify({
  films: [...Array.from({ length: 20 }, (_, i) => film(i, { l: [`web:${RT(i)}`], g: ["комедия"], w: "mine" })), ...Array.from({ length: 6 }, (_, i) => film(20 + i, { yt: [`aaaaaaaaa${20 + i}`] })), film(26, { yt: ["aaaaaaaaa26"], rt: [`web:${RT(26)}`] }), film(27, { u: ["https://archive.org/a.mp4"], s: "world" })],
  since: 2000, top: Array.from({ length: 28 }, (_, i) => `f${i}`), studios: [["big", "Студия", "1", ""]], sets: [["x-1", "Подборка", "theme"]],
  tubes: [{ id: "UC1", n: "Канал", c: 2, v: [["bbbbbbbbbb1", "Ролик", 60, "2026-12"]] }, { id: "c-1", n: "Только Rutube", c: 0, f: ["f0", "f1"], v: [] }],
});
const get = () => kinoHall(async () => LIST), ids = async () => (await get()).films.map((x) => x.kino.id);

let frames: any[], hear: Array<(e: any) => void>, kept: Map<string, string>;
const tv = (ua: string) => vi.stubGlobal("navigator", { onLine: true, userAgent: ua });
const says = (f: any, type: string) => hear.slice().forEach((x) => x({ source: f.contentWindow, data: JSON.stringify({ type }) }));
beforeEach(() => {
  vi.useFakeTimers();
  kept = new Map(); frames = []; hear = [];
  vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); } });
  vi.stubGlobal("window", { addEventListener: (k: string, f: any) => { if (k === "message") hear.push(f); }, removeEventListener: (_: string, f: any) => { hear = hear.filter((x) => x !== f); }, focus: () => undefined });
  vi.stubGlobal("document", { activeElement: null, documentElement: { lang: "ru" }, body: { appendChild: (f: any) => { frames.push(f); } }, createElement: (): any => ({ style: {}, contentWindow: {}, setAttribute: () => undefined, remove(this: any) { this.gone = true; }, blur: () => undefined }) });
  tv(LG);
  forgetRutube();
});
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

describe("Rutube на телевизоре", () => {
  it("на LG и Samsung не плеер, на ПК как был", () => {
    setRutubeHere(false);
    for (const ua of [LG, SAMSUNG]) { tv(ua); expect(rutubeHere()).toBe(false); }
    tv(PC);
    expect(rutubeHere()).toBe(true);
    expect(playersOf(RT(1))).toEqual([RT(1)]);
  });
  it("фильмов только с Rutube нет в списке, топе, поиске и подборках, пустых рядов нет", async () => {
    const h = await get();
    expect(h.films.map((x) => x.kino.id)).toEqual(["f20", "f21", "f22", "f23", "f24", "f25", "f26", "f27"]);
    expect(h.top?.map((x) => x.kino.id)).toEqual(["f20", "f21", "f22", "f23", "f24", "f25", "f26", "f27"]);
    expect(h.tubes?.map((x) => [x.id, x.count, x.items.length])).toEqual([["UC1", 2, 1]]);
    expect((await kinoSource().movies(null)).length).toBe(8);
    expect(playersOf("aaaaaaaaa26")).toEqual(["aaaaaaaaa26"]);
    const rows = rowsOf(h.films, {}, h, new Date(2026, 5, 1));
    for (const r of rows) for (const it of "items" in r ? r.items : []) expect(playsHere(it)).toBe(true);
    expect(rows.every((r) => ("items" in r ? r.items : r.tiles).length > 0)).toBe(true);
    expect(rows.map((r) => r.id)).not.toContain("comedy");
    expect(rows.map((r) => r.id)).not.toContain("tube-c-1");
  });
  it("закрыт и YouTube: остаётся то, что играет само", async () => {
    setTubeClosed(true);
    expect(await ids()).toEqual(["f27"]);
    expect((await get()).tubes).toEqual([]);
    setRutubeHere(true);
    expect(await ids()).toHaveLength(22);
  });
  it("раз в сутки плеер открывается тайком: ответил, и фильмы показаны", async () => {
    expect(await ids()).toHaveLength(8);
    const told = vi.fn(), off = onHall(told), done = tryRutube();
    await vi.advanceTimersByTimeAsync(0);
    expect(frames.map((f) => f.src)).toEqual([RT(0)]);
    says(frames[0], "player:init");
    expect(rutubeHere()).toBe(false);
    says(frames[0], "player:ready");
    await done;
    expect([rutubeHere(), frames[0].gone, told.mock.calls.length, hear.length]).toEqual([true, true, 1, 0]);
    expect(await ids()).toHaveLength(28);
    (await get()).films.forEach(remindRutube);
    expect(playersOf("aaaaaaaaa26")).toEqual(["aaaaaaaaa26", RT(26)]);
    off();
    // В те же сутки больше не спрашивает, ответ переживает перезапуск.
    forgetRutube();
    expect(rutubeHere()).toBe(true);
    await lookRutube(async () => RT(1), async () => null);
    expect(frames).toHaveLength(1);
    // Через сутки замолчал: снова не показан.
    const later = lookRutube(async () => RT(1), async () => null, Date.now() + DAY + 1);
    await vi.advanceTimersByTimeAsync(READY_MS);
    await later;
    expect([frames.length, rutubeHere()]).toEqual([2, false]);
    expect(await ids()).toHaveLength(8);
  });
  it("нет сети: ничего не записано, спросит снова", async () => {
    for (let i = 1; i <= 2; i++) {
      const done = lookRutube(async () => RT(1), async () => { throw new Error("нет сети"); });
      await vi.advanceTimersByTimeAsync(READY_MS);
      await done;
      expect([frames.length, kept.has("skmate.rutubePlays.v1")]).toEqual([i, false]);
    }
  });
  it("на ПК не спрашивает", async () => {
    tv(PC);
    await lookRutube(async () => RT(1), async () => null);
    expect(frames).toHaveLength(0);
    expect(await ids()).toHaveLength(28);
  });
});

describe("проверка Rutube не мешает зрителю", () => {
  let on: Map<string, Set<(e: any) => void>>, videos: any[], frame: any, stop: () => void, playing: boolean, asked: string;
  const press = () => on.get("keydown")?.forEach((f) => f({}));
  const word = (f: any) => on.get("message")?.forEach((x) => x({ source: f.contentWindow, data: JSON.stringify({ type: "player:ready" }) }));
  beforeEach(() => {
    on = new Map(); videos = []; frame = null; playing = false;
    vi.stubGlobal("window", {
      addEventListener: (k: string, f: any) => { if (!on.has(k)) on.set(k, new Set()); on.get(k)!.add(f); },
      removeEventListener: (k: string, f: any) => { on.get(k)?.delete(f); }, focus: () => undefined,
    });
    Object.assign(document, { querySelector: () => frame, querySelectorAll: () => videos });
    asked = `0:${Date.now() - DAY}`; // yesterday: due, not late
    kept.set("skmate.rutubePlays.v1", asked);
    stop = whenCalm((calm) => lookRutube(async () => RT(1), async () => null, Date.now(), calm), () => playing || pictureOn());
  });
  afterEach(() => stop());
  const live = () => frames.filter((f) => !f.gone).length;

  it("ждёт минуту тишины, а не минуту после запуска", async () => {
    for (let i = 0; i < 12; i++) { press(); await vi.advanceTimersByTimeAsync(20_000); }
    expect(frames).toHaveLength(0);
    await vi.advanceTimersByTimeAsync(CALM_MS - 15_000);
    expect(frames).toHaveLength(1);
    word(frames[0]);
    await vi.advanceTimersByTimeAsync(0);
    expect([rutubeHere(), live()]).toEqual([true, 0]);
  });
  it("нажали во время проверки: плеер убран сразу, ничего не записано, спросит, когда станет тихо", async () => {
    await vi.advanceTimersByTimeAsync(CALM_MS + 15_000);
    expect(live()).toBe(1);
    press();
    expect(live()).toBe(0);
    await vi.advanceTimersByTimeAsync(0);
    expect(kept.get("skmate.rutubePlays.v1")).toBe(asked);
    await vi.advanceTimersByTimeAsync(30_000);
    expect(frames).toHaveLength(1);
    await vi.advanceTimersByTimeAsync(CALM_MS - 25_000);
    expect([frames.length, live()]).toEqual([2, 1]);
    word(frames[1]);
    await vi.advanceTimersByTimeAsync(0);
    expect(rutubeHere()).toBe(true);
  });
  it("во время эфира, фильма и маленького окна не спрашивает; начался показ, и плеер убран", async () => {
    playing = true;
    await vi.advanceTimersByTimeAsync(10 * CALM_MS);
    playing = false; videos = [{ paused: true, ended: false }, { paused: false, ended: false }];
    await vi.advanceTimersByTimeAsync(10 * CALM_MS);
    videos = []; frame = {};
    await vi.advanceTimersByTimeAsync(10 * CALM_MS);
    expect(frames).toHaveLength(0);
    frame = null; videos = [{ paused: true, ended: false }];
    await vi.advanceTimersByTimeAsync(15_000);
    expect(live()).toBe(1);
    playing = true;
    await vi.advanceTimersByTimeAsync(500);
    expect([live(), kept.get("skmate.rutubePlays.v1")]).toEqual([0, asked]);
  });
  it("двое суток без ответа: спросит сразу после закрытия плеера, нажатия не мешают, показ мешает", async () => {
    forgetRutube();
    kept.set("skmate.rutubePlays.v1", `0:${Date.now() - 2 * DAY}`);
    playing = true;
    for (let i = 0; i < 30; i++) { press(); await vi.advanceTimersByTimeAsync(20_000); }
    expect(frames).toHaveLength(0);
    playing = false; press();
    await vi.advanceTimersByTimeAsync(LATE_QUIET_MS + 5_000);
    expect(live()).toBe(1);
    press();
    expect(live()).toBe(1);
    playing = true;
    await vi.advanceTimersByTimeAsync(500);
    expect(live()).toBe(0);
    playing = false;
    for (let i = 0; i < 100; i++) { press(); await vi.advanceTimersByTimeAsync(20_000); }
    expect(frames).toHaveLength(1); // not oftener than once an hour
    for (let i = 0; i < 85; i++) { press(); await vi.advanceTimersByTimeAsync(20_000); if (live()) break; }
    expect(frames).toHaveLength(2);
    word(frames[1]);
    await vi.advanceTimersByTimeAsync(0);
    expect(rutubeHere()).toBe(true);
  });
});
