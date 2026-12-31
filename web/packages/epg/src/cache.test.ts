import { describe, expect, it, vi } from "vitest";
import type { Channel } from "@skmate/core";
import { BLOCK_MS, DAY_MS, GuideCache, GuideWriter, MEMORY_PAST_MS, clearStoredGuide, copyGuide, readGuideMeta, type GuideMeta } from "./cache";
import { MemoryKv, type GuideKv, type KeyRange } from "./kv";
import { GuideData } from "./store";
import { syncGuides } from "./sync";

const H = 3_600_000;
const now = Date.UTC(2026, 10, 26, 10, 20);
const stamp = (ms: number) => new Date(ms).toISOString().replace(/[-:T]|\..*/g, "") + " +0000";

/** [channels] guide channels, a programme every hour from a day back to [days] ahead. */
function guide(channels: number, days: number): string {
  const out = ["<tv>"];
  for (let c = 0; c < channels; c++) out.push(`<channel id="g${c}"><display-name>Канал ${c}</display-name></channel>`);
  const first = Math.floor(now / H) * H - DAY_MS;
  for (let c = 0; c < channels; c++) {
    for (let t = first; t < now + days * DAY_MS; t += H) {
      out.push(`<programme start="${stamp(t)}" stop="${stamp(t + H)}" channel="g${c}"><title>П ${c} ${new Date(t).getUTCHours()}</title><desc>Описание ${c} ${t}</desc></programme>`);
    }
  }
  out.push("</tv>");
  return out.join("");
}

const chans = (n: number): Channel[] => Array.from({ length: n }, (_, i) => ({ id: String(i), name: `Канал ${i}`, url: "u", group: "", tvgId: `g${i}` }));

async function stored(kv: GuideKv, channels: number, days: number, keepDays = days): Promise<GuideMeta> {
  const writer = new GuideWriter(kv, "p1", 1000);
  const { data } = await syncGuides({
    sources: [{ id: "s", name: "s", url: "http://x/g.xml" }], channels: chans(channels), now,
    open: async () => new Response(guide(channels, days)), aheadMs: keepDays * DAY_MS, pastMs: 6 * H, sink: writer,
  });
  return writer.commit(data.links, data.logos, now, keepDays);
}

