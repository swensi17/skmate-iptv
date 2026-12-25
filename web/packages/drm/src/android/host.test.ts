import { beforeEach, describe, expect, it, vi } from "vitest";
import type { DrmProgramme } from "../contract";
import { contractTests, type World } from "../testing/contract";
import { makeAndroidHost } from "./host";
import type { FromApp, ProgrammeRow, ToApp } from "./protocol";

const row = (p: DrmProgramme | null | undefined): ProgrammeRow | null => (p ? [p.start, p.stop, p.title, p.start <= Date.now() ? 1 : 0] : null);

/** The Android app as the port shows it: takes the page's texts, answers later with its own. */
function native(w: World) {
  const queue: string[] = [];
  const favs = new Set(w.favorites);
  const got: ToApp[] = [];
  const say = (m: FromApp) => { queue.push(JSON.stringify(m)); };
  const places = (f: (c: World["channels"][0]) => boolean) => w.channels.map((c, i) => (f(c) ? i : -1)).filter((i) => i >= 0);
  const lists = () => say({ t: "lists", loading: false, playlists: [{ id: "p", name: "P", active: true }], categories: [
    { key: "~fav", label: "Fav", items: places((c) => favs.has(c.id)) }, { key: "~all", label: "All", items: null },
    { key: "News", label: "News", items: places((c) => c.group === "News") }, { key: "Films", label: "Films", items: places((c) => c.group === "Films") }] });
  let id: string | null = null, category = "~all";
  const play = (archive: ProgrammeRow | null, moment: number) => say({ t: "play", play: { phase: "playing", id, category, paused: false, archive }, moment, at: Date.now() });
  const hear = (text: string) => {
    const m = JSON.parse(text) as ToApp; got.push(m);
    if (m.t === "open") { id = m.id; category = m.category; play(null, Date.now()); }
    if (m.t === "openAt") { id = m.id; play(row(w.guide[m.id]!.find((p) => p.start <= m.at && m.at < p.stop)), m.at); }
    if (m.t === "live") play(null, Date.now());
    if (m.t === "favorite") { if (!favs.delete(m.id)) favs.add(m.id); lists(); }
    if (m.t === "day") say({ t: "day", id: m.id, list: (w.guide[m.id] ?? []).map((p) => row(p)!) });
    if (m.t === "want") { const list: Record<string, [ProgrammeRow | null, ProgrammeRow | null]> = {}; m.ids.forEach((x) => { const l = w.guide[x] ?? []; const i = l.findIndex((p) => p.start <= Date.now() && Date.now() < p.stop); list[x] = [row(l[i]), row(i < 0 ? null : l[i + 1])]; }); say({ t: "now", list }); }
  };
  const link = makeAndroidHost(hear, { key: () => undefined, suspend: () => undefined, hello: () => undefined });
  say({ t: "hello", language: "ru", prefs: null, last: null });
  w.channels.forEach((c, i) => say({ t: "channels", from: i, total: w.channels.length, list: [[c.id, c.name, "", c.days]] })); // in parts
  lists();
  return { link, got, say, settle: async () => { while (queue.length) link.take(queue.shift()!); } };
}

beforeEach(() => { vi.stubGlobal("window", { innerWidth: 1920, innerHeight: 1080 }); });
describe("the Android app answers the DRM design's contract", () => { contractTests(async (w) => { const x = native(w); return { host: x.link.host, settle: x.settle }; }); });

describe("the port", () => {
  const w: World = { channels: [{ id: "1", name: "A", group: "G", days: 2 }], favorites: [], guide: {} };
  it("shows channels only once they and their lists are in", () => {
    const x = native(w);
    x.link.take(JSON.stringify({ t: "hello", language: "ru", prefs: null, last: null }));
    x.link.take(JSON.stringify({ t: "channels", from: 0, total: 1, list: [["1", "A", "", 2]] }));
    expect(x.link.host.data().loading).toBe(true);
    x.link.take(JSON.stringify({ t: "lists", categories: [], playlists: [], loading: false }));
    expect(x.link.host.data().channels).toHaveLength(1);
  });
  it("runs a recording's moment on by itself and stands still in a pause", async () => {
    vi.useFakeTimers();
    try {
      const x = native(w);
      const play = { phase: "playing" as const, id: "1", category: "~all", paused: false, archive: [1000, 9000, "P", 1] as ProgrammeRow };
      x.link.take(JSON.stringify({ t: "play", play, moment: 5000, at: Date.now() }));
      vi.advanceTimersByTime(700); expect(x.link.host.moment()).toBe(5700);
      x.link.take(JSON.stringify({ t: "play", play: { ...play, paused: true }, moment: 5700, at: Date.now() }));
      vi.advanceTimersByTime(700); expect(x.link.host.moment()).toBe(5700);
    } finally { vi.useRealTimers(); }
  });
  it("drops an answer to a question no longer asked", () => {
    const x = native(w); const got: string[] = [];
    x.link.host.details("1", { start: 1, stop: 2, title: "one" }, (d) => got.push(d.text!));
    x.link.host.details("1", { start: 3, stop: 4, title: "two" }, (d) => got.push(d.text!));
    x.link.take('{"t":"details","n":1,"text":"one"}'); x.link.take('{"t":"details","n":2,"text":"two"}');
    expect(got).toEqual(["two"]);
  });
});
