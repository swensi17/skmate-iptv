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
  let order = w.channels.map((c) => c.id), groups = ["News", "Films"];
  const gone = new Set<string>();
  const places = (f: (c: World["channels"][0]) => boolean) => order.filter((x) => !gone.has(x)).map((x) => w.channels.findIndex((c) => c.id === x)).filter((i) => f(w.channels[i]!));
  const before = (l: string[], x: string, b: string | null) => { const o = l.filter((y) => y !== x); o.splice(b === null ? o.length : o.indexOf(b), 0, x); return o; };
  const lists = () => say({ t: "lists", loading: false, playlists: [{ id: "p", name: "P", active: true }], categories: [
    { key: "~fav", label: "Fav", items: places((c) => favs.has(c.id)) }, { key: "~all", label: "All", items: null },
    ...groups.map((g) => ({ key: g, label: g, items: places((c) => c.group === g) }))] });
  let id: string | null = null, category = "~all";
  const play = (archive: ProgrammeRow | null, moment: number) => say({ t: "play", play: { phase: "playing", id, category, paused: false, archive }, moment, at: Date.now() });
  const hear = (text: string) => {
    const m = JSON.parse(text) as ToApp; got.push(m);
    if (m.t === "open") { id = m.id; category = m.category; play(null, Date.now()); }
    if (m.t === "openAt") { id = m.id; play(row(w.guide[m.id]!.find((p) => p.start <= m.at && m.at < p.stop)), m.at); }
    if (m.t === "live") play(null, Date.now());
    if (m.t === "favorite") { if (!favs.delete(m.id)) favs.add(m.id); lists(); }
    if (m.t === "move") { order = before(order, m.id, m.before); lists(); }
    if (m.t === "moveCategory") { groups = before(groups, m.key, m.before); lists(); }
    if (m.t === "hide") { gone.add(m.id); lists(); }
    if (m.t === "hideCategory") { groups = groups.filter((g) => g !== m.key); lists(); }
    if (m.t === "grid") m.ids.forEach((x) => say({ t: "grid", n: m.n, id: x, list: (w.guide[x] ?? []).filter((p) => p.stop > m.from && p.start < m.to).map((p) => row(p)!) }));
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
  it("knows what plays before it is greeted when it takes the place of a page put away", () => {
    const seen: Array<string | null> = [];
    const link = makeAndroidHost(() => undefined, { key: () => undefined, suspend: () => undefined, hello: () => { seen.push(link.host.play().id, String(link.host.again)); } });
    link.take(JSON.stringify({ t: "play", play: { phase: "playing", id: "1", category: "~all", paused: false, archive: null }, moment: 1, at: 1 }));
    link.take(JSON.stringify({ t: "hello", language: "ru", prefs: null, last: null, again: true }));
    expect(seen).toEqual(["1", "true"]);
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