describe("the guide kept in storage", () => {
  it("keeps every day chosen, and holds in memory only what is on and the hours asked for", async () => {
    const kv = new MemoryKv();
    const meta = await stored(kv, 20, 8, 7);
    expect(meta.ids).toHaveLength(20);
    expect(meta.until).toBeGreaterThanOrEqual(now + 7 * DAY_MS - H); // a week ahead, not half a day
    expect(meta.until).toBeLessThanOrEqual(now + 7 * DAY_MS + H); // and no more than the days kept
    const cache = new GuideCache(kv, "p1", meta, 0, 7);
    await cache.ensure([[now - MEMORY_PAST_MS, now + 6 * H]], now);
    let data = cache.snapshot(now);
    expect(data.nowNext("3", now).now?.title).toBe("П 3 10");
    expect(data.horizon).toBeGreaterThanOrEqual(now + 7 * DAY_MS - H);
    const first = cache.inMemory;
    expect(first).toBeLessThan(20 * 24); // well under a day per channel
    // The grid scrolled to day six: that day comes in, the rest of the week stays on disk.
    const day6 = now + 6 * DAY_MS;
    await cache.ensure([[now - MEMORY_PAST_MS, now + 6 * H], [day6, day6 + 4 * H]], now);
    data = cache.snapshot(now);
    expect(data.of("5").some((p) => p.start <= day6 && day6 < p.stop)).toBe(true);
    expect(data.of("5").some((p) => p.start === now + 3 * DAY_MS)).toBe(false);
    expect(data.stored("5")).toBe(true);
    expect(data.stored("999")).toBe(false);
    // Back to now: day six leaves memory again.
    expect(await cache.ensure([[now - MEMORY_PAST_MS, now + 6 * H]], now)).toBe(true);
    cache.snapshot(now);
    expect(cache.inMemory).toBe(first);
  });

  it("joins a channel's hours only when it is looked at, and keeps its list while they stay the same", async () => {
    const kv = new MemoryKv();
    const cache = new GuideCache(kv, "p1", await stored(kv, 20, 8, 7));
    const base: [number, number] = [now - MEMORY_PAST_MS, now + 30 * H], far = now + 5 * DAY_MS;
    await cache.ensure([base], now);
    const sorts = vi.spyOn(Array.prototype, "concat");
    const data = cache.snapshot(now);
    expect(sorts).not.toHaveBeenCalled();
    sorts.mockRestore();
    const list = data.of("4");
    expect(list.length).toBeGreaterThan(30);
    expect(list.every((p, i) => i === 0 || p.start > (list[i - 1] as { start: number }).start)).toBe(true);
    expect(data.of("4")).toBe(list);
    expect(cache.snapshot(now).of("4")).toBe(list); // nothing new: the very list, its row is not drawn anew
    await cache.ensure([base, [far, far + 4 * H]], now);
    const next = cache.snapshot(now);
    expect(next.of("4").length).toBeGreaterThan(list.length);
    expect(data.of("5").some((p) => p.start > now + 4 * DAY_MS)).toBe(false); // the guide taken before is as it was
    expect(next.storedKey).toBe(data.storedKey);
    expect(next.links).toBe(data.links);
    expect(next.programmes.size).toBe(20);
    expect(next.programmeCount).toBe(cache.inMemory);
    expect(next.of("999")).toBe(next.of("998"));
  });

  it("looks for descriptions again when hours near now came in, not for a later day of the grid", async () => {
    const kv = new MemoryKv();
    const cache = new GuideCache(kv, "p1", await stored(kv, 3, 8, 7));
    const base: [number, number] = [now - MEMORY_PAST_MS, now + 30 * H], far = now + 5 * DAY_MS;
    await cache.ensure([base], now);
    expect(cache.nearStale).toBe(true);
    await cache.refreshNear(now);
    await cache.ensure([base, [far, far + 4 * H]], now);
    expect(cache.nearStale).toBe(false);
    expect(cache.snapshot(now).nowNext("2", now).now?.desc).toBeDefined();
    await cache.ensure([[far, far + 4 * H]], now);
    await cache.ensure([base], now);
    expect(cache.nearStale).toBe(true);
    await cache.refreshNear(now);
    await cache.setShift(60);
    expect(cache.nearStale).toBe(true);
  });

  it("gives the description to the programme shown when two downloads' batches hold it twice", async () => {
    const kv = new MemoryKv();
    const w = new GuideWriter(kv, "p", 5), p = { start: now, stop: now + H, title: "A", desc: "О чём" };
    w.add("a", p); await w.flush(); w.add("a", p);
    const cache = new GuideCache(kv, "p", await w.commit(new Map([["1", "a"]]), new Map(), now, 7));
    await cache.ensure([[now, now + 3 * H]], now);
    await cache.refreshNear(now);
    expect(cache.snapshot(now).of("1").map((x) => x.desc)).toEqual(["О чём"]);
  });

  it("reads one channel's whole programme and keeps none of it: the archive's days of the other channels stay on disk (#5413)", async () => {
    const kv = new MemoryKv();
    const cache = new GuideCache(kv, "p1", await stored(kv, 20, 3), 60);
    await cache.ensure([[now - MEMORY_PAST_MS, now + 6 * H]], now);
    const data = cache.snapshot(now), held = cache.inMemory;
    const list = await cache.channel("g7", now);
    expect(list[0]!.stop).toBeGreaterThan(now - 6 * H);
    expect(list[0]!.stop).toBeLessThanOrEqual(now - 4 * H); // as far back as is stored, moved by the shift
    expect(list[list.length - 1]!.start).toBeGreaterThan(now + 2 * DAY_MS);
    expect(list.every((p, i) => p.title.startsWith("П 7 ") && (i === 0 || p.start > list[i - 1]!.start))).toBe(true);
    expect(list.filter((p) => data.of("7").some((q) => q.start === p.start))).toHaveLength(data.of("7").length);
    const clock = vi.spyOn(Date, "now").mockReturnValue(now);
    expect(await data.whole("7")).toEqual(list);
    clock.mockRestore();
    expect(await data.whole("none")).toEqual([]);
    expect(await cache.ensure([[now - MEMORY_PAST_MS, now + 6 * H]], now)).toBe(false);
    cache.snapshot(now);
    expect(cache.inMemory).toBe(held);
  });

  it("tells a hole in the guide from hours not read in yet", async () => {
    const kv = new MemoryKv();
    const cache = new GuideCache(kv, "p1", await stored(kv, 2, 2));
    await cache.ensure([[now - H, now + H]], now);
    const gone = now - 4 * DAY_MS; // the guide begins a day back
    expect(cache.snapshot(now).loaded(gone, gone + DAY_MS)).toBe(false);
    expect(await cache.ensure([[now - H, now + H], [gone, gone + DAY_MS]], now)).toBe(true); // nothing came in, yet it is known now
    expect(cache.snapshot(now).loaded(gone, gone + DAY_MS)).toBe(true);
  });

  it("is sorted and has no programme twice, also where two downloads' batches meet", async () => {
    const kv = new MemoryKv();
    const w = new GuideWriter(kv, "p", 5);
    w.add("a", { start: now + H, stop: now + 2 * H, title: "B" });
    await w.flush();
    w.add("a", { start: now, stop: now + H, title: "A" });
    w.add("a", { start: now + H, stop: now + 2 * H, title: "B" });
    const meta = await w.commit(new Map([["1", "a"]]), new Map(), now, 7);
    const cache = new GuideCache(kv, "p", meta);
    await cache.ensure([[now, now + 3 * H]], now);
    expect(cache.snapshot(now).of("1").map((p) => p.title)).toEqual(["A", "B"]);
  });

  it("moves every programme by the time shift, and still finds their descriptions", async () => {
    const kv = new MemoryKv();
    const meta = await stored(kv, 3, 2);
    const cache = new GuideCache(kv, "p1", meta, 0, 7);
    await cache.ensure([[now - MEMORY_PAST_MS, now + 6 * H]], now);
    const before = cache.snapshot(now).nowNext("1", now).now;
    expect(await cache.setShift(-180)).toBe(true);
    await cache.ensure([[now - MEMORY_PAST_MS, now + 6 * H]], now);
    const data = cache.snapshot(now);
    expect(data.shiftMin).toBe(-180);
    const after = data.nowNext("1", now).now;
    expect(after?.title).not.toBe(before?.title);
    expect(after?.start).toBe(Math.floor(now / H) * H); // a 13:00 programme now shows at 10:00
    expect(after?.title).toBe("П 1 13");
    expect(await data.describe("1", after!)).toBe(`Описание 1 ${Math.floor(now / H) * H + 3 * H}`);
  });

  it("gives what is on now its description, and takes it back once it is over", async () => {
    const kv = new MemoryKv();
    const meta = await stored(kv, 3, 2);
    const cache = new GuideCache(kv, "p1", meta);
    await cache.ensure([[now - MEMORY_PAST_MS, now + DAY_MS]], now);
    expect(await cache.refreshNear(now)).toBe(true);
    const data = cache.snapshot(now);
    const on = data.nowNext("2", now).now!;
    expect(on.desc).toBe(`Описание 2 ${on.start}`);
    const late = data.of("2").find((p) => p.start > now + 6 * H)!;
    expect(late.desc).toBeUndefined(); // far ahead: on disk only
    expect(await data.describe("2", late)).toBe(`Описание 2 ${late.start}`);
    await cache.refreshNear(now + 2 * H);
    expect(on.desc).toBeUndefined();
  });

  it("respects fewer days kept without a new download", async () => {
    const kv = new MemoryKv();
    const meta = await stored(kv, 2, 7);
    const cache = new GuideCache(kv, "p1", meta, 0, 2);
    expect(cache.horizon(now)).toBe(now + 2 * DAY_MS);
    await cache.ensure([[now + 5 * DAY_MS, now + 5 * DAY_MS + 4 * H]], now);
    expect(cache.inMemory).toBe(0);
    expect(cache.snapshot(now).of("0")).toHaveLength(0);
  });

  it("a new download replaces the old one whole; one that fails leaves the old one", async () => {
    const kv = new MemoryKv();
    await stored(kv, 2, 1);
    const old = (await readGuideMeta(kv, "p1"))!;
    const w = new GuideWriter(kv, "p1", 2000);
    w.add("g0", { start: now, stop: now + H, title: "Новое" });
    const meta = await w.commit(new Map([["0", "g0"]]), new Map(), now, 7);
    expect(kv.keys().filter((k) => k.includes(`|${old.gen}|`))).toHaveLength(0);
    expect((await readGuideMeta(kv, "p1"))?.gen).toBe(2000);
    const failed = new GuideWriter(kv, "p1", 3000);
    failed.add("g0", { start: now, stop: now + H, title: "Сбой" });
    await failed.flush();
    await failed.abort();
    expect(kv.keys().filter((k) => k.includes("|3000|"))).toHaveLength(0);
    const cache = new GuideCache(kv, "p1", meta);
    await cache.ensure([[now, now + H]], now);
    expect(cache.snapshot(now).nowNext("0", now).now?.title).toBe("Новое");
  });

  it("two windows downloading at once: the newer guide wins, and neither deletes what the other is writing", async () => {
    const kv = new MemoryKv();
    const older = new GuideWriter(kv, "p", 1_700_000_000_000);
    const newer = new GuideWriter(kv, "p", 1_700_000_000_500);
    older.add("a", { start: now, stop: now + H, title: "Старое" });
    await older.flush();
    newer.add("a", { start: now, stop: now + H, title: "Новое" });
    await newer.flush();
    // the older finishes first: the newer one's batch must survive it
    await older.commit(new Map([["1", "a"]]), new Map(), now, 7);
    newer.add("a", { start: now + H, stop: now + 2 * H, title: "Новое 2" });
    const meta = await newer.commit(new Map([["1", "a"]]), new Map(), now, 7);
    const cache = new GuideCache(kv, "p", meta);
    await cache.ensure([[now, now + 3 * H]], now);
    expect(cache.snapshot(now).of("1").map((p) => p.title)).toEqual(["Новое", "Новое 2"]);
    expect(kv.keys().some((k) => k.includes("|1700000000000|"))).toBe(false);
    // and the other way round: an older download finishing last does not replace the newer guide
    const late = new GuideWriter(kv, "p", 1_700_000_000_100);
    late.add("a", { start: now, stop: now + H, title: "Опоздавшее" });
    expect((await late.commit(new Map([["1", "a"]]), new Map(), now, 7)).gen).toBe(1_700_000_000_500);
    expect(kv.keys().some((k) => k.includes("|1700000000100|"))).toBe(false);
  });

  it("drops the descriptions, not the guide, when the disk is full", async () => {
    class Full extends MemoryKv {
      override write(puts: ReadonlyArray<[string, unknown]>, drops?: readonly KeyRange[]): Promise<void> {
        if (puts.some(([k]) => k.startsWith("x|"))) { const e = new Error("full"); e.name = "QuotaExceededError"; return Promise.reject(e); }
        return super.write(puts, drops);
      }
    }
    const kv = new Full();
    const meta = await stored(kv, 3, 1);
    expect(meta.desc).toBe(false);
    expect(kv.keys().some((k) => k.startsWith("x|"))).toBe(false);
    const cache = new GuideCache(kv, "p1", meta);
    await cache.ensure([[now, now + H]], now);
    expect(cache.snapshot(now).nowNext("1", now).now).not.toBeNull();
  });

  it("makes room on a full disk from unfinished downloads and other playlists' guides, then keeps the descriptions", async () => {
    // Full while anything but this playlist's stored guide and the new download is on the disk.
    class Full extends MemoryKv {
      override write(puts: ReadonlyArray<[string, unknown]>, drops?: readonly KeyRange[]): Promise<void> {
        const stale = this.keys().some((k) => k.includes("|1000|") || k.includes("|q|") || k === "m|q");
        if (puts.length > 0 && stale && (!drops || drops.length === 0)) { const e = new Error("full"); e.name = "QuotaExceededError"; return Promise.reject(e); }
        return super.write(puts, drops);
      }
    }
    const kv = new Full();
    const first = new GuideWriter(kv, "p", 500);
    first.add("a", { start: now, stop: now + H, title: "Старое", desc: "о" });
    const kept = await first.commit(new Map([["1", "a"]]), new Map(), now, 7);
    // leftovers: a download of this playlist that never finished, and another playlist's guide
    await MemoryKv.prototype.write.call(kv, [["b|p|1000|1|0", { ids: [], rows: [] }], ["b|q|2|1|0", { ids: [], rows: [] }], ["m|q", {}]], []);
    const w = new GuideWriter(kv, "p", 2000);
    w.add("a", { start: now, stop: now + H, title: "Новое", desc: "описание" });
    const meta = await w.commit(new Map([["1", "a"]]), new Map(), now, 7);
    expect(meta.desc).toBe(true);
    expect(kv.keys().some((k) => k.includes("|1000|") || k.includes("|q|") || k === "m|q")).toBe(false);
    expect(kept.gen).toBe(500);
    const cache = new GuideCache(kv, "p", meta);
    await cache.ensure([[now, now + H]], now);
    expect(cache.snapshot(now).nowNext("1", now).now?.title).toBe("Новое");
  });

  it("stores a programme by the block it ends in, so one still on is found from the block of now", async () => {
    const kv = new MemoryKv();
    const w = new GuideWriter(kv, "p", 1);
    const blockStart = Math.floor(now / BLOCK_MS) * BLOCK_MS;
    w.add("a", { start: blockStart - 5 * H, stop: blockStart + H, title: "Длинный фильм" });
    const meta = await w.commit(new Map([["1", "a"]]), new Map(), now, 7);
    const cache = new GuideCache(kv, "p", meta);
    await cache.ensure([[blockStart + 30 * 60_000, blockStart + 2 * H]], blockStart + 30 * 60_000);
    expect(cache.snapshot(now).nowNext("1", blockStart + 30 * 60_000).now?.title).toBe("Длинный фильм");
  });
});

