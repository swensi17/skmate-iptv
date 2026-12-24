import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { SCRUB_FROM } from "./archiveResume";
import { leftArchive, programmeAt } from "./leftArchive";

const H = 3_600_000, NOW = Date.UTC(2026, 11, 24, 12);
const ch = { id: "1", name: "Кино", group: "", url: "http://tv.example/1.m3u8", catchupDays: 3, catchupType: "append", catchupSource: "?utc=${start}" } as unknown as Channel;
const list = [{ start: NOW - 3 * H, stop: NOW - 2 * H, title: "Было" }, { start: NOW - H, stop: NOW + H, title: "Идёт" }];

describe("a recording left for the channel list", () => {
  it("opens again at the very moment it was left, not at the programme's start and not live", () => {
    const at = NOW - 2 * H - 60_000; // a minute before the end: the resume of the guide would start it over
    const left = leftArchive(ch, list, at, NOW);
    expect(left?.programme.title).toBe("Было");
    expect(left?.url).toContain(String(at / 1000));
    expect(SCRUB_FROM.get(left?.url ?? "")).toBe(at);
  });
  it("also inside the programme still on air, and in an hour the guide does not know", () => {
    expect(leftArchive(ch, list, NOW - H / 2, NOW)?.programme.title).toBe("Идёт");
    expect(leftArchive(ch, list, NOW - 5 * H, NOW)?.programme.title).toBe("Кино");
  });
  it("is nothing on a channel without an archive", () => {
    expect(leftArchive({ id: "2", name: "x", group: "", url: "http://tv.example/2.m3u8" } as unknown as Channel, list, NOW - H / 2, NOW)).toBeNull();
    expect(programmeAt(list, NOW - 1.5 * H).now).toBeNull();
  });
});
