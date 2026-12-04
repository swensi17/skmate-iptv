import { describe, expect, it } from "vitest";
import { pickMirrors, warmMirrors } from "./mirrors";
import type { Channel } from "./m3u/parse";

const ch = (id: string, name: string): Channel => ({ id, name, url: `http://x/${id}` } as Channel);

describe("the copies of each channel, found ahead of time", () => {
  it("gives the same copies as a lookup made at the press", async () => {
    const all = [ch("1", "Первый HD"), ch("2", "Первый канал SD"), ch("3", "Россия 1"), ch("4", "Первый 4K")];
    await warmMirrors(all, () => Promise.resolve(), 0);
    expect(pickMirrors(all[0]!, all).map((c) => c.id)).toEqual(["4", "2"]);
    expect(pickMirrors(all[0]!, [...all]).map((c) => c.id)).toEqual(["4", "2"]); // a list never warmed works as before
  });
});