describe("searching the stored guide by title", () => {
  it("finds a title typed in the other keyboard layout, as the channel search does", async () => {
    const kv = new MemoryKv();
    const meta = await stored(kv, 4, 2);
    const cache = new GuideCache(kv, "p1", meta, 0, 2);
    const typed = await cache.findTitles("п 3 10", 50);
    expect(typed.length).toBeGreaterThan(0);
    expect(typed.every((f) => f.programme.title === "П 3 10")).toBe(true);
    // "g 3 10": the same keys with the English layout on.
    const swapped = await cache.findTitles("g 3 10", 50);
    expect(swapped.map((f) => f.programme.start)).toEqual(typed.map((f) => f.programme.start));
    expect(await cache.findTitles("ж", 50)).toEqual([]); // one letter is not searched
  });
  it("looks ahead before the archive, so a common title is not used up by last week", async () => {
    const kv = new MemoryKv();
    const w = new GuideWriter(kv, "p", 1000);
    for (let i = -40; i < 10; i++) w.add("a", { start: now + i * 3 * H, stop: now + (i * 3 + 1) * H, title: "Новости" });
    const cache = new GuideCache(kv, "p", await w.commit(new Map([["1", "a"]]), new Map(), now, 7));
    const found = (await cache.findTitles("новости", 5, now)).map((f) => f.programme.start);
    expect(found.slice(0, 5).every((s) => s >= now - 6 * H)).toBe(true);
    expect(found).toHaveLength(10);
    expect(Math.max(...found)).toBeGreaterThan(now);
  });
  it("clearing one playlist's guide leaves the others whose id begins the same", async () => {
    const kv = new MemoryKv();
    for (const pid of ["1", "10", "1@p2"]) { const w = new GuideWriter(kv, pid, 1000); w.add("a", { start: now, stop: now + H, title: "А" }); await w.commit(new Map([["1", "a"]]), new Map(), now, 7); }
    await clearStoredGuide(kv, "1");
    expect(await readGuideMeta(kv, "1")).toBeNull();
    expect(await readGuideMeta(kv, "10")).not.toBeNull();
    expect(await readGuideMeta(kv, "1@p2")).not.toBeNull();
  });
});

