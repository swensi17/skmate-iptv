import { describe, expect, it } from "vitest";
import { levelFor, levelsOf, lineFor, MAX_PIECE_BYTES, openingPiece, Warmer, warmLoader } from "./warm";

const MASTER = `#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2"
low/index.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
high/index.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=20000000,RESOLUTION=3840x2160
uhd/index.m3u8`;
const live = (n = 6, first = 10) => `#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:${first}\n${Array.from({ length: n }, (_, i) => `#EXTINF:4,\ns${first + i}.ts`).join("\n")}\n`;

function net(files: Record<string, string>, extra: Record<string, string> = {}) {
  const log: string[] = [];
  const get = (async (u: string) => {
    log.push(u);
    return u in files ? new Response(files[u], { headers: extra }) : new Response("no", { status: 404 });
  }) as unknown as typeof fetch;
  return { log, get };
}
const opts = { bandwidth: 10_000_000, maxHeight: 1080 };

describe("the next channel made ready", () => {
  it("picks the level the line and the screen carry", () => {
    const levels = levelsOf(MASTER, "http://h/a/x.m3u8");
    expect(levels.map((l) => l.url)).toEqual(["http://h/a/low/index.m3u8", "http://h/a/high/index.m3u8", "http://h/a/uhd/index.m3u8"]);
    expect(levels[0]?.codecs).toBe("avc1.4d401e,mp4a.40.2");
    expect(levelFor(levels, 100_000_000, 1080)?.height).toBe(1080);
    expect(levelFor(levels, 3_000_000, 1080)?.height).toBe(360);
    expect(levelFor(levels, 100_000, 1080)?.height).toBe(360);
  });
  it("takes the piece three target durations before the end; nothing of a recording", () => {
    expect(openingPiece(live(), "http://h/a/i.m3u8")).toEqual({ url: "http://h/a/s13.ts", ms: 8000 });
    expect(openingPiece(live(2), "http://h/a/i.m3u8")?.url).toBe("http://h/a/s10.ts");
    expect(openingPiece(`${live()}#EXT-X-ENDLIST`, "http://h/")).toBeNull();
  });
  it("fetches the list, the level and one piece, and gives each once while fresh", async () => {
    const n = net({ "http://h/a/x.m3u8": MASTER, "http://h/a/high/index.m3u8": live(), "http://h/a/high/s13.ts": "GGG" });
    let now = 0;
    const w = new Warmer(n.get, () => now);
    await w.start("http://h/a/x.m3u8", opts);
    expect(n.log).toEqual(["http://h/a/x.m3u8", "http://h/a/high/index.m3u8", "http://h/a/high/s13.ts"]);
    expect(w.openOn).toBe("http://h/a/high/index.m3u8");
    expect((await w.take("http://h/a/high/s13.ts"))?.data).toBeInstanceOf(ArrayBuffer);
    expect(w.take("http://h/a/high/s13.ts")).toBeNull();
    now = 20_000;
    expect(await w.take("http://h/a/high/index.m3u8")).toBeNull();
    expect(await w.take("http://h/a/x.m3u8")).not.toBeNull();
  });
  it("leaves a slow line to the picture on screen", () => {
    expect(lineFor(20_000_000, 5_000_000)).toBe(true);
    expect(lineFor(9_000_000, 5_000_000)).toBe(false);
    expect(lineFor(5_000_000, 0)).toBe(false);
  });
  it("lets go of it when another channel opens, keeps it for its own", async () => {
    const n = net({ "http://h/i.m3u8": live(), "http://h/s13.ts": "G" });
    const w = new Warmer(n.get, () => 0);
    await w.start("http://h/i.m3u8", opts);
    w.only("http://h/i.m3u8");
    expect(w.take("http://h/i.m3u8")).not.toBeNull();
    w.only("http://h/other.m3u8");
    expect(w.take("http://h/s13.ts")).toBeNull();
  });
  it("a piece half way when the channel opens is left to the player, the list is kept", async () => {
    let cut = false;
    const get = ((u: string, o: { signal: AbortSignal }) => (u.endsWith(".ts")
      ? new Promise((_ok, no) => { o.signal.addEventListener("abort", () => { cut = true; no(new Error("abort")); }); })
      : Promise.resolve(new Response(live())))) as unknown as typeof fetch;
    const w = new Warmer(get, () => 0);
    void w.start("http://h/i.m3u8", opts);
    await new Promise((r) => setTimeout(r, 20));
    w.only("http://h/i.m3u8");
    expect(cut).toBe(true);
    expect(w.take("http://h/s13.ts")).toBeNull();
    expect(await w.take("http://h/i.m3u8")).not.toBeNull();
  });
  it("a refusal, a page instead of a list, a piece too large leave the opening to the player", async () => {
    for (const files of [{}, { "http://h/i.m3u8": "<html>" }] as Array<Record<string, string>>) {
      const w = new Warmer(net(files).get, () => 0);
      await w.start("http://h/i.m3u8", opts);
      expect(w.take("http://h/i.m3u8")).toBeNull();
    }
    const w = new Warmer(net({ "http://h/i.m3u8": live(), "http://h/s13.ts": "G" }, { "content-length": String(MAX_PIECE_BYTES + 1) }).get, () => 0);
    await w.start("http://h/i.m3u8", opts);
    expect(await w.take("http://h/s13.ts")).toBeNull();
  });
  it("hls.js' loader gets what is ready, and loads the rest itself", async () => {
    const own: string[] = [];
    class Plain {
      context = null; stats = { loading: { start: 0, first: 0, end: 0 }, loaded: 0, total: 0 };
      load(c: { url: string }) { own.push(c.url); }
      abort() { /* */ } destroy() { /* */ }
    }
    const w = new Warmer(net({ "http://h/i.m3u8": live(), "http://h/s13.ts": "GGG" }).get);
    await w.start("http://h/i.m3u8", opts);
    const Loader = warmLoader(w) as unknown as new (c: object) => { load(c: object, o: object, cb: object): void; abort(): void; stats: { loaded: number }; getCacheAge(): number | null };
    const ask = (url: string, progress: boolean) => new Promise<unknown[]>((ok) => {
      const l = new Loader({ loader: Plain });
      const got: unknown[] = [];
      l.load({ url }, {}, { ...(progress ? { onProgress: (_s: unknown, _c: unknown, d: ArrayBuffer) => got.push(d.byteLength) } : {}), onSuccess: (r: { data: string | ArrayBuffer }) => { got.push(typeof r.data === "string" ? "text" : r.data.byteLength, l.stats.loaded); ok(got); } });
    });
    expect((await ask("http://h/i.m3u8", false))[0]).toBe("text");
    expect(await ask("http://h/s13.ts", true)).toEqual([3, 0, 3]); // the piece as progress, then an empty end, as the fetch loader does
    void ask("http://h/i.m3u8", false);
    expect(own).toEqual(["http://h/i.m3u8"]);
  });
});
