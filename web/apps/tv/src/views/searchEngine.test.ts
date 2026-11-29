import { describe, expect, it } from "vitest";
import { SearchIndex, type Channel } from "@skmate/core";
import { GuideData, type Programme } from "@skmate/epg";
import { boxedLook } from "./boxedLook";
import { isTwoPane } from "./settingsLayout";
import { entriesOf, GROUP_CAP, type Found } from "./searchEntries";
import {
  channelIndexOf, playableOf, programmeIndexOf, rankProgrammes, searchSharded, ShardedIndex, warm,
} from "./searchEngine";

const channel = (i: number, name: string, extra: Partial<Channel> = {}): Channel => ({ id: String(i), name, url: `http://x/${i}`, group: "g", ...extra });

const WORDS = ["Первый", "канал", "HD", "Россия", "Матч", "ТВ", "Спорт", "Кино", "Discovery", "Eurosport", "Новости", "Music", "Box", "Disney", "Planet"];
const names = (n: number) => Array.from({ length: n }, (_, i) => `${WORDS[i % 15]} ${WORDS[(i * 7) % 15]} ${i}`);

describe("ShardedIndex", () => {
  const list = names(1300).map((n, i) => channel(i, n));

  it("answers exactly as one index over the whole list does (same items, same order)", async () => {
    const whole = new SearchIndex(list, (c) => c.name);
    const ix = new ShardedIndex(list, (c) => c.name);
    for (const q of ["нов", "спорт", "eurosprt", "кино hd", "матч 12", "zzzz"]) {
      const want = whole.search(q).map((r) => r.item.id);
      const got = await searchSharded(ix, q, () => false);
      expect(got?.map((h) => h.item.id)).toEqual(want);
    }
  });

  it("takes many slices for a big list and none of them is left unscanned", async () => {
    const ix = new ShardedIndex(list, (c) => c.name, null, 100);
    // a zero budget makes every slice do a single shard: the scan still finishes
    const got = await searchSharded(ix, "канал", () => false, 0);
    expect(ix.shardCount).toBe(13);
    expect(ix.done).toBe(true);
    expect(got?.length).toBe(new SearchIndex(list, (c) => c.name).search("канал").length);
  });

  it("stops at the next slice when a newer query made it stale", async () => {
    const ix = new ShardedIndex(list, (c) => c.name, null, 50);
    let calls = 0;
    const got = await searchSharded(ix, "спорт", () => ++calls > 1, 0);
    expect(got).toBeNull();
  });

  it("warm builds in the background and keeps what it built when it is stopped", async () => {
    const ix = new ShardedIndex(list, (c) => c.name, null, 50);
    let stop = false;
    const first = warm(ix, () => stop, 0);
    stop = true;
    expect(await first).toBe(false);
    expect(ix.shardCount).toBeGreaterThan(0);
    expect(ix.done).toBe(false);
    expect(await warm(ix, () => false, 0)).toBe(true);
    expect(ix.done).toBe(true);
  });

  it("is cached per list", () => {
    expect(channelIndexOf(list)).toBe(channelIndexOf(list));
    expect(channelIndexOf(list)).not.toBe(channelIndexOf(list.slice()));
  });
});