describe("the in-memory guide (no IndexedDB)", () => {
  it("moves by the time shift and back", () => {
    const d = new GuideData(new Map([["1", "a"]]), new Map([["a", [{ start: now, stop: now + H, title: "X" }]]]), now);
    const moved = d.withShift(60);
    expect(moved.of("1")[0]?.start).toBe(now + H);
    expect(moved.withShift(0).of("1")[0]?.start).toBe(now);
    // the localStorage copy is kept unshifted
    expect(GuideData.restore(moved.serialize(now)).of("1")[0]?.start).toBe(now);
  });
});

describe("a first guide kept while it downloads", () => {
  it("shows at the next start, is replaced by the complete one, and goes with a failed download", async () => {
    const kv = new MemoryKv();
    const w = new GuideWriter(kv, "p9", 4000);
    w.add("g0", { start: now, stop: now + H, title: "Частично" });
    await w.flush();
    await w.keepDraft(new Map([["0", "g0"]]), new Map(), now, 7);
    const kept = (await readGuideMeta(kv, "p9"))!;
    expect(kept.partial).toBe(true);
    const cache = new GuideCache(kv, "p9", kept);
    await cache.ensure([[now, now + H]], now);
    expect(cache.snapshot(now).nowNext("0", now).now?.title).toBe("Частично");
    const done = await w.commit(new Map([["0", "g0"]]), new Map(), now, 7);
    expect(done.partial).toBeUndefined();
    expect((await readGuideMeta(kv, "p9"))?.partial).toBeUndefined();
    // a complete guide is never overwritten by a draft
    const next = new GuideWriter(kv, "p9", 5000);
    next.add("g0", { start: now, stop: now + H, title: "Другое" });
    await next.flush();
    await next.keepDraft(new Map([["0", "g0"]]), new Map(), now, 7);
    expect((await readGuideMeta(kv, "p9"))?.gen).toBe(4000);
    // a draft whose download failed goes with it
    const kv2 = new MemoryKv();
    const f = new GuideWriter(kv2, "p8", 6000);
    f.add("g0", { start: now, stop: now + H, title: "x" });
    await f.flush();
    await f.keepDraft(new Map([["0", "g0"]]), new Map(), now, 7);
    await f.abort();
    expect(await readGuideMeta(kv2, "p8")).toBeNull();
  });
});

