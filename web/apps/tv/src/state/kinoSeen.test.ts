import { beforeEach, describe, expect, it, vi } from "vitest";

const DAY = new Date(2026, 11, 30, 20, 0), NEXT = new Date(2026, 11, 31, 0, 5);
const store = new Map<string, string>();
const fresh = async () => { vi.resetModules(); return import("./kinoSeen"); };
beforeEach(() => {
  store.clear();
  vi.stubGlobal("localStorage", { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => { store.set(k, v); }, removeItem: (k: string) => { store.delete(k); } });
});

describe("what the ten most watched are counted by", () => {
  it("films and series of the hall alone, a series by its own id", async () => {
    const { hallId } = await fresh();
    expect(hallId({ id: "f:kino:m12", kino: { w: "mine" } })).toBe("m12");
    expect(hallId({ id: "f:kino:s7" })).toBe("s7");
    expect(hallId({ id: "f:kino:m12" }, true)).toBeNull(); // a trailer
    expect(hallId({ id: "f:kino:tube-abc", kino: { w: "tube" } })).toBeNull();
    expect(hallId({ id: "f:kino:tube-abc" })).toBeNull(); // kept from an earlier run
    expect(hallId({ id: "f:12@1", kino: {} })).toBeNull(); // the viewer's own playlist
    expect(hallId({ id: "55" })).toBeNull();
    expect(hallId(undefined)).toBeNull();
  });
  it("once a day after five minutes in all, over restarts too", async () => {
    let m = await fresh();
    const sent: string[] = [], send = (id: string) => { sent.push(id); };
    expect(m.creditSeen("m1", 200, 6000, DAY, send)).toBe(false);
    expect(m.creditSeen("m2", 200, 6000, DAY, send)).toBe(false);
    expect(m.creditSeen("m1", 100, 6000, DAY, send)).toBe(true);
    expect(m.creditSeen("m1", 900, 6000, DAY, send)).toBe(false);
    m = await fresh();
    expect(m.creditSeen("m1", 900, 6000, DAY, send)).toBe(false);
    expect(m.creditSeen("m1", 299, 6000, NEXT, send)).toBe(false);
    expect(m.creditSeen("m1", 1, 6000, NEXT, send)).toBe(true);
    expect(sent).toEqual(["m1", "m1"]);
    expect(JSON.parse(store.get("skmate.kinoSeen.v1")!)).toEqual({ day: "2026-12-31", ids: ["m1"] }); // yesterday's are gone
  });
  it("half of what is shorter than ten minutes", async () => {
    const { enough } = await fresh();
    expect([420, 599, 600, 7200, 0].map(enough)).toEqual([210, 299.5, 300, 300, 300]);
  });
  it("a pause and a wait for the stream are not watching", async () => {
    const { moved } = await fresh();
    expect(moved(5000, 100, 105)).toBe(5);
    expect(moved(5000, 100, 100)).toBe(0); // stands
    expect(moved(5000, 100, 102)).toBe(2); // waited three of the five
    expect(moved(5000, 100, 40)).toBe(0); // wound back
    expect(moved(5000, 100, 4000)).toBe(5); // wound on
    expect(moved(3_600_000, 100, 4000)).toBe(10); // the TV slept
  });
  it("neither a network nor a store that fails is seen", async () => {
    vi.stubGlobal("localStorage", { getItem: () => { throw new Error("no"); }, setItem: () => { throw new Error("full"); } });
    const { creditSeen } = await fresh();
    expect(creditSeen("m1", 300, 6000, DAY, () => { throw new Error("offline"); })).toBe(true);
    expect(creditSeen("m1", 300, 6000, DAY, () => { throw new Error("asked twice"); })).toBe(false);
  });
  it("tests ask nothing of the server", async () => {
    const Img = vi.fn();
    vi.stubGlobal("Image", Img);
    vi.useFakeTimers();
    const { creditSeen } = await fresh();
    creditSeen("m9", 300, 6000, DAY);
    vi.runAllTimers();
    vi.useRealTimers();
    expect(Img).not.toHaveBeenCalled();
  });
  it("is no part of a backup", async () => {
    const { readFileSync } = await import("node:fs");
    expect(readFileSync(new URL("./backup.ts", import.meta.url), "utf8")).toContain('"skmate.kinoSeen."');
  });
});
