import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const TMDB = "https://image.tmdb.org/t/p/w185/aaaaaaaa1.jpg";
const OURS = "https://nutrokstore.xyz/skmate/tmdb/w185/aaaaaaaa1.jpg";
const COPY = "https://skmate.uz/zal/p/w342/aaaaaaaa1.jpg";
const shop = () => ({ ok: true, status: 200, headers: { get: () => "text/html" } });
const json = (status: number, body: unknown = { results: [] }) => ({ ok: status < 300, status, headers: { get: () => "application/json" }, json: () => Promise.resolve(body) });

describe("the way to TMDB", () => {
  let asked: string[] = [];
  const pictures = (ok: (u: string) => boolean) => {
    asked = [];
    vi.stubGlobal("Image", class {
      onload = () => {}; onerror = () => {};
      set src(u: string) { asked.push(u); setTimeout(() => (ok(u) ? this.onload() : this.onerror()), 0); }
    });
  };
  beforeEach(() => {
    vi.resetModules();
    const kept = new Map<string, string>();
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); } });
  });
  afterEach(() => vi.unstubAllGlobals());

  it("goes straight while TMDB answers and never asks the server", async () => {
    const { loadPoster } = await import("./tmdb");
    pictures(() => true);
    expect(await loadPoster(TMDB, 1000)).toBe(TMDB);
    expect(asked).toEqual([TMDB]);
  });

  it("takes a closed picture from the server, the next ones at once, and tries straight again in a day", async () => {
    const { loadPoster } = await import("./tmdb");
    pictures((u) => u.indexOf("nutrokstore") > 0);
    expect(await loadPoster(TMDB, 1000)).toBe(OURS);
    expect(asked).toEqual([TMDB, OURS]);
    await loadPoster(TMDB.replace("aaaaaaaa1", "aaaaaaaa2"), 2000);
    expect(asked.length).toBe(3);
    await loadPoster(TMDB.replace("aaaaaaaa1", "aaaaaaaa3"), 1000 + 25 * 3_600_000);
    expect(asked[3]).toBe(TMDB.replace("aaaaaaaa1", "aaaaaaaa3"));
  });

  it("goes straight again when the server is silent, and says it is closed only when both are", async () => {
    const { checkPosters, loadPoster } = await import("./tmdb");
    const { postersClosed, viaServer } = await import("./tmdbVia");
    pictures((u) => u.indexOf("nutrokstore") > 0);
    await loadPoster(TMDB, 1000);
    expect(viaServer("pictures", 1000)).toBe(true);
    pictures((u) => u.indexOf("tmdb.org") > 0);
    const next = TMDB.replace("aaaaaaaa1", "aaaaaaaa4");
    expect(await loadPoster(next, 2000)).toBe(next);
    expect(viaServer("pictures", 2000)).toBe(false);
    expect(postersClosed()).toBe(false);
    vi.stubGlobal("fetch", () => Promise.resolve(json(401)));
    pictures(() => false);
    await checkPosters();
    expect(postersClosed()).toBe(true);
    pictures(() => true);
    await checkPosters();
    expect(postersClosed()).toBe(false);
    vi.stubGlobal("fetch", () => Promise.reject(new TypeError("closed"))); // the pictures come, the search does not
    await checkPosters();
    expect(postersClosed()).toBe(true);
  });

  it("knows the server's sizes, and leaves other pictures alone", async () => {
    const { pictureWays, serverPicture } = await import("./tmdbVia");
    expect(serverPicture("https://image.tmdb.org/t/p/w600_and_h900_bestv2/aaaaaaaa1.jpg")).toBe("https://nutrokstore.xyz/skmate/tmdb/w500/aaaaaaaa1.jpg");
    expect(serverPicture("http://provider.tv/image.tmdb.org/t/p/w185/aaaaaaaa1.jpg")).toBe(null);
    expect(pictureWays("http://provider.tv/logo.png")).toEqual(["http://provider.tv/logo.png"]);
    expect(pictureWays(OURS)).toEqual([TMDB, OURS, COPY]);
  });

  it("takes the library's pictures from skmate.uz where the server is closed too, the next ones at once", async () => {
    const { loadPicture, pictureWays } = await import("./tmdbVia");
    pictures((u) => u.indexOf("skmate.uz") > 0);
    expect(await loadPicture(TMDB, 1000)).toBe(COPY);
    expect(asked).toEqual([TMDB, OURS, COPY]);
    expect(pictureWays(TMDB, 2000)).toEqual([COPY, TMDB, OURS]);
    expect(pictureWays(TMDB, 1000 + 25 * 3_600_000)[0]).toBe(TMDB);
    pictures((u) => u.indexOf("nutrokstore") > 0); // not in the copy: the others are asked, and the one that has it is remembered
    const other = TMDB.replace("aaaaaaaa1", "aaaaaaaa5");
    expect(await loadPicture(other, 3000)).toBe(OURS.replace("aaaaaaaa1", "aaaaaaaa5"));
    expect(pictureWays(TMDB, 4000)[0]).toBe(OURS);
  });

  it("remembers the ways of the last hundreds of pictures: a full list lets the oldest go, not all of them", async () => {
    const { knownWay, loadPicture } = await import("./tmdbVia");
    pictures(() => true);
    const one = (n: number) => TMDB.replace("aaaaaaaa1", `picture${String(n).padStart(4, "0")}`);
    for (let i = 0; i <= 600; i++) await loadPicture(one(i), 1000);
    expect([0, 1, 300, 600].map((n) => knownWay(one(n)))).toEqual([undefined, one(1), one(300), one(600)]);
  });

  it("a studio's mark has a copy there as well, any other picture of the server has none", async () => {
    const { knownWay, loadPicture, pictureWays } = await import("./tmdbVia");
    const mark = "https://nutrokstore.xyz/skmate/tv/logo/kn-mosfilm.png", copy = "https://skmate.uz/zal/logo/kn-mosfilm.png";
    expect(pictureWays(mark)).toEqual([mark, copy]);
    expect(pictureWays("https://nutrokstore.xyz/skmate/tv/logo/ab12.png")).toHaveLength(1);
    pictures((u) => u === copy);
    expect(knownWay(mark)).toBeUndefined();
    expect(await loadPicture(mark, 1000)).toBe(copy);
    expect(knownWay(mark)).toBe(copy);
    expect(pictureWays(mark, 2000)[0]).toBe(copy);
    expect(pictureWays(TMDB, 2000)[0]).toBe(TMDB); // TMDB is another matter
  });

  it("a picture already on the page goes from address to address, each once", async () => {
    const { otherWay } = await import("./tmdbVia");
    const attrs = new Map<string, string>(), img = { src: TMDB, getAttribute: (k: string) => attrs.get(k) ?? null, setAttribute: (k: string, v: string) => { attrs.set(k, v); } } as unknown as HTMLImageElement;
    const been = [img.src];
    while (otherWay(img)) been.push(img.src);
    expect(been).toEqual([TMDB, OURS, COPY]);
    img.src = TMDB.replace("aaaaaaaa1", "aaaaaaaa6");
    expect(otherWay(img)).toBe(true);
    expect(img.src).toBe(OURS.replace("aaaaaaaa1", "aaaaaaaa6"));
  });

  it("searches through the server where the search is closed, and never takes the shop's page for an answer", async () => {
    const { searchTmdb, viaServer } = await import("./tmdbVia");
    const calls: string[] = [];
    let ours = shop() as unknown;
    vi.stubGlobal("fetch", (u: string) => { calls.push(u); return u.indexOf("nutrokstore") > 0 ? Promise.resolve(ours) : Promise.reject(new TypeError("closed")); });
    expect(await searchTmdb("movie?query=x")).toBe(null);
    expect(viaServer("search")).toBe(false);
    ours = json(200);
    expect((await searchTmdb("movie?query=x"))?.status).toBe(200);
    calls.length = 0;
    await searchTmdb("movie?query=y");
    expect(calls).toEqual(["https://nutrokstore.xyz/skmate/tmdb/3/search/movie?query=y"]);
    vi.stubGlobal("fetch", () => Promise.resolve(json(401)));
    expect((await searchTmdb("movie?query=z"))?.status).toBe(401); // a wrong key is TMDB's own word
  });

  it("asks the server when a provider answers with its own page instead of TMDB", async () => {
    const { searchTmdb } = await import("./tmdbVia");
    vi.stubGlobal("fetch", (u: string) => Promise.resolve(u.indexOf("nutrokstore") > 0 ? json(200, { results: [1] }) : shop()));
    expect(await (await searchTmdb("movie?query=x"))?.json()).toEqual({ results: [1] });
  });

  it("writes in the journal where a poster stopped", async () => {
    const { lookupArt, posterLine } = await import("./tmdb");
    const { entriesNow } = await import("./journal");
    vi.stubGlobal("fetch", () => Promise.reject(new TypeError("closed")));
    expect(await lookupArt("Х/ф «Брат 2»", { metadataOn: true, tmdbKey: "k", tmdbLanguage: "ru", programmePosters: true })).toBe(undefined);
    expect(entriesNow().map((e) => e.text)).toContain("search: no answer, straight nor through skmate");
    expect(posterLine()).toContain("asked 1, found 0");
  });

  // A closed address mostly says nothing at all: neither an answer nor an error (#4939).
  describe("where TMDB only hangs", () => {
    const never = new Promise<never>(() => {});
    beforeEach(() => { vi.useFakeTimers(); });
    afterEach(() => { vi.useRealTimers(); });

    it("a picture comes from the server a second later, the next ones at once", async () => {
      const { loadPicture, viaServer } = await import("./tmdbVia");
      asked = [];
      vi.stubGlobal("Image", class {
        onload: (() => void) | null = null; onerror: (() => void) | null = null;
        set src(u: string) { if (!u) return; asked.push(u); if (u.indexOf("nutrokstore") > 0) setTimeout(() => this.onload?.(), 300); }
      });
      let at = 0;
      const t0 = Date.now();
      const first = loadPicture(TMDB).then((w) => { at = Date.now() - t0; return w; });
      await vi.advanceTimersByTimeAsync(1_600);
      expect(await first).toBe(OURS);
      expect(at).toBeLessThanOrEqual(1_500);
      await vi.advanceTimersByTimeAsync(3_000);
      expect(viaServer("pictures")).toBe(true);
      asked = [];
      void loadPicture(TMDB.replace("aaaaaaaa1", "aaaaaaaa9"));
      await vi.advanceTimersByTimeAsync(400);
      expect(asked).toEqual([OURS.replace("aaaaaaaa1", "aaaaaaaa9")]);
    });

    it("the search too, and a merely slow TMDB is not taken for closed", async () => {
      const { searchTmdb, viaServer } = await import("./tmdbVia");
      let straight: Promise<unknown> = new Promise((r) => setTimeout(() => r(json(200)), 1_900));
      vi.stubGlobal("fetch", (u: string) => (u.indexOf("nutrokstore") > 0 ? new Promise((r) => setTimeout(() => r(json(200)), 300)) : straight));
      const slow = searchTmdb("movie?query=x");
      await vi.advanceTimersByTimeAsync(6_000);
      expect((await slow)?.status).toBe(200);
      expect(viaServer("search")).toBe(false);
      straight = never;
      const hung = searchTmdb("movie?query=y");
      await vi.advanceTimersByTimeAsync(1_600);
      expect((await hung)?.status).toBe(200);
      await vi.advanceTimersByTimeAsync(3_000);
      expect(viaServer("search")).toBe(true);
    });

    it("a poster that failed is asked again in a minute", async () => {
      const { loadPoster } = await import("./tmdb");
      let ok = false;
      pictures(() => ok);
      const t0 = Date.now();
      const lost = loadPoster(TMDB, t0);
      await vi.advanceTimersByTimeAsync(10);
      expect(await lost).toBe(null);
      ok = true;
      const again = loadPoster(TMDB, t0 + 61_000);
      await vi.advanceTimersByTimeAsync(10);
      expect(await again).toBe(TMDB);
    });
  });
});