describe("descriptions on disk", () => {
  it("are stored only for the span asked, titles for every day", async () => {
    const kv = new MemoryKv();
    const writer = new GuideWriter(kv, "p1", 1000);
    writer.descFrom = now - DAY_MS;
    writer.descUntil = now + DAY_MS;
    writer.add("g0", { start: now, stop: now + H, title: "сейчас", desc: "есть" });
    writer.add("g0", { start: now + 4 * DAY_MS, stop: now + 4 * DAY_MS + H, title: "потом", desc: "нет" });
    await writer.flush();
    let titles = 0;
    let descs = 0;
    await kv.scan("b|", (_k, v) => { titles += (v as { rows: unknown[][] }).rows.reduce((a, r) => a + r.length / 3, 0); });
    await kv.scan("x|", (_k, v) => { descs += (v as { rows: unknown[][] }).rows.reduce((a, r) => a + r.length / 2, 0); });
    expect(titles).toBe(2);
    expect(descs).toBe(1);
  });
});

/** A store that takes [room] writes and is full from then on, whatever is let go. */
class FullKv extends MemoryKv {
  constructor(private room: number) { super(); }
  override write(puts: ReadonlyArray<[string, unknown]>, drops: readonly KeyRange[] = []): Promise<void> {
    if (puts.length > 0 && this.room-- <= 0) return Promise.reject(Object.assign(new Error("An attempt was made to add something to storage that exceeded the quota."), { name: "QuotaExceededError" }));
    return super.write(puts, drops);
  }
}

