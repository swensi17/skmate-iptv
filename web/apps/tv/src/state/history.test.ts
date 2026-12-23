import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { historyKey, historyResolver, MAX_RECENT, pushRecent, recentChannels, withoutRecent } from "./history";
import { channelKey } from "./favorites";

const ch = (id: string, name: string): Channel => ({ id, name, url: `u${id}`, group: "" });

describe("history", () => {
  it("puts the latest first and never repeats a channel", () => {
    expect(pushRecent(["b", "c"], "a")).toEqual(["a", "b", "c"]);
    expect(pushRecent(["a", "b", "c"], "c")).toEqual(["c", "a", "b"]);
  });
  it("is capped", () => {
    const full = Array.from({ length: MAX_RECENT }, (_, i) => `k${i}`);
    const next = pushRecent(full, "new");
    expect(next).toHaveLength(MAX_RECENT);
    expect(next[0]).toBe("new");
  });
  it("skips channels that left the playlist", () => {
    const all = [ch("1", "A"), ch("2", "B")];
    expect(recentChannels(all, ["B|u2", "gone", "A|u1"]).map((c) => c.id)).toEqual(["2", "1"]);
  });
  it("takes one channel off, whatever key it was kept by, and leaves the rest", () => {
    const all = [ch("1", "A"), ch("2", "B")];
    expect(withoutRecent(all, ["B|u2", "gone", "A|u1", channelKey(all[1] as Channel)], all[1] as Channel)).toEqual(["gone", "A|u1"]);
  });
});

describe("the history after the provider changed its tokens", () => {
  it("finds the last channel by its name at the same provider, not the oldest one with a lasting key", () => {
    const old = { id: "a", name: "Первый", url: "http://prov.tv/live/1.m3u8?token=OLD", group: "" };
    const now = [
      { id: "l", name: "Луганск 24", url: "http://prov.tv/live/24.m3u8?token=NEW", group: "", tvgId: "lug24" },
      { id: "a", name: "Первый", url: "http://prov.tv/live/1.m3u8?token=NEW", group: "" },
    ];
    const keys = [channelKey(old), "lug24"];
    expect(historyResolver(now)(keys[0] as string)?.name).toBe("Первый");
    expect(recentChannels(now, keys).map((c) => c.name)).toEqual(["Первый", "Луганск 24"]);
  });
  it("never sends a key to one of several channels of that name, or to another provider", () => {
    const key = "Первый|http://prov.tv/x?token=OLD";
    expect(historyResolver([{ id: "1", name: "Первый", url: "http://other.tv/x", group: "" }])(key)).toBeUndefined();
    expect(historyResolver([{ id: "1", name: "Первый", url: "http://prov.tv/a", group: "" }, { id: "2", name: "Первый", url: "http://prov.tv/b", group: "" }])(key)).toBeUndefined();
  });
});

describe("the last channel among copies that share a tvg-id", () => {
  const copies: Channel[] = [
    { id: "1", name: "Матч ТВ", url: "http://p.tv/live/1.m3u8?t=A", group: "Спорт", tvgId: "match" },
    { id: "2", name: "Матч ТВ HD", url: "http://p.tv/live/2.m3u8?t=A", group: "Спорт", tvgId: "match" },
    { id: "3", name: "Матч ТВ HD", url: "http://p.tv/live/3.m3u8?t=A", group: "HD", tvgId: "match" },
  ];
  it("starts the very copy that was watched, not the first of that tvg-id", () => {
    expect(historyResolver(copies)(historyKey(copies[2] as Channel))?.id).toBe("3");
  });
  it("finds it after a new token, by its address among copies of one name", () => {
    expect(historyResolver(copies)("Матч ТВ HD|http://p.tv/live/3.m3u8?t=OLD")?.id).toBe("3");
  });
  it("still reads keys kept before", () => {
    expect(historyResolver(copies)("match")?.id).toBe("1");
  });
});
