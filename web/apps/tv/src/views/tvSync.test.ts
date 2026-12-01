import { describe, expect, it } from "vitest";
import type { Backup } from "../state/backup";
import { playlistNames } from "./TvSync";

describe("playlistNames", () => {
  it("names the playlists a backup brings, nothing for a broken or empty one", () => {
    const b = (v: string | undefined): Backup => ({ app: "skmate-web", version: 1, at: 0, items: v === undefined ? {} : { "skmate.playlists.v1": v } });
    expect(playlistNames(b(JSON.stringify({ list: [{ name: "Дом" }, { name: " " }, { name: "Работа" }] })))).toEqual(["Дом", "Работа"]);
    expect(playlistNames(b("{bad"))).toEqual([]);
    expect(playlistNames(b(undefined))).toEqual([]);
  });
});
