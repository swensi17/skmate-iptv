import type { Channel } from "@skmate/core";
import type { DrmPlay } from "@skmate/drm";
import type { GuideData, Programme } from "@skmate/epg";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { contractTests, type World } from "../../../../packages/drm/src/testing/contract";
import { favKey, toggle } from "../state/favorites";
import { DEFAULTS } from "../state/settings";
import type { WebState } from "./data";
import { drmBoot, drmPlace, loadDrmPrefs, saveDrmPrefs } from "./store";
import { makeWebHost, type Picture, type WebActions } from "./webHost";

beforeEach(() => {
  const m = new Map<string, string>();
  vi.stubGlobal("localStorage", { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => void m.set(k, v), removeItem: (k: string) => void m.delete(k), key: (i: number) => [...m.keys()][i] ?? null, get length() { return m.size; } });
});

/** The app around the host: its state, and a picture that does as told. */
function make(w: World) {
  const channels: Channel[] = w.channels.map((c) => ({ id: c.id, name: c.name, group: c.group, url: `http://tv.test/${c.id}/index.m3u8`, catchupDays: c.days, catchupType: c.days ? "shift" : undefined } as unknown as Channel));
  const of = (id: string) => (w.guide[id] ?? []) as Programme[];
  const guide = {
    links: new Map(Object.keys(w.guide).map((k) => [k, {}])), of, need: () => undefined, describe: () => Promise.resolve(""),
    nowNext: (id: string, t: number) => { const l = of(id); const i = l.findIndex((p) => p.start <= t && t < p.stop); return { now: l[i] ?? null, next: l[i + 1] ?? null }; },
  } as unknown as GuideData;
  let state: WebState = {
    channels, favorites: new Set(channels.filter((c) => w.favorites.includes(c.id)).map(favKey)), recents: [], playlists: [{ id: "p", name: "P" }], activeId: "p",
    loading: false, guide, settings: { ...DEFAULTS, interests: [] }, rev: 0,
  };
  let play: Omit<DrmPlay, "category"> | null = null, url: string | null = null, opened = 0, from = 0, category = "~all";
  const put = (p: Omit<DrmPlay, "category">, at: number, u: string | null) => { play = p; from = at; url = u; opened = Date.now(); made.emit("play"); };
  const picture = (): Picture | null => (play ? {
    play, url, moment: () => (url ? from : opened) + Date.now() - opened, wind: () => false, pause: () => undefined, restart: () => undefined, zoom: () => "Fit", tracks: () => [], pickTrack: () => undefined,
  } : null);
  let at = 0;
  const act = {
    play: (c: Channel, _l: unknown, key: string) => { category = key; put({ phase: "playing", id: c.id, paused: false, archive: null }, 0, null); },
    archive: (c: Channel, p: Programme, u: string) => put({ phase: "playing", id: c.id, paused: false, archive: { start: p.start, stop: p.stop, title: p.title } }, at, u),
    live: () => put({ ...(play as DrmPlay), archive: null }, 0, null),
    favorite: (c: Channel) => { state = { ...state, favorites: toggle(state.favorites as Set<string>, favKey(c)) }; made.emit("data"); },
    hide: (c: Channel) => { state = { ...state, channels: state.channels.filter((x) => x !== c) }; made.emit("data"); },
    arranged: () => { state = { ...state, rev: state.rev + 1 }; made.emit("data"); },
    loadPrefs: loadDrmPrefs, savePrefs: saveDrmPrefs, last: () => null, language: () => "en", colours: true,
  } as unknown as WebActions;
  const made = makeWebHost(() => state, picture, () => category, act);
  const host = { ...made.host, openAt: (id: string, t: number, exact: boolean) => { at = t; return made.host.openAt(id, t, exact); } };
  return { host, settle: () => Promise.resolve() };
}

describe("the web app answers the DRM design's contract", () => { contractTests((w) => Promise.resolve(make(w))); });

describe("the design's own store", () => {
  it("remembers the category for the channel of each playlist", () => {
    drmPlace.save("p1", { id: "a", category: "News" });
    expect(drmPlace.load("p1")).toEqual({ id: "a", category: "News" });
    expect(drmPlace.load("p2")).toBe(null);
  });
  it("does not try a third start after two that were cut off", () => {
    expect([drmBoot.begin(), drmBoot.begin(), drmBoot.begin(), drmBoot.begin()]).toEqual([true, true, false, true]);
    drmBoot.stood();
    expect(drmBoot.begin()).toBe(true);
  });
});
