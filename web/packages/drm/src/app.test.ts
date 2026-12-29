import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { mount, type DrmApp } from "./app";
import { ALL, FAV, type DrmData, type DrmEvent, type DrmHost, type DrmPlay, type DrmProgramme } from "./contract";
import type { KeyName } from "./keys";
import { FIRST_LOOK } from "./prefs";
import { makeList } from "./list";
import { FakeElement, fakePage } from "./testing/page";

const HOUR = 3600000;
let page: ReturnType<typeof fakePage>;
let app: DrmApp | null = null;

/** A host that only remembers what it was told. */
function fake(n = 100, over: Partial<DrmHost> = {}) {
  const log: string[] = [];
  let on: Array<(e: DrmEvent) => void> = [];
  let play: DrmPlay = { phase: "idle", id: null, category: ALL, paused: false, archive: null };
  let prefs: string | null = null;
  let favs = [2];
  let data: DrmData;
  const make = () => { data = {
    channels: Array.from({ length: n }, (_, i) => ({ id: `c${i}`, name: `Channel ${i + 1}`, days: i % 2 ? 0 : 7 })),
    categories: [{ key: FAV, label: "Fav", items: favs }, { key: ALL, label: "All", items: null }, { key: "G", label: "Group", items: [4, 5, 6] }],
    playlists: [{ id: "p", name: "P", active: true }], loading: false,
  }; };
  make();
  const tell = (e: DrmEvent) => on.forEach((f) => f(e));
  const now = Date.now();
  const show = (i: number): DrmProgramme => ({ start: Math.floor(now / HOUR) * HOUR + i * HOUR, stop: Math.floor(now / HOUR) * HOUR + (i + 1) * HOUR, title: `Show ${i}`, archive: i <= 0 });
  const host: DrmHost = {
    data: () => data, play: () => play, moment: () => (play.archive ? play.archive.start + 600000 : Date.now()),
    on(f) { on.push(f); return () => { on = on.filter((x) => x !== f); }; },
    now: () => ({ now: show(0), next: show(1) }), want: () => undefined,
    day: (_id, done) => done([-3, -2, -1, 0, 1, 2].map(show)), details: (_i, _p, done) => done({ text: "Story" }),
    last: () => null,
    open(id, category) { log.push(`open ${id} ${category}`); play = { phase: "playing", id, category, paused: false, archive: null }; tell("play"); },
    openAt(id, at) { log.push(`at ${id} ${Math.round((at - now) / 60000)}`); play = { ...play, phase: "playing", id, archive: show(Math.floor((at - show(0).start) / HOUR)) }; tell("play"); return true; },
    live() { log.push("live"); play = { ...play, archive: null }; tell("play"); },
    pause(p) { log.push(`pause ${p}`); play = { ...play, paused: p }; tell("play"); },
    restart: () => { log.push("restart"); }, zoom: (done) => done("Zoomed"), tracks: (_k, done) => done([{ id: "1", label: "Eng", on: true }, { id: "2", label: "Rus", on: false }]),
    pickTrack: (k, id) => { log.push(`track ${k} ${id}`); }, picture: (b) => { log.push(b ? "box" : "full"); },
    favorite(id) { log.push(`fav ${id}`); favs = favs.concat([Number(id.slice(1))]); make(); tell("data"); },
    move: (k, id, b) => { log.push(`move ${k} ${id} ${b}`); }, moveCategory: (k, b) => { log.push(`moveCategory ${k} ${b}`); }, hide: (id) => { log.push(`hide ${id}`); }, hideCategory: (k) => { log.push(`hideCategory ${k}`); },
    grid: (ids, _a, _b, done) => ids.forEach((id) => done(id, [-3, -2, -1, 0, 1, 2, 3, 4, 5].map(show))),
    playlist: (id) => { log.push(`playlist ${id}`); }, reload: () => { log.push("reload"); }, loadPrefs: () => prefs, savePrefs: (s) => { prefs = s; },
    language: () => "en", colours: true, settings: (p) => { log.push(`settings ${p}`); }, leave: () => { log.push("leave"); }, exit: () => { log.push("exit"); },
    ready: () => { log.push("ready"); }, failed: (m) => { log.push(`failed ${m}`); }, ...over,
  };
  return { host, log, tell, set: (d: Partial<DrmData>) => { data = { ...data, ...d }; tell("data"); }, prefs: () => prefs };
}
const start = (h: DrmHost): FakeElement => { app = mount(page.body as unknown as HTMLElement, h); return page.body.children[page.body.children.length - 1] as FakeElement; };
const tap = (...keys: KeyName[]) => keys.forEach((k) => { app!.key(k, true, false); app!.key(k, false, false); });
const hold = (k: KeyName) => { app!.key(k, true, false); vi.advanceTimersByTime(1100); app!.key(k, false, false); };
const names = (r: FakeElement) => r.all("d-row").map((x) => x.all("d-name")[0]!.textContent);
const picked = (r: FakeElement) => r.all("pick").map((x) => x.all("d-name")[0]!.textContent)[0];
const title = (r: FakeElement) => (r.all("d-title")[0] ? r.all("d-title")[0]!.textContent : null);

