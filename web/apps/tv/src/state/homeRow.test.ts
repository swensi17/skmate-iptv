import { afterEach, describe, expect, it, vi } from "vitest";
import type { Channel } from "@skmate/core";
import { answerOf, chosen, drawable, hasHomeRow, hasTiles, markOf, MAX_TILES, OWN_PICTURES, PLAYING_MS, ratioOf, tilesOf, waitFor } from "./homeRow";

const ch = (n: number, logo: string | null = `http://l.tv/${n}.png`) => ({ id: String(n), name: `Канал ${n}`, url: `http://p.tv/user/secret/${n}`, group: "", logo }) as unknown as Channel;
afterEach(() => { vi.unstubAllGlobals(); });

describe("the row on the Samsung home screen", () => {
  it("holds the first ten channels, each with a mark of its own and never its address", () => {
    const tiles = tilesOf(Array.from({ length: 30 }, (_, i) => ch(i)), () => "4by3");
    expect(tiles).toHaveLength(MAX_TILES);
    expect(new Set(tiles.map((x) => x.action_data)).size).toBe(MAX_TILES);
    expect(tiles[0]).toMatchObject({ title: "Канал 0", image_ratio: "4by3", image_url: "http://l.tv/0.png", is_playable: true });
    expect(JSON.stringify(tiles)).not.toMatch(/secret|p\.tv/);
  });
  it("draws the app's own picture for a logo the TV cannot take", () => {
    for (const logo of [null, "", "data:image/png;base64,AA", "http://l.tv/a.svg", "https://l.tv/a.webp?x=1"]) expect(tilesOf([ch(1, logo)], () => "16by9")[0]).toMatchObject({ image_ratio: "1by1", image_url: OWN_PICTURES[0] });
    expect(tilesOf([ch(1)], () => null)[0]!.image_url).toBe(OWN_PICTURES[0]);
    expect(drawable("https://l.tv/logo?id=5")).toBe(true);
  });
  it("picks the nearest shape", () => {
    expect([[16, 9], [4, 3], [1, 1], [2, 3], [300, 100]].map(([w, h]) => ratioOf(w!, h!))).toEqual(["16by9", "4by3", "1by1", "2by3", "16by9"]);
  });
  it("reads the chosen tile as the TV wraps it, and nothing else", () => {
    const own = tilesOf([ch(7)], () => null)[0]!.action_data;
    expect(chosen([{ key: "other", value: ["x"] }, { key: "PAYLOAD", value: [JSON.stringify({ values: own })] }])).toBe(markOf(ch(7)));
    expect(chosen([{ key: "PAYLOAD", value: [own] }])).toBe(markOf(ch(7)));
    for (const v of ["", "{", "null", "[]", '{"values":"{"}', '{"channel":5}']) expect(chosen([{ key: "PAYLOAD", value: [v] }])).toBeNull();
    expect(chosen(undefined)).toBeNull();
  });
  it("takes the picture that opens here", () => {
    expect(tilesOf([ch(1, null)], () => null, OWN_PICTURES[1])[0]!.image_url).toBe(OWN_PICTURES[1]);
  });
  it("puts the TV's answer into a short line", () => {
    expect(answerOf(`${Date.now()} ok`)).toMatch(/^OK \d/);
    expect(answerOf(`${Date.now()} NotSupportedError`)).toMatch(/^NotSupportedError \d/);
    expect(answerOf(`${Date.now()} ok 7`)).toMatch(/^OK \d.* · 7$/);
    expect(answerOf("")).toBe("");
  });
  it("tells an empty row from one with channels", () => {
    expect(hasTiles("")).toBe(false);
    expect(hasTiles(JSON.stringify({ sections: [] }))).toBe(false);
    expect(hasTiles(JSON.stringify({ sections: [{ tiles: tilesOf([ch(1)], () => null) }] }))).toBe(true);
  });
  it("goes to the TV beside a playing channel too, and never sooner than ten minutes after the last", () => {
    const now = 10_000_000;
    expect(waitFor(true, true, 0, now)).toBe(PLAYING_MS);
    expect(waitFor(true, false, 0, now)).toBe(5_000);
    expect(waitFor(true, true, now - 60_000, now)).toBe(540_000);
    expect(waitFor(true, false, now + 9_000_000, now)).toBe(600_000); // the TV's clock was set back
    expect(waitFor(false, true, now, now)).toBe(0);
  });
  it("is there only in the package with the service", () => {
    vi.stubGlobal("tizen", { application: { launchAppControl: () => undefined } });
    expect(hasHomeRow()).toBe(false);
    vi.stubGlobal("__SKMATE_HOME_ROW__", true);
    expect(hasHomeRow()).toBe(true);
  });
});
