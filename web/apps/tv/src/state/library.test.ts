import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { vodKindsOf } from "./library";

const ch = (id: string, media?: Channel["media"]): Channel => ({ id, name: id, url: `http://h/${id}`, group: "", ...(media ? { media } : {}) });

describe("films and series in the menu", () => {
  it("an Xtream account has both", () => {
    expect(vodKindsOf("http://panel.example:8080/get.php?username=u&password=p&type=m3u_plus", [])).toEqual({ movies: true, series: true });
  });
  it("a plain M3U only what its entries hold; a list of channels none", () => {
    expect(vodKindsOf("http://h/list.m3u", [ch("a"), ch("b")])).toEqual({ movies: false, series: false });
    expect(vodKindsOf("http://h/list.m3u", [ch("a"), ch("m", "movie")])).toEqual({ movies: true, series: false });
    expect(vodKindsOf("http://h/list.m3u", [ch("s", "series"), ch("m", "movie")])).toEqual({ movies: true, series: true });
  });
});
