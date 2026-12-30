import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { testDocument, type TestNode } from "../testDom";

const answers = new Map<string, (text: string) => void>();
vi.mock("./fetchPlaylist", async (original) => ({
  ...(await original<typeof import("./fetchPlaylist")>()),
  fetchPlaylist: (url: string) => new Promise<string>((r) => { answers.set(url, r); }),
}));

const m3u = (...names: string[]) => `#EXTM3U\n${names.map((n) => `#EXTINF:-1 group-title="News",${n}\nhttp://x.example/${n}`).join("\n")}\n`;
const until = (what: () => unknown) => vi.waitFor(() => { if (!what()) throw new Error("not yet"); }, { timeout: 8000, interval: 10 });

describe("another playlist chosen", () => {
  let root: TestNode;
  beforeEach(() => {
    answers.clear();
    const kept = new Map<string, string>();
    vi.stubGlobal("document", testDocument());
    vi.stubGlobal("window", globalThis);
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); }, key: (i: number) => [...kept.keys()][i] ?? null, get length() { return kept.size; } });
    root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
  });
  afterEach(() => { render(null, root as unknown as Element); vi.unstubAllGlobals(); });

  it("never shows the channels of the one before it, however long its link takes", async () => {
    const { usePlaylists } = await import("./usePlaylists");
    const { saveStore } = await import("./playlists");
    saveStore({ list: [{ id: "1", name: "A", url: "http://a.example/a" }, { id: "2", name: "B", url: "http://b.example/b" }], activeId: "1" });
    const seen: string[] = [];
    let pl!: ReturnType<typeof usePlaylists>;
    const Probe = () => { pl = usePlaylists(0); seen.push(`${pl.active?.id}:${pl.loaded}:${pl.channels.map((c) => c.name).join()}`); return null; };
    render(h(Probe, null), root as unknown as Element);
    const last = () => seen[seen.length - 1];
    await until(() => answers.has("http://a.example/a"));
    answers.get("http://a.example/a")?.(m3u("a1", "a2"));
    await until(() => last() === "1:true:a1,a2");
    pl.select("2");
    await until(() => answers.has("http://b.example/b"));
    expect(seen.filter((x) => x.startsWith("2:"))).not.toHaveLength(0);
    expect(seen.filter((x) => x.startsWith("2:") && x !== "2:false:")).toEqual([]);
    answers.get("http://b.example/b")?.(m3u("b1"));
    await until(() => last() === "2:true:b1");
    // Back: its kept copy, again nothing of the other one on the way.
    pl.select("1");
    await until(() => last() === "1:true:a1,a2");
    expect(seen.some((x) => /^1:.*b1|^2:.*a1/.test(x))).toBe(false);
  });

  it("one of films is read once and the channels open before it come back, none of its films among them (#5443)", async () => {
    const { usePlaylists } = await import("./usePlaylists");
    const { loadStore, saveStore } = await import("./playlists");
    saveStore({ list: [{ id: "1", name: "A", url: "http://a.example/a" }], activeId: "1" });
    let pl!: ReturnType<typeof usePlaylists>;
    const Probe = () => { pl = usePlaylists(0); return null; };
    render(h(Probe, null), root as unknown as Element);
    await until(() => answers.has("http://a.example/a"));
    answers.get("http://a.example/a")?.(m3u("a1", "a2"));
    await until(() => pl.loaded && pl.channels.length === 2);
    pl.add("http://f.example/f", "Films", "movies");
    await until(() => answers.has("http://f.example/f"));
    answers.get("http://f.example/f")?.(m3u("f1", "f2", "f3"));
    await until(() => pl.active?.id === "1" && pl.loaded);
    expect(pl.channels.map((c) => c.name)).toEqual(["a1", "a2"]);
    expect(pl.films.map((p) => p.name)).toEqual(["Films"]);
    expect(loadStore().activeId).toBe("1");
    // Taken back: it is a playlist of channels again.
    pl.update("2", "Films", "http://f.example/f", "auto");
    await until(() => pl.films.length === 0);
    expect(pl.lives).toHaveLength(2);
  });
});

describe("what is said about a link that failed", () => {
  it("names the certificate for an https link nobody answered, and only then (#6426)", async () => {
    const { errorKey } = await import("./usePlaylists");
    const { PlaylistError } = await import("./fetchPlaylist");
    expect(errorKey(new PlaylistError("network"), "https://tv.example/a.m3u")).toBe("playlistErrHttps");
    expect(errorKey(new PlaylistError("network"), "http://tv.example/a.m3u")).toBe("playlistErrNetwork");
    expect(errorKey(new PlaylistError("http", "http: 404"), "https://tv.example/a.m3u")).toBe("playlistErrHttp");
    expect(errorKey(new PlaylistError("timeout"), "https://tv.example/a.m3u")).toBe("playlistErrTimeout");
  });
});
