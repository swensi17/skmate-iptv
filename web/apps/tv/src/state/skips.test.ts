import { describe, expect, it, vi } from "vitest";
import { mayGo, readMarks, skipAt, skipName } from "./skips";

const tube = readMarks('{"d":3165,"s":[[0,15.2,"ad"],[847.8,956,"ad"],[1663,1680,"intro"],[3052.7,3165.3,"ad"]]}');
const S = { metadataOn: false, tmdbKey: "", tmdbLanguage: "auto" } as never;

describe("the parts to leave", () => {
  it("are found by the place of the film", () => {
    expect(skipAt(tube, 0, 3165)).toMatchObject({ to: 15.2, kind: "ad", sure: true });
    expect(skipAt(tube, 500, 3165)).toBeNull();
    expect(skipAt(tube, 1663, 3166)).toMatchObject({ kind: "intro" });
    expect(skipAt(tube, 955, 3165)).toBeNull(); // a second left of it
  });
  it("are not taken from another cut of the video, nor before its length is known", () => {
    expect(skipAt(tube, 0, 3100)).toBeNull();
    expect(skipAt(tube, 0, 0)).toBeNull();
    expect(skipAt(tube, 0, Infinity)).toBeNull();
  });
  it("one that runs to the end waits for the viewer: it would close the film", () => {
    expect(skipAt(tube, 3060, 3165)).toMatchObject({ to: 3165, sure: false });
  });
  it("of an episode only get a button", () => {
    expect(skipAt(readMarks('{"d":0,"s":[[314.5,331.1,"intro"]]}'), 320, 2900)).toMatchObject({ kind: "intro", sure: false });
  });
  it("are those that the viewer chose", () => {
    expect([mayGo("auto", "ad"), mayGo("auto", "intro")]).toEqual([true, true]);
    expect([mayGo("ads", "ad"), mayGo("ads", "ask"), mayGo("ads", "intro"), mayGo("ads", "recap")]).toEqual([true, true, null, null]);
    expect([mayGo("intros", "ad"), mayGo("intros", "intro"), mayGo("intros", "recap")]).toEqual([null, true, true]);
    expect([mayGo("ask", "ad"), mayGo("off", "ad")]).toEqual([false, null]);
  });
  it("are asked for by a name the server knows", async () => {
    const show = { id: "f:kino:s1396", name: "x" } as never, film = { id: "f:kino:m278", name: "x", url: "u" } as never;
    expect(await skipName("yt:Wzqhn05SYxw", undefined, undefined, null, S)).toBe("yt-Wzqhn05SYxw");
    expect(await skipName("http://a/b.mp4", show, "series", { season: 1, episode: 2 }, S)).toBe("tv-1396-1-2");
    expect(await skipName("http://a/b.mp4", film, "movie", null, S)).toBe("movie-278");
    expect(await skipName("http://a/b.mp4", { id: "x", name: "x" } as never, "movie", null, S)).toBeNull();
  });
  it("are there for a film and an episode of the library on Rutube, by their number in TMDB", async () => {
    const at = "web:https://rutube.ru/play/embed/0123456789abcdef0123456789abcdef/", one = { season: 1, episode: 1 };
    const film = { id: "f:kino:m278", name: "x", url: at } as never, show = { id: "f:kino:t238680", name: "x" } as never;
    expect(await skipName(at, show, "series", one, S)).toBe("tv-238680-1-1");
    expect(await skipName(at, film, "movie", null, S)).toBe("movie-278");
    // As the server gives it: another cut, so a button and nothing by itself.
    expect(skipAt(readMarks('{"d":0,"s":[[0.0,168.0,"intro"]]}'), 0, 2700)).toMatchObject({ to: 168, kind: "intro", sure: false });
    expect(await skipName(at, { id: "f:kino:m278", name: "x", film: true } as never, "series", one, S)).toBeNull(); // in parts
  });
  it("are not looked for by name for what only sounds like a film: a channel's video, a programme added by hand", async () => {
    const asked = vi.fn(() => Promise.reject(new Error("closed")));
    vi.stubGlobal("fetch", asked);
    const on = { metadataOn: true, tmdbKey: "k", tmdbLanguage: "ru" } as never, at = "web:https://rutube.ru/play/embed/0123456789abcdef0123456789abcdef/";
    for (const id of ["f:kino:x12", "f:kino:tube-abc", "movie-1"]) expect(await skipName(at, { id, name: "Шрек", year: 2001, url: at } as never, "movie", null, on)).toBeNull();
    expect(asked).not.toHaveBeenCalled();
    vi.unstubAllGlobals();
  });
});
