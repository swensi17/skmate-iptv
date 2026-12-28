import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Movie } from "@skmate/core";
import { isMarked, loadFilmMarks, markedOf, toggleFilmMark } from "./filmMarks";
import { loadProgress, saveProgress, setWatched } from "./progress";

const film = (id: string): Movie => ({ id, name: id, category: "", url: "" });
beforeEach(() => {
  const m = new Map<string, string>();
  vi.stubGlobal("localStorage", { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => void m.set(k, v), removeItem: (k: string) => void m.delete(k) });
});

describe("favourite films", () => {
  it("marks and unmarks, the last marked first, each playlist its own", () => {
    toggleFilmMark("p1", "movie", "a");
    let marks = toggleFilmMark("p1", "movie", "b");
    expect(markedOf([film("a"), film("b"), film("c")], marks, () => "p1", "movie").map((f) => f.id)).toEqual(["b", "a"]);
    expect(isMarked(marks, "p2", "movie", "a")).toBe(false);
    expect(isMarked(marks, "p1", "series", "a")).toBe(false);
    marks = toggleFilmMark("p1", "movie", "b");
    expect(marks).toEqual(loadFilmMarks());
    expect(marks.length).toBe(1);
  });
});

describe("watched by hand", () => {
  const meta = { at: 1, kind: "movie" as const, itemId: "a", name: "a", item: film("a") };
  it("stands at the end of the film, and taking it off forgets the place", () => {
    saveProgress("k", { ...meta, positionMs: 5, durationMs: 100 });
    setWatched("k", true, meta, 200);
    expect(loadProgress().k).toMatchObject({ positionMs: 100, durationMs: 100 });
    setWatched("k", false, meta, null);
    expect(loadProgress().k).toBeUndefined();
    setWatched("k", true, meta, 2);
    expect(loadProgress().k?.durationMs).toBe(120000);
  });
});
