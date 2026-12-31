import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { testDocument, type TestNode } from "../testDom";
import { ALL_PLAYLISTS } from "./playlists";
import { fetchPlaylist, hasChannels, looksLikeM3U } from "./fetchPlaylist";

const m3u = (...names: string[]) => `#EXTM3U\n${names.map((n) => `#EXTINF:-1 group-title="News",${n}\nhttp://x.example/${n}`).join("\n")}\n`;
const until = (what: () => unknown) => vi.waitFor(() => { if (!what()) throw new Error("not yet"); }, { timeout: 8000, interval: 10 });
/** A list whose line broke halfway. */
const torn = () => new Response(new ReadableStream<Uint8Array>({
  start(c) { c.enqueue(new TextEncoder().encode(m3u("n1").slice(0, 50))); setTimeout(() => c.error(new TypeError("network error")), 5); },
}));

describe("a list with no channel in it", () => {
  it("is told from one that has any", () => {
    for (const t of ["#EXTM3U\n", '#EXTM3U url-tvg="http://a/g.xml"\n\n#EXTGRP:News\n', "#EXTM3U\n#EXTINF:-1,No address\n", "#EXTM3U\nYour subscription is over\n"]) expect([t, looksLikeM3U(t), hasChannels(t)]).toEqual([t, true, false]);
    for (const t of [m3u("a"), m3u("a").replace(/\n/g, "\r"), `\uFEFF${m3u("a")}`, `#EXTM3U\n${"# a note\n".repeat(20_000)}${m3u("a")}`, m3u("a").trim()]) expect(hasChannels(t)).toBe(true);
  });
  it("is a failure of its own, not a playlist", async () => {
    await expect(fetchPlaylist("http://a/list", (async () => new Response("#EXTM3U\n")) as unknown as typeof fetch)).rejects.toMatchObject({ kind: "empty" });
  });
});

describe("what an update brings", () => {
  let root: TestNode;
  let answer: Record<string, () => Response>;
  let asked: string[];
  let kept: Map<string, string>;
  beforeEach(() => {
    vi.stubEnv("DEV", false);
    asked = [];
    answer = {};
    kept = new Map<string, string>();
    vi.stubGlobal("document", testDocument());
    vi.stubGlobal("window", globalThis);
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); }, key: (i: number) => [...kept.keys()][i] ?? null, get length() { return kept.size; } });
    vi.stubGlobal("fetch", vi.fn(async (u: string) => { asked.push(u); return (answer[u] as () => Response)(); }));
    root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
  });
  afterEach(() => { render(null, root as unknown as Element); vi.unstubAllGlobals(); vi.unstubAllEnvs(); });

  const open = async (list: Array<{ id: string; name: string; url: string }>, activeId: string) => {
    const { usePlaylists } = await import("./usePlaylists");
    const { saveStore } = await import("./playlists");
    saveStore({ list, activeId });
    const now = {} as { pl: ReturnType<typeof usePlaylists> };
    const Probe = () => { now.pl = usePlaylists(0); return null; };
    render(h(Probe, null), root as unknown as Element);
    return now;
  };
  const A = "http://a.example/a", B = "http://b.example/b";
  const names = (now: { pl: { channels: Array<{ name: string }> } }) => now.pl.channels.map((c) => c.name).join();

  const again = async (now: Awaited<ReturnType<typeof open>>, url: string) => { const n = asked.filter((u) => u === url).length; now.pl.refresh(); await until(() => asked.filter((u) => u === url).length > n && now.pl.status.kind !== "loading"); await new Promise((r) => setTimeout(r, 40)); };

  it("with no channel leaves the channels and their copy, and says so once", async () => {
    answer[A] = () => new Response(m3u("a1", "a2"));
    const now = await open([{ id: "1", name: "A", url: A }], "1");
    await until(() => names(now) === "a1,a2" && now.pl.status.kind === "idle");
    const copy = kept.get("skmate.cache.1");
    answer[A] = () => new Response("#EXTM3U\n");
    await again(now, A);
    expect([names(now), now.pl.status.kind, now.pl.cameEmpty, kept.get("skmate.cache.1")]).toEqual(["a1,a2", "idle", 1, copy]);
    answer[A] = () => new Response(m3u("a1", "a3"));
    await again(now, A);
    await until(() => names(now) === "a1,a3");
    expect(now.pl.cameEmpty).toBe(1);
  });

  it("torn halfway, a page in its place or a refusal leaves them too", async () => {
    answer[A] = () => new Response(m3u("a1", "a2"));
    const now = await open([{ id: "1", name: "A", url: A }], "1");
    await until(() => names(now) === "a1,a2" && now.pl.status.kind === "idle");
    for (const bad of [torn, () => new Response("<html><body>502</body></html>"), () => new Response("no", { status: 403 })]) {
      answer[A] = bad;
      await again(now, A);
      expect([names(now), kept.get("skmate.cache.1"), now.pl.cameEmpty]).toEqual(["a1,a2", m3u("a1", "a2"), 0]);
    }
  });

  it("of one playlist among all of them leaves that one's channels among the others", async () => {
    answer[A] = () => new Response(m3u("a1"));
    answer[B] = () => new Response(m3u("b1"));
    const now = await open([{ id: "1", name: "A", url: A }, { id: "2", name: "B", url: B }], ALL_PLAYLISTS);
    await until(() => names(now) === "a1,b1" && now.pl.status.kind === "idle");
    answer[A] = () => new Response("#EXTM3U\n");
    answer[B] = () => new Response(m3u("b1", "b2"));
    await again(now, B);
    await until(() => names(now) === "a1,b1,b2");
    expect([now.pl.cameEmpty, kept.get("skmate.cache.1")]).toEqual([1, m3u("a1")]);
  });

  it("the first time is an honest failure, also over an empty copy a version before kept", async () => {
    kept.set("skmate.cache.1", "#EXTM3U\n");
    answer[A] = () => new Response("#EXTM3U\n");
    const now = await open([{ id: "1", name: "A", url: A }], "1");
    await until(() => now.pl.status.kind === "error");
    expect([names(now), now.pl.cameEmpty]).toEqual(["", 0]);
  });
});
