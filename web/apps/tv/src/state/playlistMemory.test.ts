import { setFlagsFromString } from "node:v8";
import { runInNewContext } from "node:vm";
import { guidesInHeader, parseM3U, type Channel } from "@skmate/core";
import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { testDocument, type TestNode } from "../testDom";
import { printOf, samePrint } from "./textPrint";

const answers = new Map<string, (text: string) => void>();
vi.mock("./fetchPlaylist", async (original) => ({
  ...(await original<typeof import("./fetchPlaylist")>()),
  fetchPlaylist: (url: string) => new Promise<string>((r) => { answers.set(url, r); }),
}));

setFlagsFromString("--expose-gc");
const gc = runInNewContext("gc") as () => void;
const MB = 1024 * 1024, HEAVY = 18 * MB;
// The engine keeps the string its last expression looked at, whole: any other expression lets it go.
const used = (): number => { /a/.exec("a"); gc(); const m = process.memoryUsage(); return (m.heapUsed + m.external) / MB; };
/** A few channels and megabytes of what is no channel: whoever holds one piece of it by a view holds all of it. */
const heavy = (): string => `#EXTM3U url-tvg="http://guide.example/a-long-enough-address.xml.gz"\n#${"x".repeat(HEAVY)}\n${[1, 2, 3].map((n) => `#EXTINF:-1 tvg-id="channel-number-${n}-of-the-list" tvg-logo="http://logo.example/logo-number-${n}.png" catchup="default" catchup-source="http://archive.example/?utc={utc}&n=${n}" group-title="The group of the news",The channel number ${n}\n#EXTVLCOPT:http-user-agent=An agent of some length ${n}\nhttp://stream.example/live/${n}/index.m3u8`).join("\n")}\n`;

describe("the text of a playlist", () => {
  it("is not held in memory by the channels read from it, nor by its guides", () => {
    const before = used();
    const read = (): { channels: Channel[]; guides: string[] } => { const text = heavy(); return { channels: parseM3U(text), guides: guidesInHeader(text) }; };
    const kept = read();
    expect(used() - before).toBeLessThan(6);
    expect(kept.guides).toEqual(["http://guide.example/a-long-enough-address.xml.gz"]);
    expect(kept.channels.map((c) => [c.name, c.group, c.tvgId])).toEqual([1, 2, 3].map((n) => [`The channel number ${n}`, "The group of the news", `channel-number-${n}-of-the-list`]));
    expect(kept.channels[1]).toMatchObject({ url: "http://stream.example/live/2/index.m3u8", logo: "http://logo.example/logo-number-2.png", catchupSource: "http://archive.example/?utc={utc}&n=2", headers: { "User-Agent": "An agent of some length 2" } });
  }, 30_000);

  it("is known again by its print", async () => {
    const text = "а".repeat(450_000), print = await printOf(text);
    expect(samePrint(print, "а".repeat(450_000))).toBe(true);
    expect(samePrint(print, `${text}б`)).toBe(false);
    expect(samePrint(print, `б${text.slice(1)}`)).toBe(false);
  });

  describe("on screen", () => {
    let root: TestNode;
    beforeEach(() => {
      const kept = new Map<string, string>();
      vi.stubGlobal("document", testDocument());
      vi.stubGlobal("window", globalThis);
      vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); }, key: (i: number) => [...kept.keys()][i] ?? null, get length() { return kept.size; } });
      root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
    });
    afterEach(() => { render(null, root as unknown as Element); vi.unstubAllGlobals(); });

    it("goes once its channels are in, and the same text again is still not read again", async () => {
      const { usePlaylists } = await import("./usePlaylists");
      const { saveStore } = await import("./playlists");
      saveStore({ list: [{ id: "1", name: "A", url: "http://a.example/a" }], activeId: "1" });
      let pl!: ReturnType<typeof usePlaylists>;
      const Probe = () => { pl = usePlaylists(0); return null; };
      render(h(Probe, null), root as unknown as Element);
      const until = (what: () => unknown) => vi.waitFor(() => { if (!what()) throw new Error("not yet"); }, { timeout: 10_000, interval: 50 });
      const answer = async () => { await until(() => answers.has("http://a.example/a")); const say = answers.get("http://a.example/a")!; answers.clear(); say(heavy()); };
      const light = () => vi.waitFor(() => { expect(used() - before).toBeLessThan(8); }, { timeout: 8000, interval: 100 });
      const before = used();
      await answer();
      await until(() => pl.loaded && pl.channels.length === 3 && pl.status.kind === "idle");
      await light();
      const channels = pl.channels;
      pl.refresh();
      await answer();
      await until(() => pl.status.kind === "idle");
      expect(pl.channels).toBe(channels);
      await light();
    }, 40_000);
  });
});
