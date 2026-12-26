import { expect, it } from "vitest";
import { ALL, FAV, type DrmData, type DrmEvent, type DrmHost, type DrmProgramme } from "../contract";

const HOUR = 3600000;
/** What every executor is given: four channels, two of them with an archive, one in the favourites. */
export interface World {
  channels: Array<{ id: string; name: string; group: string; days: number }>;
  favorites: string[];
  /** [channel id] -> programmes an hour long, from a day ago to a day ahead. */
  guide: Record<string, DrmProgramme[]>;
}
export function world(now: number): World {
  const first = Math.floor(now / HOUR) * HOUR - 24 * HOUR;
  const day = (n: string): DrmProgramme[] => Array.from({ length: 48 }, (_, i) => ({ start: first + i * HOUR, stop: first + (i + 1) * HOUR, title: `${n} ${i % 5}` }));
  return {
    channels: [
      { id: "a", name: "Alpha", group: "News", days: 7 }, { id: "b", name: "Beta", group: "News", days: 0 },
      { id: "c", name: "Gamma", group: "Films", days: 3 }, { id: "d", name: "Delta", group: "Films", days: 0 },
    ],
    favorites: ["c"],
    guide: { a: day("A"), c: day("C") },
  };
}
export interface Made { host: DrmHost; /** Lets what was asked for come in. */ settle(): Promise<void> }

const names = (d: DrmData, key: string): string[] => {
  const c = d.categories.filter((x) => x.key === key)[0];
  return !c ? [] : c.items ? c.items.map((i) => (d.channels[i] as { name: string }).name) : d.channels.map((x) => x.name);
};

/** The one set of checks both executors pass: what the design may count on, whoever answers it. */
export function contractTests(make: (w: World) => Promise<Made>): void {
  const start = async () => { const now = Date.now(); const w = world(now); const m = await make(w); await m.settle(); return { now, w, ...m }; };

  it("gives the channels in their order and the categories as places in them", async () => {
    const { host } = await start();
    const d = host.data();
    expect(d.channels.map((c) => [c.id, c.name, c.days])).toEqual([["a", "Alpha", 7], ["b", "Beta", 0], ["c", "Gamma", 3], ["d", "Delta", 0]]);
    expect(names(d, ALL)).toEqual(["Alpha", "Beta", "Gamma", "Delta"]);
    expect(names(d, FAV)).toEqual(["Gamma"]);
    expect(names(d, "News")).toEqual(["Alpha", "Beta"]);
    expect(d.loading).toBe(false);
    expect(d.playlists.filter((p) => p.active)).toHaveLength(1);
  });
  it("answers the same list until something changed", async () => {
    const { host } = await start();
    expect(host.data()).toBe(host.data());
  });
  it("plays nothing at first, then what was opened, with its category", async () => {
    const { host, settle } = await start();
    expect(host.play()).toMatchObject({ phase: "idle", id: null, archive: null });
    const told: DrmEvent[] = [];
    host.on((e) => told.push(e));
    host.open("b", "News");
    await settle();
    expect(host.play()).toMatchObject({ id: "b", category: "News", archive: null });
    expect(told).toContain("play");
    expect(Math.abs(host.moment() - Date.now())).toBeLessThan(5000);
  });
  it("opens a recording at its moment and goes back to live", async () => {
    const { host, now, settle } = await start();
    const at = now - 5 * HOUR;
    host.open("a", ALL);
    await settle();
    expect(host.openAt("a", at, true)).toBe(true);
    await settle();
    const p = host.play();
    expect(p.id).toBe("a");
    expect(p.archive && p.archive.start <= at && at < p.archive.stop).toBe(true);
    expect(Math.abs(host.moment() - at)).toBeLessThan(5000);
    host.live();
    await settle();
    expect(host.play()).toMatchObject({ id: "a", archive: null });
  });
  it("refuses a recording where the channel keeps none", async () => {
    const { host, now, settle } = await start();
    expect(host.openAt("b", now - HOUR, true)).toBe(false);
    expect(host.openAt("c", now - 10 * 24 * HOUR, true)).toBe(false);
    await settle();
    expect(host.play().id).toBe(null);
  });
  it("puts a channel into the favourites and takes it out", async () => {
    const { host, settle } = await start();
    let told = 0;
    host.on((e) => { if (e === "data") told++; });
    host.favorite("a");
    await settle();
    expect(names(host.data(), FAV).sort()).toEqual(["Alpha", "Gamma"]);
    host.favorite("c");
    await settle();
    expect(names(host.data(), FAV)).toEqual(["Alpha"]);
    expect(told).toBeGreaterThan(0);
  });
  it("puts a channel and a category where the viewer did, and hides them", async () => {
    const { host, settle } = await start();
    const own = (): string[] => host.data().categories.map((c) => c.key).filter((k) => k.charAt(0) !== "~");
    const was = own(), last = was[was.length - 1] as string;
    host.move("News", "b", "a"); await settle();
    expect(names(host.data(), "News")).toEqual(["Beta", "Alpha"]);
    host.move("News", "b", null); await settle();
    expect(names(host.data(), "News")).toEqual(["Alpha", "Beta"]);
    host.moveCategory(last, was[0] as string); await settle();
    expect(own()).toEqual([last].concat(was.slice(0, -1)));
    host.hideCategory("Films"); await settle();
    expect(own()).toEqual(["News"]);
    host.hide("b"); await settle();
    expect(names(host.data(), "News")).toEqual(["Alpha"]);
  });
  it("gives the programmes of several channels between two moments", async () => {
    const { host, settle, now } = await start();
    const got: Record<string, readonly DrmProgramme[]> = {};
    host.grid(["a", "b"], now, now + 2 * HOUR, (id, l) => { got[id] = l; });
    await settle();
    expect(got["b"]).toEqual([]);
    const a = got["a"] as readonly DrmProgramme[];
    expect(a.length).toBeGreaterThanOrEqual(2); expect(a.length).toBeLessThanOrEqual(3);
    a.forEach((p) => expect(p.stop > now && p.start < now + 2 * HOUR).toBe(true));
  });
  it("knows what is on now for the rows asked about", async () => {
    const { host, settle } = await start();
    host.want(["a", "b"]);
    await settle();
    const n = host.now("a");
    expect(n && n.now && n.now.start <= Date.now() && Date.now() < n.now.stop).toBe(true);
    expect(n && n.next && n.now && n.next.start).toBe(n && n.now && n.now.stop);
    expect((host.now("b") || { now: null }).now).toBe(null);
  });
  it("gives a channel's programme oldest first and says what can be watched again", async () => {
    const { host, settle, now } = await start();
    let list: readonly DrmProgramme[] = [];
    host.day("a", (l) => { list = l; });
    await settle();
    expect(list.length).toBeGreaterThan(30);
    for (let i = 1; i < list.length; i++) expect((list[i] as DrmProgramme).start).toBeGreaterThanOrEqual((list[i - 1] as DrmProgramme).start);
    list.forEach((p) => expect(!!p.archive).toBe(p.start <= now));
    let none: readonly DrmProgramme[] | null = null;
    host.day("b", (l) => { none = l; });
    await settle();
    expect(none).toEqual([]);
  });
  it("keeps the design's settings", async () => {
    const { host } = await start();
    host.savePrefs('{"lines":22}');
    expect(host.loadPrefs()).toBe('{"lines":22}');
  });
  it("stops telling the one who left", async () => {
    const { host, settle } = await start();
    let told = 0;
    host.on(() => { told++; })();
    host.open("b", ALL);
    await settle();
    expect(told).toBe(0);
  });
}