beforeEach(() => {
  vi.useFakeTimers({ now: new Date(2026, 5, 10, 12, 30) });
  page = fakePage();
  vi.stubGlobal("requestAnimationFrame", (cb: () => void) => setTimeout(cb, 16));
  vi.stubGlobal("document", page.doc); vi.stubGlobal("window", page.win); vi.stubGlobal("Node", FakeElement);
});
afterEach(() => { app?.stop(); app = null; vi.unstubAllGlobals(); vi.useRealTimers(); });

describe("the remote", () => {
  it("opens with the list, plays what OK picks and shows its info", () => {
    const f = fake();
    const r = start(f.host);
    expect(f.log).toContain("ready");
    expect(title(r)).toBe("All · 100");
    tap("down", "down", "ok");
    expect(f.log).toContain("open c2 ~all");
    expect(title(r)).toBe(null);
    expect(r.all("d-b-name")[0]!.textContent).toContain("Channel 3");
    vi.advanceTimersByTime(6000);
    expect(r.all("d-bar")).toHaveLength(0);
  });
  it("plays under the list and returns to the first channel on Back, when OK is set to keep the list (#5975)", () => {
    const f = fake(100, { loadPrefs: () => '{"stay":true}' }), r = start(f.host);
    tap("ok"); expect(title(r)).toBe("All · 100"); // nothing played before: there is nothing to return to
    tap("ok"); expect(title(r)).toBe(null); // it plays already: the second OK is the whole screen
    tap("ok"); expect(title(r)).toBe("All · 100");
    tap("down", "down", "ok"); expect(title(r)).toBe("All · 100");
    tap("down", "ok"); expect(title(r)).toBe("All · 100");
    expect(f.log.filter((x) => x.startsWith("open"))).toEqual(["open c0 ~all", "open c2 ~all", "open c3 ~all"]);
    tap("back"); expect(title(r)).toBe(null);
    expect(f.host.play().id).toBe("c0");
    tap("ok", "down", "ok", "ok"); expect(title(r)).toBe(null);
    expect(f.host.play().id).toBe("c1"); // chosen: nothing to return to any more
    tap("ok", "back"); expect(f.host.play().id).toBe("c1");
  });
  it("returns to the recording the list was opened over", () => {
    const f = fake(100, { loadPrefs: () => '{"stay":true}' });
    start(f.host);
    tap("ok", "ok"); f.host.openAt("c0", Date.now() - 5400000, true); f.log.length = 0;
    tap("ok", "down", "ok", "back");
    expect(f.log.filter((x) => /^(open|at) /.test(x))).toEqual(["open c1 ~all", expect.stringMatching(/^at c0 -/)]);
  });
  it("shows as many channels as the app's own settings say, until another number is chosen here (#5976)", () => {
    let rows = 10; const f = fake(100, { rows: () => rows, text: () => 1.2 }), r = start(f.host);
    expect(names(r).filter((x) => x)).toHaveLength(10);
    rows = 15; f.tell("look"); expect(names(r).filter((x) => x)).toHaveLength(15); expect(JSON.parse(f.prefs()!)).toMatchObject({ lines: 15, rows: 15 });
    rows = 0; f.tell("look"); expect(JSON.parse(f.prefs()!)).toMatchObject({ lines: 16, rows: 0 });
  });
  it("turns pages with CH and steps round the ends", () => {
    const r = start(fake().host);
    tap("chDown"); expect(picked(r)).toBe("Channel 17");
    tap("1", "0", "0", "ok"); expect(picked(r)).toBe("Channel 100");
    tap("down"); expect(picked(r)).toBe("Channel 1");
  });
  it("leads from the first row up to the search and the guide, and Back returns to the list", () => {
    const f = fake(), r = start(f.host);
    tap("up"); expect(title(r)).toBe("Menu"); expect(picked(r)).toBe("Search");
    tap("up"); expect(picked(r)).toBe("TV guide");
    tap("back"); expect(title(r)).toBe("All · 100"); expect(picked(r)).toBe("Channel 1");
    tap("left"); expect(title(r)).toBe("Categories");
    while (picked(r) !== "Fav") tap("up");
    tap("up"); expect(title(r)).toBe("Menu"); expect(picked(r)).toBe("Search");
  });
  it("does not open the menu while up is held", () => {
    const r = start(fake().host);
    tap("down"); app!.key("up", true, false);
    for (let i = 0; i < 20; i++) { app!.key("up", true, true); vi.advanceTimersByTime(40); }
    expect(title(r)).toBe("All · 100"); expect(picked(r)).toBe("Channel 1");
  });
  it("leaves no empty room under the last row of any list, and fills no page twice on the way (#2.9.24)", () => {
    vi.stubGlobal("requestAnimationFrame", (cb: () => void) => setTimeout(cb, 0));
    const f = fake(100, { loadPrefs: () => JSON.stringify({ lines: 18 }) }), r = start(f.host);
    const box = (x: FakeElement): [number, number] => [parseFloat(x.style.top as string), parseFloat(x.style.height as string)];
    const shown = (): FakeElement[] => r.all("d-row").filter((x) => x.style.display !== "none");
    const ends = (what: string): void => {
      const high = parseFloat((r.all("d-list")[0] as FakeElement).style.height as string), rows = shown();
      const [t, h] = box(rows[rows.length - 1] as FakeElement);
      expect(Math.abs(t + h - high), what).toBeLessThanOrEqual(1); expect(box(rows[0] as FakeElement)[0], what).toBe(0);
      expect(rows[rows.length - 1]!.className, what).toContain("pick");
      for (let i = 1; i < rows.length; i++) { const [a, b] = box(rows[i - 1] as FakeElement); expect(a + b, what).toBe(box(rows[i] as FakeElement)[0]); }
    };
    tap("1", "0", "0", "ok"); ends("channels"); const last = names(r); expect(last[last.length - 1]).toBe("Channel 100");
    // Up through the same page: its rows do not move until the cursor leaves it.
    for (let i = 1; i < last.length; i++) { tap("up"); expect(names(r)).toEqual(last); }
    tap("up"); expect(names(r)).not.toEqual(last); expect(picked(r)).toBe(`Channel ${100 - last.length}`);
    f.host.open("c4", ALL); hold("back"); expect(title(r)).toBe("Settings");
    tap("up"); vi.advanceTimersByTime(200); ends("settings");
  });
  it("stops at the end while the key is held", () => {
    const r = start(fake(5).host);
    app!.key("down", true, false);
    for (let i = 0; i < 20; i++) { app!.key("down", true, true); vi.advanceTimersByTime(40); }
    expect(picked(r)).toBe("Channel 5");
  });
  it("walks the category with up and down over the picture", () => {
    const f = fake();
    start(f.host);
    f.host.open("c6", "G");
    tap("up"); expect(f.log[f.log.length - 1]).toBe("open c4 G");
    tap("down"); expect(f.log[f.log.length - 1]).toBe("open c6 G");
  });
  it("changes channels when the category it was opened from is empty or does not hold the channel (#5005)", () => {
    const f = fake();
    start(f.host);
    f.set({ categories: [{ key: FAV, label: "Fav", items: [] }, { key: ALL, label: "All", items: null }, { key: "G", label: "Group", items: [4, 5, 6] }] });
    const last = () => f.log[f.log.length - 1];
    f.host.open("c5", FAV);
    tap("up"); expect(last()).toBe("open c6 ~all");
    f.host.open("c5", FAV);
    tap("chDown"); expect(last()).toBe("open c4 ~all");
    f.host.open("c50", "G");
    tap("up"); expect(last()).toBe("open c51 ~all");
    f.host.open("c5", FAV);
    tap("9", "ok"); expect(last()).toBe("open c8 ~all");
  });
  it("changes channels with \"all channels\" taken off the categories", () => {
    const f = fake();
    const r = start(f.host);
    f.set({ categories: [{ key: FAV, label: "Fav", items: [] }], all: [4, 6, 8] });
    f.host.open("c6", ALL);
    tap("up"); expect(f.log[f.log.length - 1]).toBe("open c8 ~all");
    tap("ok"); expect(title(r)).toBe("Channels · 3"); expect(picked(r)).toBe("Channel 9");
  });
  it("opens all channels by OK after one of the watched last, and the favourites after a favourite (#5045)", () => {
    const f = fake();
    const r = start(f.host);
    f.set({ categories: [{ key: FAV, label: "Fav", items: [2, 9] }, { key: "~recent", label: "Recent", items: [30, 5] }, { key: ALL, label: "All", items: null }] });
    f.host.open("c30", "~recent");
    tap("ok"); expect(title(r)).toBe("All · 100"); expect(picked(r)).toBe("Channel 31");
    tap("back"); f.host.open("c9", FAV);
    tap("ok"); expect(title(r)).toBe("Fav · 2"); expect(picked(r)).toBe("Channel 10");
  });
  it("shows the description by one press, and says so when there is none (#5045)", () => {
    const f = fake();
    const r = start(f.host);
    f.host.open("c0", ALL);
    tap("right"); expect(r.all("d-story")[0]!.textContent).toContain("Story");
    tap("right"); expect(r.all("d-story")).toHaveLength(0);
    app!.stop();
    const g = fake(9, { details: () => undefined });
    const q = start(g.host);
    g.host.open("c0", ALL);
    tap("info"); vi.advanceTimersByTime(1600);
    expect(q.all("d-story")[0]!.textContent).toContain("No description");
  });
  it("makes the channel's info follow the app's size of windows (#5023)", () => {
    let popup = 1;
    const f = fake(9, { popup: () => popup });
    const r = start(f.host);
    f.host.open("c0", ALL);
    const size = () => parseFloat(r.all("d-bar")[0]!.style.fontSize || "0"), was = size();
    popup = 1.2; f.tell("look");
    expect(size()).toBeCloseTo(was * 1.2, 1);
  });
  it("has the settings on the first line of the menu, and the app's own on the first line there (#5022)", () => {
    const f = fake();
    start(f.host);
    tap("yellow", "ok", "ok");
    expect(f.log[f.log.length - 1]).toBe("settings all");
  });
  it("opens a channel's menu by a held OK: watch, favourite, move, hide (#5036, #5823)", () => {
    const f = fake();
    const r = start(f.host);
    f.host.open("c4", "G");
    tap("ok"); hold("ok"); expect(title(r)).toBe("Channel 5");
    expect(names(r)).toEqual(["Watch", "Add or remove favourite", "Programme", expect.any(String), "Move", "Hide", "Mini screen", expect.any(String), expect.any(String)]);
    expect(picked(r)).toBe("Watch"); tap("down", "ok"); expect(f.log).toContain("fav c4"); expect(title(r)).toBe("Group · 3");
    hold("ok"); tap("down", "down", "down", "down", "ok"); expect(title(r)).toBe("Move: Group"); expect(names(r)).toEqual(["Channel 5", "Channel 6", "Channel 7"]);
    tap("down"); expect(names(r)).toEqual(["Channel 6", "Channel 5", "Channel 7"]); expect(picked(r)).toBe("Channel 5");
    tap("ok"); expect(f.log).toContain("move G c4 c6"); expect(title(r)).toBe("Group · 3");
    hold("ok"); tap("down", "down", "down", "down", "ok", "down", "back"); expect(f.log.filter((x) => x.startsWith("move "))).toHaveLength(1);
    hold("ok"); tap("down", "down", "down", "down", "down", "ok"); expect(f.log.some((x) => x.startsWith("hide c"))).toBe(true);
  });
  it("turns the mini screen on and off from the menus, not from the settings alone (#5764)", () => {
    const f = fake(100, { loadPrefs: () => JSON.stringify({ picture: "full" }) }), r = start(f.host);
    let kept = ""; f.host.savePrefs = (x) => { kept = x; };
    f.host.open("c4", "G");
    tap("ok"); hold("ok"); tap("down", "down", "down", "down", "down", "down"); expect(picked(r)).toBe("Mini screen");
    tap("ok"); expect(JSON.parse(kept).picture).toBe("window"); expect(title(r)).toBe("Group · 3");
    tap("ok", "yellow"); while (picked(r) !== "Mini screen") tap("down");
    tap("ok"); expect(JSON.parse(kept).picture).toBe("full"); expect(title(r)).toBe("Group · 3");
  });
  it("does not offer to move a channel where the order is the playlist's", () => {
    const r = start(fake().host);
    hold("ok"); expect(names(r).join()).not.toContain("Move");
  });
  it("moves and hides a category by a held OK, the app's own ones stay", () => {
    const f = fake();
    const r = start(f.host);
    f.set({ categories: [{ key: FAV, label: "Fav", items: [2] }, { key: ALL, label: "All", items: null }, { key: "G", label: "Group", items: [4] }, { key: "H", label: "Home", items: [5] }] });
    tap("blue"); hold("ok"); expect(title(r)).not.toBe("All");
    tap("back", "back"); app!.stop();
    const q = start(f.host);
    tap("blue", "down", "down"); expect(picked(q)).toBe("Home");
    hold("ok"); expect(title(q)).toBe("Home"); tap("ok", "up", "ok"); expect(f.log).toContain("moveCategory H G");
    expect(title(q)).toBe("Categories");
    hold("ok"); tap("down", "ok"); expect(f.log.some((x) => x.startsWith("hideCategory"))).toBe(true);
  });
  it("gives OK and a held OK other jobs, and a held Back still opens the settings (#5045, #5052)", () => {
    const f = fake(100, { loadPrefs: () => JSON.stringify({ keys: { ok: "recents", okHold: "aspect", left: "aspect", right: "info", up: "programme", down: "recents" } }) });
    const r = start(f.host);
    f.host.open("c4", ALL);
    hold("ok"); expect(r.all("d-note")[0]!.textContent).toBe("Zoomed");
    tap("up"); expect(title(r)).toMatch(/^Programme/); tap("back");
    hold("back"); expect(title(r)).toBe("Settings"); expect(f.log).not.toContain("exit");
  });
  it("shows under every key what it does now, keeps the row after a change, and passes over the headings", () => {
    const f = fake(), r = start(f.host);
    let kept = ""; f.host.savePrefs = (x) => { kept = x; };
    f.host.open("c4", ALL);
    const under = (): string => r.all("pick")[0]!.all("d-sub")[0]!.textContent.trim();
    hold("back"); for (let i = 0; i < 30 && picked(r) !== "Remote buttons"; i++) tap("down");
    tap("ok"); expect(title(r)).toBe("Settings · Remote buttons"); expect(picked(r)).toBe("OK"); expect(under()).toBe("Channel list");
    tap("down"); expect(picked(r)).toBe("Red"); expect(under()).toBe("Programme");
    tap("ok", "down", "ok"); expect(picked(r)).toBe("Red"); expect(under()).not.toBe("Programme");
    expect(JSON.parse(kept).keys.red).toBeTruthy();
    tap("up", "up"); expect(picked(r)).toBe("Restore usual buttons");
    const seen: string[] = []; for (let i = 0; i < 40; i++) { tap("up"); seen.push(picked(r) || ""); }
    expect(seen).not.toContain("Short press"); expect(seen).not.toContain("Long press"); expect(seen).toContain("BACK");
  });
  it("gives a number only the room its own page needs, however long the list", () => {
    const f = fake(4134), r = start(f.host);
    const room = (): string => r.all("d-num")[0]!.style.width as string;
    const short = room(); tap("4", "1", "3", "4", "ok"); expect(picked(r)).toBe("Channel 4134");
    expect(parseFloat(short)).toBeLessThan(1.5); expect(parseFloat(room())).toBeGreaterThan(2.4);
  });
  it("marks a channel with records by the clock and the days, in the list and in the guide", () => {
    const f = fake(4), r = start(f.host), data = f.host.data();
    const days = data.channels.map((c) => (c.days > 0 ? String(c.days) : ""));
    expect(days.some((d) => d)).toBe(true);
    expect(r.all("d-row").slice(0, 4).map((x) => x.classList.contains("tagged"))).toEqual(days.map((d) => !!d));
    expect(r.all("d-mark").slice(0, 4).map((x) => (x.classList.contains("d-days") ? x.textContent : ""))).toEqual(days);
  });
  it("names only the keys this remote has", () => {
    const f = fake(100, { colours: false });
    const r = start(f.host);
    f.host.open("c4", ALL);
    tap("ok"); expect(r.all("k-red")).toHaveLength(0);
    tap("red", "back"); expect(r.all("k-red")).toHaveLength(1); expect(r.all("k-blue")).toHaveLength(0);
  });
  it("shows the guide as a table with only the cells of its window, and opens from it", () => {
    const f = fake();
    const r = start(f.host);
    f.host.open("c4", ALL);
    tap("guide"); vi.advanceTimersByTime(200);
    expect(title(r)).toBe("TV guide. All");
    const cells = r.all("d-cell").length, rows = r.all("d-g-row").length;
    expect(rows).toBeLessThanOrEqual(9); expect(cells).toBeLessThanOrEqual(rows * 4);
    const on = () => r.all("d-cell").filter((x) => x.className.includes("pick")).map((x) => x.textContent)[0];
    expect(on()).toBe("Show 0");
    f.tell("guide"); vi.advanceTimersByTime(70); expect(on()).toBe("Show 0"); vi.advanceTimersByTime(200); expect(on()).toBe("Show 0");
    tap("right"); expect(on()).toBe("Show 1"); tap("ok"); expect(title(r)).toMatch(/^TV guide/);
    tap("left", "left"); vi.advanceTimersByTime(200); expect(on()).toBe("Show -1");
    for (let i = 0; i < 40; i++) tap("down", "right"); expect(r.all("d-cell").length).toBeLessThanOrEqual(rows * 4);
    for (let i = 0; i < 40; i++) tap("up");
    for (let i = 0; i < 60 && on() !== "Show -2"; i++) { tap("left"); vi.advanceTimersByTime(200); }
    expect(on()).toBe("Show -2");
    tap("ok"); expect(f.log.some((x) => x.startsWith("at c4"))).toBe(true); expect(title(r)).toBe(null); expect(r.all("d-grid")).toHaveLength(0);
  });
  it("finds a channel by a part of its name", () => {
    const f = fake();
    const r = start(f.host);
    tap("yellow"); while (picked(r) !== "Search") tap("down"); tap("ok");
    const input = r.all("d-in")[0]! as FakeElement & { value: string };
    input.value = "NEL 77"; input.fire("input", {}); vi.advanceTimersByTime(300);
    expect(names(r)).toEqual(["Channel 77"]);
    tap("ok"); expect(f.log).toContain("open c76 ~all");
  });
  it("tunes by number, at once with OK", () => {
    const f = fake();
    start(f.host).all("d-digits");
    f.host.open("c0", ALL);
    tap("1", "2", "ok"); expect(f.log[f.log.length - 1]).toBe("open c11 ~all");
    tap("7"); vi.advanceTimersByTime(1700); expect(f.log[f.log.length - 1]).toBe("open c6 ~all");
  });
  it("goes categories, channels, programme, a recording, and back to live", () => {
    const f = fake();
    const r = start(f.host);
    tap("left"); expect(title(r)).toBe("Categories");
    tap("down", "ok"); expect(title(r)).toBe("Group · 3");
    tap("ok"); expect(f.log).toContain("open c4 G");
    tap("red"); expect(title(r)).toBe("Programme. Channel 5"); expect(picked(r)).toBe("Show 0");
    tap("up", "ok"); expect(f.log).toContain("at c4 -90");
    expect(title(r)).toBe(null);
    tap("back"); tap("back"); expect(f.log[f.log.length - 1]).toBe("live");
  });
  it("passes over the days of a programme with every key, and stands on a programme when none is on", () => {
    const at = new Date(2026, 5, 10, 1, 20).getTime(); vi.setSystemTime(at);
    const f = fake(), from = new Date(2026, 5, 8, 0, 0).getTime();
    const all = Array.from({ length: 72 }, (_, i): DrmProgramme => ({ start: from + i * HOUR, stop: from + (i + 1) * HOUR, title: `P${i}`, archive: from + i * HOUR <= at }));
    let list = all;
    f.host.day = (_id, done) => done(list);
    const r = start(f.host), seen: Array<string | undefined> = [];
    f.host.open("c4", ALL);
    const programme = (): void => { tap("red"); expect(title(r)).toMatch(/^Programme/); };
    programme(); expect(picked(r)).toBe("P49");
    tap("up"); expect(picked(r)).toBe("P48");
    tap("up"); expect(picked(r)).toBe("P47");
    tap("down"); expect(picked(r)).toBe("P48");
    // Every row up and round the end, then down again: a day is never under the cursor.
    for (let i = 0; i < 80; i++) { tap("up"); seen.push(picked(r)); }
    for (let i = 0; i < 80; i++) { tap("down"); seen.push(picked(r)); }
    for (let i = 0; i < 12; i++) { tap(i % 3 ? "chUp" : "chDown"); seen.push(picked(r)); }
    expect(seen.filter((x) => !x)).toEqual([]); expect(new Set(seen).size).toBe(72);
    // Held to the first row: the day over it stays in sight.
    vi.stubGlobal("requestAnimationFrame", (cb: () => void) => setTimeout(cb, 16));
    app!.key("up", true, false); for (let i = 0; i < 120; i++) { vi.advanceTimersByTime(40); app!.key("up", true, true); } app!.key("up", false, false); vi.advanceTimersByTime(500);
    expect(picked(r)).toBe("P0"); expect(r.all("head").length).toBeGreaterThan(0);
    tap("ok"); expect(f.log.filter((x) => x.indexOf("at c4") === 0)).toHaveLength(1);
    f.host.live(); list = all.slice(0, 5); programme(); expect(picked(r)).toBe("P0");
  });
  it("goes back from any list to the recording at its place, never to live (#5536)", () => {
    const f = fake(), r = start(f.host);
    f.host.open("c4", ALL); f.host.openAt("c4", Date.now() - 2 * HOUR, true);
    const was = f.host.play().archive, n = f.log.filter((x) => x === "live" || /^(open|at) /.test(x)).length;
    const way: KeyName[][] = [["ok", "back"], ["ok", "down", "down", "back"], ["ok", "left", "back", "back"], ["red", "up", "back"], ["ok", "red", "back", "back"]];
    way.forEach((keys) => { tap(...keys); expect(f.log[f.log.length - 1], keys.join()).toBe("full"); expect(f.host.play().archive, keys.join()).toBe(was); });
    expect(f.log.filter((x) => x === "live" || /^(open|at) /.test(x))).toHaveLength(n);
  });
  it("winds a recording: presses add up and are opened once", () => {
    const f = fake();
    start(f.host);
    f.host.open("c4", ALL); f.host.openAt("c4", Date.now() - 90 * 60000, true);
    f.log.length = 0;
    tap("right", "right", "up");
    expect(f.log).toEqual([]);
    vi.advanceTimersByTime(1400);
    expect(f.log).toHaveLength(1);
    expect(f.log[0]).toMatch(/^at c4 -/);
    f.log.length = 0;
    tap("left", "back"); vi.advanceTimersByTime(2000);
    expect(f.log).toEqual([]);
  });
  it("puts a channel into the favourites on a held OK where the viewer wants that, and does not open it", () => {
    const f = fake(100, { loadPrefs: () => JSON.stringify({ keys: { okHold: "addFav" } }) });
    start(f.host);
    app!.key("ok", true, false); vi.advanceTimersByTime(700); app!.key("ok", false, false);
    expect(f.log).toContain("fav c0");
    expect(f.log.some((x) => x.startsWith("open"))).toBe(false);
  });
  it("remembers another job for a key", () => {
    const f = fake();
    f.host.savePrefs(JSON.stringify({ keys: { up: "aspect" } }));
    const r = start(f.host);
    f.host.open("c0", ALL);
    tap("up");
    expect(r.all("d-note")[0]!.textContent).toBe("Zoomed");
  });
  it("leaves for SkMate from the menu and from the design's settings", () => {
    const f = fake();
    const r = start(f.host);
    f.host.open("c0", ALL);
    tap("left"); expect(title(r)).toBe("Menu");
    const steps = (word: string) => { for (let i = 0; i < 40 && picked(r) !== word; i++) tap("down"); };
    steps("Standard version"); tap("ok");
    expect(f.log).toContain("leave");
    steps("Settings"); tap("ok"); steps("Standard version"); f.log.length = 0; tap("ok");
    expect(f.log).toContain("leave");
  });
  it("goes from the picture to the list over it by Back, then closes it and asks about leaving", () => {
    const f = fake();
    const r = start(f.host);
    f.host.open("c4", ALL);
    vi.advanceTimersByTime(6000);
    tap("back"); expect(title(r)).toMatch(/^All · /); expect(picked(r)).toBe("Channel 5");
    vi.advanceTimersByTime(4000);
    tap("back"); expect(title(r)).toBeNull(); expect(f.log).not.toContain("exit");
    expect(r.all("d-note")).toHaveLength(1);
    // Not pressed again in time: the picture goes on, and Back is the list again.
    vi.advanceTimersByTime(4000);
    tap("back"); expect(title(r)).toMatch(/^All · /); expect(f.log).not.toContain("exit");
    tap("back", "back"); expect(f.log).toContain("exit");
  });
  it("only closes a list opened by OK, and gets out of an error into the list", () => {
    const f = fake();
    const r = start(f.host);
    const play = f.host.play;
    f.host.open("c4", ALL);
    tap("ok", "back"); expect(title(r)).toBeNull(); expect(r.all("d-note")).toHaveLength(0);
    f.host.play = () => ({ ...play(), phase: "failed", error: "No" }); f.tell("play");
    tap("back"); expect(title(r)).toMatch(/^All · /);
    expect(f.log).not.toContain("exit");
  });
  it("makes the letters of every list larger with the app's text size, over the picture too", () => {
    let size = 1;
    const f = fake(100, { text: () => size });
    const r = start(f.host);
    f.host.open("c4", ALL);
    const high = () => parseFloat(r.all("d-row")[0]!.style.fontSize || "0");
    for (const open of ["ok", "blue", "red", "green", "yellow"] as KeyName[]) {
      size = 1; f.tell("look"); tap(open); const usual = high();
      size = 1.1; f.tell("look"); const more = high();
      size = 1.4; f.tell("look"); expect(more).toBeGreaterThan(usual); expect(high()).toBeGreaterThan(more);
      tap("back");
    }
  });
  it("opens over a whole picture: the list in a column, and the look is written down for later versions", () => {
    const f = fake();
    const r = start(f.host);
    expect(f.log).not.toContain("box");
    expect(r.all("d-row")).toHaveLength(16); expect(r.all("d-back").length).toBeGreaterThan(0);
    expect(JSON.parse(f.prefs() as string)).toMatchObject({ picture: "full", side: "left", lines: 16 });
  });
  it("keeps the look of 2.9.20: the picture in a window, twenty-five rows, and more of them with smaller letters", () => {
    let size = 1;
    const f = fake(100, { text: () => size, loadPrefs: () => FIRST_LOOK });
    const r = start(f.host);
    expect(f.log).toContain("box");
    expect(r.all("d-row")).toHaveLength(25);
    size = 0.8; f.tell("look"); expect(r.all("d-row").length).toBeGreaterThan(25);
    size = 1.4; f.tell("look"); expect(r.all("d-row").length).toBeLessThan(20);
  });
  it("shows a row's description in the list's place on INFO and goes back to the same row", () => {
    const f = fake();
    const r = start(f.host);
    tap("down", "down", "info");
    expect(r.all("big")).toHaveLength(1); expect(r.all("d-row")).toHaveLength(0);
    expect(r.all("d-s-title")[0]!.textContent).toBe("Show 0");
    tap("down"); expect(r.all("big")).toHaveLength(1);
    tap("back"); expect(r.all("big")).toHaveLength(0); expect(picked(r)).toBe("Channel 3");
    tap("info", "info"); expect(picked(r)).toBe("Channel 3");
    tap("info", "red"); expect(title(r)).toMatch(/^Programme/); expect(r.all("big")).toHaveLength(0);
  });
  it("draws letters that reach far under the line a little smaller", () => {
    const f = fake();
    const r = start(f.host);
    expect(r.all("deep")).toHaveLength(0);
    f.set({ channels: [{ id: "c0", name: "ചാനൽ", days: 0 }, { id: "c1", name: "Channel", days: 0 }] });
    expect(r.all("deep")).toHaveLength(1);
  });
  it("asks before leaving: two Backs, or one held", () => {
    const f = fake();
    start(f.host);
    tap("back"); expect(f.log).not.toContain("exit");
    tap("back"); expect(f.log).toContain("exit");
    f.log.length = 0;
    app!.key("back", true, false); vi.advanceTimersByTime(1100);
    expect(f.log).toContain("exit");
  });
});

