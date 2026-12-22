import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { keepFor, vodKindsOf } from "./library";
import { upNext } from "../views/VodDetails";
import type { Episode } from "@skmate/core";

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

describe("a show's card", () => {
  it("the episodes are asked for once while fresh, again when old or after a failure", async () => {
    let asked = 0, now = 0, fail = false;
    const read = keepFor(100, async (id) => { asked++; if (fail) throw new Error("down"); return `${id}${asked}`; }, () => now);
    expect(await read("a")).toBe("a1");
    now = 99;
    expect(await read("a")).toBe("a1");
    expect(await read("b")).toBe("b2");
    now = 100; fail = true;
    await expect(read("a")).rejects.toThrow("down");
    fail = false;
    expect(await read("a")).toBe("a4");
  });
  it("opens at the episode to watch next, the first when all are watched", () => {
    const list = [{ id: "1", season: 1 }, { id: "2", season: 2 }, { id: "3", season: 2 }] as Episode[];
    const seen = (...ids: string[]) => (id: string) => (ids.indexOf(id) >= 0 ? { positionMs: 3_600_000, durationMs: 3_600_000 } : undefined);
    expect(upNext(list, seen("1"))?.id).toBe("2");
    expect(upNext(list, seen("1", "2", "3"))?.id).toBe("1");
    expect(upNext([], seen())).toBeUndefined();
  });
});
