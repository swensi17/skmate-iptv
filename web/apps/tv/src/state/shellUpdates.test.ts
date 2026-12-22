import { describe, expect, it } from "vitest";
import { fetchedShare, fetchShellRelease, parseShellManifest, shellBlocked, shellFileOf, shellUnblock, shellKept, shellSources, shellStateKey, waitForKept } from "./shellUpdates";

const signed = (m: object) => JSON.stringify({ payload: JSON.stringify(m), sig: "x" });
const store = (v: unknown) => ({ getItem: (k: string) => (k === shellStateKey(false) ? JSON.stringify(v) : null) });

describe("the TV package's updates, as the app sees them", () => {
  it("asks the shell's own sites, plain HTTP last for the full line and first for the old one", () => {
    expect(shellSources(false)[2]).toBe("http://skmate.uz/update.json");
    expect(shellSources(true)[0]).toBe("http://skmate.uz/update-old.json");
  });

  it("reads the release of its own line only", () => {
    expect(parseShellManifest(signed({ version: "2.8.2", build: 5 }), false)).toEqual({ version: "2.8.2", build: 5 });
    expect(parseShellManifest(signed({ version: "2.8.2", build: 5, line: "old" }), false)).toBeNull();
    expect(parseShellManifest(signed({ version: "2.8.2", build: 5, line: "old" }), true)).toEqual({ version: "2.8.2", build: 5 });
    expect(parseShellManifest("<html>", false)).toBeNull();
  });

  it("lets the viewer try a build again after the shell gave it up", () => {
    let v = JSON.stringify({ current: { build: 3 }, candidate: { build: 7 }, tries: 2, bad: [5] });
    const s = { getItem: () => v, setItem: (_k: string, x: string) => { v = x; } };
    expect([shellBlocked(5, s, false), shellBlocked(7, s, false), shellBlocked(9, s, false)]).toEqual([true, true, false]);
    shellUnblock(7, s, false);
    expect(JSON.parse(v)).toEqual({ current: { build: 3 }, candidate: null, tries: 0, bad: [5] });
    shellUnblock(5, s, false);
    expect(shellBlocked(5, s, false)).toBe(false);
  });

  it("knows the build the shell keeps", () => {
    expect(shellKept(store({ current: { build: 3 }, candidate: { build: 7 } }), false)).toBe(7);
    expect(shellKept(store(null), false)).toBe(0);
  });

  it("goes on to the next site when one does not answer", async () => {
    const seen: string[] = [];
    const open = (async (url: string) => {
      seen.push(url);
      if (url.startsWith("https://skmate.uz")) throw new TypeError("no network");
      return { ok: true, text: async () => signed({ version: "2.8.3", build: 9 }) };
    }) as unknown as typeof fetch;
    expect(await fetchShellRelease(false, open)).toEqual({ version: "2.8.3", build: 9 });
    expect(seen).toHaveLength(2);
  });

  it("waits until the shell keeps the build, and gives up in time", async () => {
    let v: unknown = null;
    const s = { getItem: () => JSON.stringify(v) };
    setTimeout(() => { v = { candidate: { build: 9 } }; }, 20);
    expect(await waitForKept(9, s, false, { maxMs: 1000, everyMs: 5, followed: false })).toBe(true);
    expect(await waitForKept(99, s, false, { maxMs: 30, everyMs: 5, followed: false })).toBe(false);
  });

  it("keeps waiting while the shell's files keep coming, and stops when they stop", async () => {
    const s = { getItem: () => "null" };
    let n = 0;
    const seen: number[] = [];
    const moving = setInterval(() => { n = Math.min(4, n + 1); }, 50);
    // Files coming in for 200 ms with a stall limit of 150 ms (wide enough for a busy computer's late timers): still waiting past the stall limit, then gives up.
    const t0 = Date.now();
    const ok = await waitForKept(99, s, false, { files: ["a", "b", "c", "d"], followed: true, stallMs: 150, maxMs: 4000, everyMs: 5, share: () => n / 4, progress: (x) => seen.push(x) });
    clearInterval(moving);
    expect(ok).toBe(false);
    expect(Date.now() - t0).toBeGreaterThanOrEqual(200);
    expect(seen[seen.length - 1]).toBe(1);
  });

  it("knows the shell's files by their site and name", () => {
    expect(shellFileOf("https://skmate.uz/assets/index-legacy-B.js")).toBe("index-legacy-B.js");
    expect(shellFileOf("https://swensi17.github.io/skmate-tv/assets/a.css?x=1")).toBe("a.css");
    expect(shellFileOf("https://skmate.uz/update.json?t=1")).toBeNull();
    expect(shellFileOf("http://epg.one/img/1.png")).toBeNull();
    expect(fetchedShare(["a.js", "b.js"], new Set(["a.js"]))).toBe(0.5);
    expect(fetchedShare(undefined, new Set(["a.js"]))).toBe(0);
  });
});