describe("a store too full for the guide (#4652)", () => {
  for (const room of [0, 1, 3]) {
    it(`the download is not lost, it goes on in memory (${room} writes taken)`, async () => {
      const kv = new FullKv(room);
      const writer = new GuideWriter(kv, "p1", now);
      let opened = 0;
      const { data } = await syncGuides({
        sources: [{ id: "s", name: "s", url: "http://x/g.xml" }], channels: chans(60), now,
        open: async () => { opened++; return new Response(guide(60, 7)); }, aheadMs: 7 * DAY_MS, pastMs: 6 * H, sink: writer,
      });
      const meta = await writer.commit(data.links, data.logos, now, 7);
      expect(opened).toBe(1);
      expect(writer.spilled).not.toBeNull();
      expect(meta.days).toBe(2);
      const cache = new GuideCache(writer.store, "p1", meta, 0, 7);
      await cache.ensure([[now - H, now + 30 * H]], now);
      const seen = cache.snapshot(now);
      for (const c of ["0", "31", "59"]) expect(seen.nowNext(c, now).now?.title).toBe(`П ${c} 10`);
      expect(kv.keys()).toEqual([]);
      // What fits goes into the store made anew, without another download.
      const anew = new MemoryKv();
      await copyGuide(writer.store, anew, "p1", meta, { days: 1, past: 6 * H }, now);
      const kept = (await readGuideMeta(anew, "p1"))!;
      expect(kept).toMatchObject({ days: 1, past: 6 * H, desc: true });
      const again = new GuideCache(anew, "p1", kept, 0, 7);
      await again.ensure([[now - H, now + 30 * H]], now);
      expect(again.snapshot(now).nowNext("59", now).now?.title).toBe("П 59 10");
      expect(again.snapshot(now).of("59").every((x) => x.start < now + DAY_MS)).toBe(true);
    });
  }
});

