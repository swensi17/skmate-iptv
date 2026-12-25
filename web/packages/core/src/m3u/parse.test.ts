import { describe, expect, it } from "vitest";
import { groupsOf, guidesInHeader, parseM3U } from "./parse";

const SAMPLE = `﻿#EXTM3U\r
#EXTINF:-1 tvg-id="perviy" tvg-logo="http://x/1.png" group-title="Новости",Первый канал, HD
#EXTVLCOPT:http-user-agent=SkMate
http://host/1.m3u8
#EXTINF:-1 tvg-name="Кино ТВ",Кино ТВ
#EXTGRP:Кино
http://host/2.ts
#EXTINF:-1,
http://host/3
# a comment
#EXTINF:-1 group-title="Без урла",Orphan
`;

describe("parseM3U", () => {
  const ch = parseM3U(SAMPLE);
  it("reads names, urls, groups and attributes", () => {
    expect(ch).toHaveLength(3);
    expect(ch[0]).toMatchObject({ name: "Первый канал, HD", url: "http://host/1.m3u8", group: "Новости", tvgId: "perviy", logo: "http://x/1.png" });
  });
  it("keeps player headers", () => {
    expect(ch[0]?.headers).toEqual({ "User-Agent": "SkMate" });
  });
  it("takes the group from #EXTGRP", () => {
    expect(ch[1]?.group).toBe("Кино");
  });
  it("falls back to the url when a name is missing and drops entries without one", () => {
    expect(ch[2]?.name).toBe("http://host/3");
  });
  it("groups in playlist order", () => {
    expect(groupsOf(ch).map((g) => g.name)).toEqual(["Новости", "Кино", ""]);
    expect(groupsOf(ch)).toBe(groupsOf(ch));
    const grown = ch.slice();
    groupsOf(grown);
    grown.push({ ...ch[0]!, id: "new", group: "Спорт" }); // a list that grew is laid out again
    expect(groupsOf(grown).map((g) => g.name)).toEqual(["Новости", "Кино", "", "Спорт"]);
  });
});

describe("guidesInHeader", () => {
  it("reads every guide the header names", () => {
    expect(guidesInHeader('#EXTM3U url-tvg="http://a/x.xml, http://b/y.xml.gz" x-tvg-url="http://c/z.xml"\n#EXTINF:-1,A')).toEqual([
      "http://a/x.xml", "http://b/y.xml.gz", "http://c/z.xml",
    ]);
  });
  it("is empty without a header guide", () => {
    expect(guidesInHeader("#EXTM3U\n#EXTINF:-1,A")).toEqual([]);
    expect(guidesInHeader("\uFEFF#EXTM3U url-tvg=\"ftp://x\"")).toEqual([]);
  });
});

describe("catch-up days", () => {
  it("reads the archive depth a provider declares", () => {
    const ch = parseM3U('#EXTM3U\n#EXTINF:0 tvg-rec="3",A\nhttp://a\n#EXTINF:0 tvg-rec="0",B\nhttp://b\n#EXTINF:-1 catchup-days="7",C\nhttp://c\n#EXTINF:-1,D\nhttp://d');
    expect(ch.map((c) => c.catchupDays)).toEqual([3, undefined, 7, undefined]);
  });

  it("reads the archive type, template and correction as the Android app does", () => {
    const ch = parseM3U([
      '#EXTM3U catchup-correction="-1"',
      '#EXTINF:-1 catchup="append" catchup-days="5" catchup-source="?utc={utc}",A', "http://a",
      '#EXTINF:-1 timeshift="2",B', "http://b",
      '#EXTINF:-1 catchup="flussonic" timeshift="2" catchup-correction="1.5",C', "http://c",
      "#EXTINF:-1,D", "http://d",
    ].join("\n"));
    expect(ch.map((c) => [c.catchupType, c.catchupSource, c.catchupDays, c.catchupCorrectionMin])).toEqual([
      ["append", "?utc={utc}", 5, -60],
      ["shift", undefined, 2, -60],
      ["flussonic", undefined, 7, 90], // a type without its days: the usual week, as Android's player reads it
      [undefined, undefined, undefined, -60],
    ]);
  });
});

describe("tvg-shift", () => {
  it("is the entry's own, else the first line's; more than a day is a mistake", () => {
    const ch = parseM3U('#EXTM3U tvg-shift="1"\n#EXTINF:-1 tvg-shift="+2",A\nhttp://a\n#EXTINF:-1,B\nhttp://b\n#EXTINF:-1 tvg-shift="0",C\nhttp://c\n#EXTINF:-1 tvg-shift="7200",D\nhttp://d');
    expect(ch.map((c) => c.guideShiftMin)).toEqual([120, 60, undefined, 60]);
    expect(parseM3U('#EXTINF:-1 tvg-shift="-1.5",A\nhttp://a')[0]?.guideShiftMin).toBe(-90);
  });
});

