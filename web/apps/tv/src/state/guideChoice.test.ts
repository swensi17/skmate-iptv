import { describe, expect, it } from "vitest";
import { bringBack, deletedGuides, deleteGuide, guideOn, listedGuides, turnGuide, turnReady } from "./guideChoice";
import { DEFAULTS, type Settings } from "./settings";
import { manyNew, moreAsked, sameFiles, sourcesPrint } from "./useGuide";

const of = { name: "All", url: "http://p.example/list.m3u" };
const header = ["http://one.example/a.xml.gz", "http://two.example/b.xml", "https://one.example/a.xml"];
const base: Settings = { ...DEFAULTS, epgAuto: true, epgShared: false, epgSources: [] };
const read = (s: Settings, h = header) => listedGuides(s, of, h, false).filter((g) => g.on).map((g) => g.url);

describe("the switch of each guide (#5979, #6019)", () => {
  it("lists one guide once, however many playlists name it", () => {
    expect(read(base)).toEqual([header[0], header[1]]);
  });
  it("turned off stays in the list, is not read, and does not come back with the playlist", () => {
    const s = turnGuide(base, header[0]!, false);
    expect(listedGuides(s, of, header, false).map((g) => g.on)).toEqual([false, true]);
    expect(read(s, ["https://one.example/a.xml", header[1]!])).toEqual([header[1]]);
    expect(read(turnGuide(s, header[0]!, true))).toEqual([header[0], header[1]]);
  });
  it("deleted is not shown until it is brought back", () => {
    const s = deleteGuide(base, header[0]!);
    expect(listedGuides(s, of, header, false).map((g) => g.url)).toEqual([header[1]]);
    expect(deletedGuides(s, of, header)).toEqual(["one.example/a.xml"]);
    expect(read(bringBack(s, deletedGuides(s, of, header)))).toEqual([header[0], header[1]]);
  });
  it("the viewer's own, deleted, does not stay as the playlist's; added again it is read", () => {
    const own = { ...base, epgSources: [{ id: "own:x", name: "x", url: header[0]! }] };
    const s = deleteGuide(own, header[0]!);
    expect(read(s)).toEqual([header[1]]);
    expect(read(turnReady(s, of, header, { name: "x", url: header[0]! }))).toContain(header[0]);
  });
  it("a ready guide's switch tells the truth and turns either way", () => {
    const ready = { name: "one", url: header[0]! };
    expect(guideOn(base, of, header, ready.url)).toBe(true);
    const off = turnReady(base, of, header, ready);
    expect(guideOn(off, of, header, ready.url)).toBe(false);
    expect(guideOn(turnReady(off, of, header, ready), of, header, ready.url)).toBe(true);
    const other = { name: "other", url: "http://other.example/x.xml" };
    const added = turnReady(base, of, header, other);
    expect(added.epgSources.map((g) => g.url)).toEqual([other.url]);
    expect(turnReady(added, of, header, other).epgSources).toEqual([]);
  });
  it("an old TV goes on to the next guide when its one is turned off", () => {
    const one = listedGuides(base, of, header, true).filter((g) => g.on).map((g) => g.url);
    expect(one).toEqual([header[0]]);
    expect(listedGuides(turnGuide(base, header[0]!, false), of, header, true).filter((g) => g.on).map((g) => g.url)).toEqual([header[1]]);
  });
});

describe("what makes the guide download again", () => {
  it("nothing turned off reads as before the update; a source turned on, not one turned off", () => {
    expect(sourcesPrint(true, true, ["x"])).toBe(sourcesPrint(true, true, ["x"], [], []));
    expect(sourcesPrint(true, true, ["x"], ["a"])).not.toBe(sourcesPrint(true, true, ["x"]));
    const m = { asked: ["one.example/a.xml", "two.example/b.xml"] };
    expect(moreAsked(m, [{ url: header[1]! }])).toBe(false);
    expect(moreAsked(m, [{ url: "http://new.example/c.xml" }])).toBe(true);
    expect(moreAsked({}, [{ url: header[1]! }])).toBe(true);
  });
  it("a line of the day among the channels is no reason, a handful of channels is", () => {
    const m = { links: [["a", "x"], ["b", "y"]] as Array<[string, string]>, none: ["c"] };
    const ids = (...l: string[]) => l.map((id) => ({ id }));
    expect(manyNew(m, ids("a", "b", "c", "today"))).toBe(false);
    expect(manyNew(m, ids("a", "b", "c", "d", "e", "f"))).toBe(true);
  });
  it("compares each file with what its server says now", async () => {
    const src = [{ url: header[0]! }, { url: header[1]! }];
    const server = (dates: Record<string, string | null | undefined>) => async (url: string, init?: RequestInit) => {
      expect(init?.method).toBe("HEAD");
      const d = dates[url];
      if (d === undefined) throw new TypeError("Failed to fetch");
      return { ok: true, status: 200, headers: { get: (n: string) => (n === "Last-Modified" ? d : null) }, body: null } as unknown as Response;
    };
    const m = { stamps: [["one.example/a.xml", "mon|"], ["two.example/b.xml", "!"]] as Array<[string, string]> };
    const same = (dates: Record<string, string | null | undefined>, meta: { stamps?: Array<[string, string]> } = m) => sameFiles(meta, src, server(dates), () => false);
    expect(await same({ [header[0]!]: "mon" })).toBe(true); // the second did not answer then either
    expect(await same({ [header[0]!]: "tue" })).toBe(false);
    expect(await same({ [header[0]!]: "mon", [header[1]!]: "mon" })).toBe(false); // it answers now
    expect(await same({ [header[0]!]: null })).toBe(false);
    expect(await same({ [header[0]!]: "mon" }, {})).toBe(false);
  });
});