describe("a playlist that names one guide at several addresses (#4652)", () => {
  it("only the first is downloaded whole; the rest are left at their list of channels", async () => {
    let pulled = 0, ended = 0;
    const text = new TextEncoder().encode(guide(40, 7));
    const open = async (url: string) => new Response(new ReadableStream<Uint8Array>({
      async pull(c) { const i = url === "http://b/g.xml" ? pulled++ : Number((this as { n?: number }).n = ((this as { n?: number }).n ?? -1) + 1); const piece = text.subarray(i * 32768, (i + 1) * 32768); if (piece.length === 0) c.close(); else c.enqueue(piece); },
      cancel() { ended++; },
    }));
    const { data, outcomes } = await syncGuides({
      sources: ["http://a/g.xml", "http://b/g.xml"].map((url) => ({ id: url, name: url, url })), now, open,
      channels: [...chans(40), { id: "x", name: "Нет такого", url: "u", group: "" }], aheadMs: 7 * DAY_MS, pastMs: 6 * H, sink: new GuideWriter(new MemoryKv(), "p1", now),
    });
    expect(data.linked).toBe(40);
    expect(outcomes.map((o) => [o.ok, o.linked, o.spare ?? false])).toEqual([[true, 40, false], [true, 0, true]]);
    expect(pulled * 32768).toBeLessThan(text.length / 4);
    expect(ended).toBe(1);
  });
});