describe("archive on the #EXTM3U line (Televizo-style playlists)", () => {
  it("is every entry's archive unless the entry says its own", () => {
    const ch = parseM3U([
      '#EXTM3U catchup="shift" catchup-days="5"',
      "#EXTINF:-1,A", "http://a",
      '#EXTINF:-1 catchup="flussonic" catchup-days="2",B', "http://b",
      "#EXTINF:-1,C", "http://c",
    ].join("\n"));
    expect(ch.map((c) => [c.catchupType, c.catchupDays])).toEqual([["shift", 5], ["flussonic", 2], ["shift", 5]]);
  });
});

describe("channel ids (2.6.9)", () => {
  const line = (name: string, tvg = "") => `#EXTINF:-1${tvg ? ` tvg-id="${tvg}"` : ""},${name}\nhttp://h/${encodeURIComponent(name)}`;
  it("stay the same when a channel is added before them, and copies are told apart", () => {
    const before = parseM3U(["#EXTM3U", line("Первый канал HD", "1tv"), line("Первый канал HD orig", "1tv"), line("НТВ")].join("\n"));
    const after = parseM3U(["#EXTM3U", line("Новый"), line("Первый канал HD", "1tv"), line("Первый канал HD orig", "1tv"), line("НТВ")].join("\n"));
    const idOf = (list: typeof before, name: string) => list.find((c) => c.name === name)?.id;
    for (const n of ["Первый канал HD", "Первый канал HD orig", "НТВ"]) expect(idOf(after, n)).toBe(idOf(before, n));
    expect(new Set(after.map((c) => c.id)).size).toBe(after.length);
    const twins = parseM3U(["#EXTM3U", line("A"), line("A")].join("\n"));
    expect(twins[0]?.id).not.toBe(twins[1]?.id);
  });
});

describe("Android 2.7.2 parser and guide rules", () => {
  it("only catchup-days on a flussonic address gets the days kind", () => {
    const l = (u: string) => `#EXTM3U\n#EXTINF:-1 catchup-days="3",A\n${u}`;
    expect(parseM3U(l("http://x/ch/index.m3u8"))[0]?.catchupType).toBe("days");
    expect(parseM3U(l("http://x/ch/live.php"))[0]?.catchupType).toBeUndefined();
    expect(parseM3U(`#EXTM3U\n#EXTINF:-1 catchup="fs" catchup-days="3",A\nhttp://x/ch/index.m3u8`)[0]?.catchupType).toBe("fs");
  });
  it("one guide named twice (http/https, .gz) is listed once", () => {
    expect(guidesInHeader('#EXTM3U url-tvg="http://a/g.xml.gz,https://a/g.xml" x-tvg-url="https://b/e.xml"')).toEqual(["http://a/g.xml.gz", "https://b/e.xml"]);
  });
});

describe("edem / ilook playlists", () => {
  it("a channel with only tvg-rec on a panel address gets the shift archive", async () => {
    const { parseM3U } = await import("./parse");
    const ch = parseM3U('#EXTM3U\n#EXTINF:0 tvg-id="146" tvg-rec="7",Первый\nhttp://h.example/iptv/SE9VMG6FX63VRG/2402/index.m3u8\n')[0]!;
    expect(ch.catchupDays).toBe(7);
    expect(ch.catchupType).toBe("shift");
  });
});

describe("playlists a file can hold in another shape", () => {
  const body = '#EXTM3U\n#EXTINF:-1 group-title="A",One\nhttp://e.com/1.m3u8\n#EXTINF:-1,Two\nhttp://e.com/2.m3u8\n';
  it("reads CR-only line ends (an old Mac file)", () => {
    expect(parseM3U(body.replace(/\n/g, "\r")).length).toBe(2);
  });
  it("reads UTF-16 read as UTF-8 (Notepad's Unicode), with and without the mark", () => {
    const le = (s: string) => Array.from(s).map((c) => c + "\u0000").join("");
    expect(parseM3U("��" + le(body)).length).toBe(2);
    expect(parseM3U(le(body)).length).toBe(2);
  });
  it("leaves a normal playlist alone", () => {
    expect(parseM3U("﻿" + body.replace(/\n/g, "\r\n")).length).toBe(2);
  });
});

describe("option lines above the entry", () => {
  it("belong to the entry below them and to no other", () => {
    const ch = parseM3U([
      "#EXTM3U", "#EXTVLCOPT:http-user-agent=Above/1.0", "#EXTINF:-1,A", "http://a",
      "#EXTINF:-1,B", "http://b",
      "#EXTINF:-1,Orphan", "#EXTVLCOPT:http-user-agent=Lost/1.0", "#EXTINF:-1,C", "http://c",
    ].join("\n"));
    expect(Object.values(ch[0]?.headers ?? {})).toEqual(["Above/1.0"]);
    expect(ch[1]?.headers).toBeUndefined();
    expect(ch[2]?.headers).toBeUndefined();
  });
});
