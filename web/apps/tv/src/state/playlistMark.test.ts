import { describe, expect, it } from "vitest";
import { markColor, markOf, mixesPlaylists, playlistMarks, showsMarks } from "./playlistMark";

const list = [{ id: "a", name: " Gold TV " }, { id: "b", name: "Junior" }];

describe("the playlist a row comes from", () => {
  it("is marked only while every playlist is shown at once", () => {
    expect(playlistMarks(list, false).size).toBe(0);
    expect(playlistMarks(list.slice(0, 1), true).size).toBe(0);
    expect(playlistMarks(list, true).get("a")).toEqual({ name: "Gold TV", color: markColor(0) });
  });

  it("is read from the joined channel's id", () => {
    const m = playlistMarks(list, true);
    expect(markOf(m, "ch1@b")?.name).toBe("Junior");
    expect(markOf(m, "ch1")).toBeNull();
    expect(markOf(new Map(), "ch1@b")).toBeNull();
  });

  it("keeps its colour by the playlist's place, round the palette", () => {
    expect(markColor(6)).toBe(markColor(0));
    expect(markColor(1)).not.toBe(markColor(0));
  });
});

it("a list of one playlist's channels alone needs no marks", () => {
  expect(mixesPlaylists([])).toBe(false);
  expect(mixesPlaylists([{ id: "1@a" }, { id: "x@y@a" }])).toBe(false);
  expect(mixesPlaylists([{ id: "1@a" }, { id: "1@b" }])).toBe(true);
});

test("the place for a playlist's name is kept only where one is shown", () => {
  const list = [{ id: "a", name: "A" }, { id: "b", name: "B" }];
  const own = mixesPlaylists([{ id: "1" }, { id: "2" }]); // one playlist alone: its ids carry no playlist
  expect(showsMarks(own, playlistMarks(list, false))).toBe(false);
  expect(showsMarks(mixesPlaylists([{ id: "1@a" }, { id: "1@b" }]), playlistMarks(list, true))).toBe(true);
  expect(showsMarks(mixesPlaylists([{ id: "1@a" }, { id: "2@a" }]), playlistMarks(list, true))).toBe(false);
});
