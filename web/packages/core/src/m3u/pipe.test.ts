import { expect, it } from "vitest";
import { parseM3U } from "./parse";
import { pickMirrors } from "../mirrors";

it("takes the headers after the bar off the address", () => {
  const [c] = parseM3U('#EXTM3U\n#EXTVLCOPT:http-user-agent=Old\n#EXTINF:-1,A\nhttp://h/1.m3u8|User-Agent=Foo%20Bar&Referer=http://r/&x=1');
  expect(c?.url).toBe("http://h/1.m3u8");
  expect(c?.headers).toEqual({ "User-Agent": "Foo Bar", Referer: "http://r/" });
});

it("leaves an address with a bar of its own", () => {
  expect(parseM3U("#EXTINF:-1,A\nhttp://h/a|b/1.ts")[0]?.url).toBe("http://h/a|b/1.ts");
});

it("reads a group above and under its entry", () => {
  const list = parseM3U('#EXTM3U\n#EXTGRP:News\n#EXTINF:-1,A\nhttp://h/1\n#EXTINF:-1,B\n#EXTGRP:Kino\nhttp://h/2\n#EXTGRP:Own\n#EXTINF:-1 group-title="Set",C\nhttp://h/3\n#EXTINF:-1,D\nhttp://h/4');
  expect(list.map((c) => c.group)).toEqual(["News", "Kino", "Set", ""]);
});

it("offers one copy per address", () => {
  const ch = (id: string, url: string) => ({ id, name: "Первый HD", url, group: "" });
  expect(pickMirrors(ch("1", "a"), [ch("1", "a"), ch("2", "b"), ch("3", "b"), ch("4", "a"), ch("5", "c")]).map((c) => c.id)).toEqual(["2", "5"]);
});
