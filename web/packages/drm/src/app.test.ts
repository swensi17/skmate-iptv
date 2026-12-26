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
    playlist: (id) => { log.push(`playlist ${id}`); }, reload: () => { log.push("reload"); }, loadPrefs: () => prefs, savePrefs: (s) => { prefs = s; },
    language: () => "en", colours: true, settings: (p) => { log.push(`settings ${p}`); }, leave: () => { log.push("leave"); }, exit: () => { log.push("exit"); },
    ready: () => { log.push("ready"); }, failed: (m) => { log.push(`failed ${m}`); }, ...over,
  };
  return { host, log, tell, set: (d: Partial<DrmData>) => { data = { ...data, ...d }; tell("data"); }, prefs: () => prefs };
}
const start = (h: DrmHost): FakeElement => { app = mount(page.body as unknown as HTMLElement, h); return page.body.children[page.body.children.length - 1] as FakeElement; };
const tap = (...keys: KeyName[]) => keys.forEach((k) => { app!.key(k, true, false); app!.key(k, false, false); });
const picked = (r: FakeElement) => r.all("pick").map((x) => x.all("d-name")[0]!.textContent)[0];
const title = (r: FakeElement) => (r.all("d-title")[0] ? r.all("d-title")[0]!.textContent : null);

beforeEach(() => {
  vi.useFakeTimers({ now: new Date(2026, 5, 10, 12, 30) });
  page = fakePage();
  vi.stubGlobal("document", page.doc); vi.stubGlobal("window", page.win); vi.stubGlobal("Node", FakeElement);
});
afterEach(() => { app?.stop(); app = null; vi.unstubAllGlobals(); vi.useRealTimers(); });

describe("the remote", () => {
  it("opens with the list, plays what OK picks and shows its info", () => {
    const f = fake();
    const r = start(f.host);
    expect(f.log).toContain("ready");
    expect(title(r)).toBe("Channels. Category: All");
    tap("down", "down", "ok");
    expect(f.log).toContain("open c2 ~all");
    expect(title(r)).toBe(null);
    expect(r.all("d-b-name")[0]!.textContent).toContain("Channel 3");
    vi.advanceTimersByTime(6000);
    expect(r.all("d-bar")).toHaveLength(0);
  });
  it("turns pages with CH and steps round the ends", () => {
    const r = start(fake().host);
    tap("chDown"); expect(picked(r)).toBe("Channel 17");
    tap("chUp", "up"); expect(picked(r)).toBe("Channel 100");
    tap("down"); expect(picked(r)).toBe("Channel 1");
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
    tap("ok"); expect(title(r)).toBe("Channels"); expect(picked(r)).toBe("Channel 9");
  });
  it("opens all channels by OK after one of the watched last, and the favourites after a favourite (#5045)", () => {
    const f = fake();
    const r = start(f.host);
    f.set({ categories: [{ key: FAV, label: "Fav", items: [2, 9] }, { key: "~recent", label: "Recent", items: [30, 5] }, { key: ALL, label: "All", items: null }] });
    f.host.open("c30", "~recent");
    tap("ok"); expect(title(r)).toBe("Channels. Category: All"); expect(picked(r)).toBe("Channel 31");
    tap("back"); f.host.open("c9", FAV);
    tap("ok"); expect(title(r)).toBe("Channels. Category: Fav"); expect(picked(r)).toBe("Channel 10");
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
    tap("down", "ok"); expect(title(r)).toBe("Channels. Category: Group");
    tap("ok"); expect(f.log).toContain("open c4 G");
    tap("red"); expect(title(r)).toBe("Programme. Channel 5"); expect(picked(r)).toBe("Show 0");
    tap("up", "ok"); expect(f.log).toContain("at c4 -90");
    expect(title(r)).toBe(null);
    tap("back"); tap("back"); expect(f.log[f.log.length - 1]).toBe("live");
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
  it("puts a channel into the favourites on a held OK and does not open it", () => {
    const f = fake();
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
    steps("SkMate design"); tap("ok");
    expect(f.log).toContain("leave");
    steps("Settings"); tap("ok"); steps("SkMate design"); f.log.length = 0; tap("ok");
    expect(f.log).toContain("leave");
  });
  it("goes from the picture to the list over it by Back, then closes it and asks about leaving", () => {
    const f = fake();
    const r = start(f.host);
    f.host.open("c4", ALL);
    vi.advanceTimersByTime(6000);
    tap("back"); expect(title(r)).toMatch(/^Channel/); expect(picked(r)).toBe("Channel 5");
    vi.advanceTimersByTime(4000);
    tap("back"); expect(title(r)).toBeNull(); expect(f.log).not.toContain("exit");
    expect(r.all("d-note")).toHaveLength(1);
    // Not pressed again in time: the picture goes on, and Back is the list again.
    vi.advanceTimersByTime(4000);
    tap("back"); expect(title(r)).toMatch(/^Channel/); expect(f.log).not.toContain("exit");
    tap("back", "back"); expect(f.log).toContain("exit");
  });
  it("only closes a list opened by OK, and gets out of an error into the list", () => {
    const f = fake();
    const r = start(f.host);
    const play = f.host.play;
    f.host.open("c4", ALL);
    tap("ok", "back"); expect(title(r)).toBeNull(); expect(r.all("d-note")).toHaveLength(0);
    f.host.play = () => ({ ...play(), phase: "failed", error: "No" }); f.tell("play");
    tap("back"); expect(title(r)).toMatch(/^Channel/);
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
    expect(title(r)).toBe("Channels. Category: All");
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
    tap("up"); expect(picked(r)).toBe("Channel 10000");
    expect(r.all("d-row").length).toBeLessThanOrEqual(16);
  });
});

describe("a page turned by a held key", () => {
  const setup = () => {
    const frames: Array<() => void> = [];
    vi.stubGlobal("requestAnimationFrame", (cb: () => void) => frames.push(cb));
    const r = new FakeElement("div");
    const list = makeList(r as unknown as HTMLElement, (i, row) => { row.name = `n${i}`; row.logo = `l${i}`; });
    list.size(18, 900 / 18, { x: 0, y: 0, w: 900, h: 900 }, true); list.set(100, 17, "", false);
    return { list, names: () => r.all("d-name").map((e) => e.textContent), logos: () => r.all("d-logo")[0]!.style.backgroundImage, draw: () => { while (frames.length) frames.shift()!(); } };
  };
  it("is written over a few frames, the cursor's end first", () => {
    const { list, names, draw } = setup();
    list.move(18, true);
    expect([names()[0], names()[17]]).toEqual(["n18", "n17"]);
    draw();
    expect(names()).toEqual(Array.from({ length: 18 }, (_, i) => `n${18 + i}`));
    list.move(17, true);
    expect([names()[0], names()[17]]).toEqual(["n18", "n17"]);
  });
  it("asks for no logo until the key is let go", () => {
    const { list, logos } = setup();
    vi.advanceTimersByTime(200); expect(logos()).toBe('url("l0")');
    for (let i = 18; i < 60; i++) { list.move(i, true); vi.advanceTimersByTime(40); expect(logos()).toBe("none"); }
    vi.advanceTimersByTime(200); expect(logos()).toBe('url("l54")');
  });
  it("gives way to the next page, and a single press writes it whole", () => {
    const { list, names, draw } = setup();
    list.move(18, true); list.move(40);
    expect(names()[17]).toBe("n53");
    draw();
    expect([names()[0], names()[17]]).toEqual(["n36", "n53"]);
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