describe("programme index", () => {
  const now = 1_000_000_000;
  const HOUR = 3_600_000;
  const p = (title: string, start: number, stop: number): Programme => ({ title, start, stop });

  it("holds what has not ended, and the ended ones an archive keeps, once per guide channel", async () => {
    const a = channel(1, "A", { catchupDays: 2 });
    const aHd = channel(2, "A HD"); // the same guide channel: reported under the first
    const b = channel(3, "B");
    const data = new GuideData(
      new Map([["1", "epgA"], ["2", "epgA"], ["3", "epgB"]]),
      new Map([
        ["epgA", [p("Новости утра", now - 3 * HOUR, now - 2 * HOUR), p("Новости дня", now - HOUR, now + HOUR), p("Футбол", now + HOUR, now + 3 * HOUR)]],
        ["epgB", [p("Новости ночи", now - 5 * HOUR, now - 4 * HOUR), p("Новости вечера", now + 2 * HOUR, now + 3 * HOUR)]],
      ]),
    );
    const chans = [a, aHd, b];
    const ix = programmeIndexOf(data, chans, now);
    expect(programmeIndexOf(data, chans, now + 60_000)).toBe(ix); // a minute later is the same index
    const hits = await searchSharded(ix, "новости", () => false);
    const titles = rankProgrammes(hits ?? [], now).map((h) => `${h.channel.name}:${h.programme.title}`);
    // on now first, then the soonest, then the recording; B's ended one has no archive and is not there; A HD is not repeated
    expect(titles).toEqual(["A:Новости дня", "B:Новости вечера", "A:Новости утра"]);
  });

  it("is a growing list that is sealed once every channel was read", async () => {
    const data = new GuideData(new Map([["1", "e"]]), new Map([["e", [p("Кино", now, now + HOUR)]]]));
    const ix = programmeIndexOf(data, [channel(1, "K")], now);
    expect(ix.done).toBe(false);
    await warm(ix, () => false, 5);
    expect(ix.done).toBe(true);
    expect(ix.items).toHaveLength(1);
  });

  it("limits the answer", () => {
    const c = channel(1, "K");
    const hits = Array.from({ length: 300 }, (_, i) => ({ item: { channel: c, programme: p("Кино", now + i, now + i + 1) }, rank: 0, at: i }));
    expect(rankProgrammes(hits, now, 200)).toHaveLength(200);
  });
});

describe("playableOf", () => {
  it("lists each channel once, the found channels first", () => {
    const a = channel(1, "A"), b = channel(2, "B"), c = channel(3, "C");
    expect(playableOf([a, b], [{ channel: b }, { channel: c }, { channel: c }]).map((x) => x.id)).toEqual(["1", "2", "3"]);
  });
});

describe("entriesOf", () => {
  const chans = Array.from({ length: 10 }, (_, i) => channel(i, `Канал ${i}`));
  const found: Found = { q: "к", live: chans, tv: null, movies: [], series: [] };

  it("caps the channels while every kind is on, and gives the rest a button", () => {
    const rows = entriesOf(found, new Set());
    expect(rows.filter((r) => r.k === "ch")).toHaveLength(GROUP_CAP);
    expect(rows.some((r) => r.k === "all")).toBe(true);
    expect(rows[0]?.k).toBe("head");
  });

  it("shows every channel, with no header, when only Live TV is chosen", () => {
    const rows = entriesOf(found, new Set(["live"] as const));
    expect(rows).toHaveLength(10);
    expect(rows.every((r) => r.k === "ch")).toBe(true);
  });

  it("a kind that has not answered yet adds nothing", () => {
    expect(entriesOf({ q: "к", live: null, tv: null, movies: null, series: null }, new Set())).toEqual([]);
  });
});

describe("settings layout", () => {
  it("two panes only in a compact landscape window from 900 px", () => {
    expect(isTwoPane(true, 962, 578)).toBe(true);
    expect(isTwoPane(true, 1280, 800)).toBe(true);
    expect(isTwoPane(true, 800, 1280)).toBe(false);
    expect(isTwoPane(true, 800, 600)).toBe(false);
    expect(isTwoPane(true, 412, 915)).toBe(false);
    expect(isTwoPane(false, 1920, 1080)).toBe(false);
  });
});

describe("boxedLook (the portrait player's picture)", () => {
  it("crop is object-fit cover, cut by the box itself", () => {
    expect(boxedLook({ objectFit: "contain", transform: "scale(1.2, 1.2)" }, "crop")).toEqual({ objectFit: "cover" });
  });
  it("never scales above 1 (it would spill over the list under the picture)", () => {
    expect(boxedLook({ objectFit: "contain", transform: "scale(2.4, 2.4)" }, "original")).toEqual({ objectFit: "contain" });
    expect(boxedLook({ objectFit: "fill", transform: "scale(1, 0.4688)" }, "4_3")).toEqual({ objectFit: "fill", transform: "scale(1, 0.4688)" });
    expect(boxedLook({ objectFit: "fill", transform: "scale(0.8, 1.3)" }, "16_9")).toEqual({ objectFit: "fill", transform: "scale(0.8, 1)" });
  });
  it("leaves fit and stretch as they are", () => {
    expect(boxedLook({ objectFit: "contain" }, "fit")).toEqual({ objectFit: "contain" });
    expect(boxedLook({ objectFit: "fill" }, "stretch")).toEqual({ objectFit: "fill" });
  });
});