describe("what comes from the app", () => {
  it("starts with the last channel once the list is in", () => {
    const f = fake(10, { last: () => ({ id: "c5", category: "G" }) });
    f.set({ loading: true });
    const r = start(f.host);
    expect(f.log).not.toContain("open c5 G");
    f.set({ loading: false });
    expect(f.log).toContain("open c5 G");
    expect(title(r)).toBe(null);
  });
  it("gives way to a channel the app starts itself, but never closes a list in use", () => {
    const f = fake();
    let r = start(f.host);
    f.host.open("c1", ALL); expect(title(r)).toBe(null);
    app!.stop();
    const g = fake();
    r = start(g.host);
    tap("down"); g.host.open("c1", ALL);
    expect(title(r)).toBe("All · 100");
  });
  it("comes back to the bare picture for the key that called it: Back opens the list, the app is told when nothing is over it (#5413)", () => {
    const said: string[] = [];
    const f = fake(100, { again: true, picture: (b, open) => { said.push(`${b ? "box" : "full"} ${open}`); } });
    f.host.open("c7", ALL);
    f.log.length = 0;
    const r = start(f.host);
    expect(title(r)).toBe(null);
    expect(said).toEqual([]);
    tap("back");
    expect(title(r)).toBe("All · 100");
    expect(picked(r)).toBe("Channel 8");
    expect(said.pop()).toBe("full true");
    tap("back");
    expect(said.pop()).toBe("full false");
    expect(f.log.filter((x) => x.startsWith("open"))).toEqual([]);
    vi.advanceTimersByTime(20000);
    tap("info");
    expect(said.pop()).toBe("full true");
    tap("info");
    expect(said.pop()).toBe("full false");
  });
  it("keeps the cursor on its channel when the list changes", () => {
    const f = fake();
    const r = start(f.host);
    tap("down", "down");
    f.set({ channels: [{ id: "new", name: "New", days: 0 }].concat(f.host.data().channels.slice() as never) });
    expect(picked(r)).toBe("Channel 3");
  });
  it("hears nothing while a window of the app is open", () => {
    const r = start(fake().host);
    app!.suspend(true); tap("down"); app!.suspend(false);
    expect(picked(r)).toBe("Channel 1");
  });
  it("hands back to the ordinary design on a fault and leaves nothing behind", () => {
    const f = fake(10, { now: () => { throw new Error("boom"); } });
    start(f.host);
    expect(f.log.some((x) => x.startsWith("failed Error: boom"))).toBe(true);
    expect(page.body.children).toHaveLength(0);
    expect(page.head.children).toHaveLength(0);
    expect(page.win.heardBy("keydown") + page.win.heardBy("keyup") + page.win.heardBy("resize")).toBe(0);
  });
  it("draws one page of rows however long the list is", () => {
    const r = start(fake(10000).host);
    expect(r.all("d-row")).toHaveLength(16);
    tap("1", "0", "0", "0", "0", "ok"); expect(picked(r)).toBe("Channel 10000");
    expect(r.all("d-row").length).toBeLessThanOrEqual(16);
  });
});

