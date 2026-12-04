import { describe, expect, it } from "vitest";
import { fetchShellRelease, parseShellManifest, shellKept, shellSources, shellStateKey, waitForKept } from "./shellUpdates";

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
    expect(await waitForKept(9, s, false, 1000, 5)).toBe(true);
    expect(await waitForKept(99, s, false, 30, 5)).toBe(false);
  });
});