describe("the marks of a row", () => {
  it("are written in one go when a page turns, and stay right", () => {
    const r = new FakeElement("div");
    const list = makeList(r as unknown as HTMLElement, (i, row) => { row.name = `n${i}`; if (i >= 4) { row.on = true; row.part = 0.5; row.days = 7; row.sub = "now"; } });
    list.size(4, 50, { x: 0, y: 0, w: 900, h: 200 }, true); list.set(12, 0, "", false);
    // Two pages lie on each other: the row is watched on the one it is seen on.
    const seen = (k: number) => r.all("d-row")[k]!.className.split(" ").sort();
    const boxes = r.children[0]!.children.filter((x) => x.className === "d-page").map((x) => x.children[1]!), writes = [0, 0];
    boxes.forEach((box, k) => { let own = box.className; Object.defineProperty(box, "className", { get: () => own, set: (v: string) => { own = v; writes[k]!++; } }); });
    list.move(5);
    expect(seen(1)).toEqual(["d-row", "on", "pick", "tagged", "wide"]);
    list.move(8);
    expect(seen(1)).toEqual(["d-row", "on", "tagged", "wide"]);
    expect(Math.max(...writes)).toBeLessThanOrEqual(3);
  });
});
describe("a page that turns", () => {
  const setup = () => {
    const frames: Array<() => void> = [];
    vi.stubGlobal("requestAnimationFrame", (cb: () => void) => frames.push(cb));
    const r = new FakeElement("div");
    const wrote: number[] = [];
    const list = makeList(r as unknown as HTMLElement, (i, row) => { wrote.push(i); row.name = `n${i}`; row.logo = `l${i}`; });
    list.size(18, 900 / 18, { x: 0, y: 0, w: 900, h: 900 }, true); list.set(100, 17, "", false);
    return { list, wrote, names: () => r.all("d-name").map((e) => e.textContent), logos: () => r.all("d-logo")[0]!.style.backgroundImage, draw: () => { while (frames.length) frames.shift()!(); } };
  };
  const page = (from: number): string[] => Array.from({ length: 18 }, (_, i) => `n${from + i}`);
  it("is never seen half written, ready or not", () => {
    const { list, names, draw } = setup();
    list.move(18, true); expect(names()).toEqual(page(18));
    draw(); expect(names()).toEqual(page(18));
    list.move(17, true); expect(names()).toEqual(page(0));
  });
  it("is written before the cursor comes to it, the way the cursor goes", () => {
    const { list, wrote, draw } = setup();
    list.move(15); list.move(16); draw(); wrote.length = 0;
    list.move(17); draw(); list.move(18); expect(wrote).toEqual([]);
    draw(); expect(wrote).toEqual(Array.from({ length: 18 }, (_, i) => 36 + i));
    wrote.length = 0; list.move(19); list.move(18); draw(); expect(wrote[0]).toBe(0); expect(wrote).toHaveLength(18);
  });
  it("is written again after the programmes came in", () => {
    const { list, wrote, draw } = setup();
    list.move(15); list.move(16); draw(); list.refresh(); wrote.length = 0;
    list.move(18); expect(wrote).toEqual(Array.from({ length: 18 }, (_, i) => 18 + i));
  });
  it("turns with its logos after a rest, and asks for no more until the key is let go", () => {
    const { list, logos, draw } = setup();
    vi.advanceTimersByTime(200); expect(logos()).toBe('url("l0")'); draw();
    list.move(18, true); expect(logos()).toBe('url("l18")');
    for (let i = 36; i < 60; i++) { list.move(i, true); draw(); vi.advanceTimersByTime(40); expect(logos()).toBe("none"); }
    vi.advanceTimersByTime(200); expect(logos()).toBe('url("l54")');
  });
  it("gives way to a jump", () => {
    const { list, names, draw } = setup();
    list.move(18, true); list.move(40); expect(names()).toEqual(page(36));
    draw(); expect(names()).toEqual(page(36));
  });
});

describe("a page over the winding", () => {
  it("takes the info's place at once", () => {
    const f = fake();
    const r = start(f.host);
    tap("ok");
    f.host.openAt("c0", Date.now() - HOUR, true);
    tap("left");
    expect(r.all("d-bar").length).toBe(1);
    tap("yellow");
    expect(r.all("d-panel").length).toBe(1);
    expect(r.all("d-bar").length).toBe(0);
  });
});
