import { describe, expect, it } from "vitest";
import { GuideCache, GuideWriter, MemoryKv, noRoom, packRecord } from "@skmate/epg";
import { oldPast, oldRoom } from "./oldDays";

const MB = 1024 * 1024, HOUR = 3_600_000, DAY = 24 * HOUR;
const QUOTA = 13_228_550; // a Samsung of 2019
const list = (all: number, archive: number, days = 7) => Array.from({ length: all }, (_, i) => ({ id: `c${i}`, catchupDays: i < archive ? days : 0 }));

/** A store that holds [QUOTA] with the app's own build in it, and counts what is put in packed. */
class SmallKv extends MemoryKv {
  used: number;
  constructor(taken: number) { super(); this.used = taken; }
  override write(puts: ReadonlyArray<[string, unknown]>, drops: Parameters<MemoryKv["write"]>[1] = []): Promise<void> {
    for (const [k, v] of puts) this.used += k.length + (/^[bx]\|/.test(k) ? packRecord(v).length : JSON.stringify(v).length);
    if (this.used > QUOTA) return Promise.reject(Object.assign(new Error("exceeded the quota"), { name: "QuotaExceededError" }));
    return super.write(puts, drops);
  }
}

describe("the archive's older days on a TV with 13 MB (#6434)", () => {
  const WORDS = "новости погода сериал детектив кино футбол чемпионат тайна любовь семья город история утро вечер последний герой война секрет доктор следствие право закон кухня".split(" ");
  let seed = 7;
  const next = () => (seed = (seed * 1_103_515_245 + 12_345) & 0x7fffffff) / 0x7fffffff;
  const title = () => `${Array.from({ length: 3 + Math.floor(next() * 5) }, () => WORDS[Math.floor(next() * WORDS.length)]).join(" ")}. ${Math.floor(next() * 400)}-я серия`;

  it("a week of titles fits beside the app and the guide, and is read back", async () => {
    const channels = list(300, 100), now = Math.floor(1_798_600_000_000 / DAY) * DAY;
    const kv = new SmallKv(5 * MB);
    const past = oldPast(channels, oldRoom({ usage: kv.used, quota: QUOTA }, channels.length), DAY);
    expect(past).toBe(7 * DAY);
    const w = new GuideWriter(kv, "p", now);
    w.past = past;
    w.brief();
    for (const c of channels) {
      for (let at = now - (c.catchupDays > 0 ? past : DAY); at < now + 2 * DAY; at += 40 * 60_000) w.add(c.id, { start: at, stop: at + 40 * 60_000, title: title() });
      if (w.full) await w.flush();
    }
    const meta = await w.commit(new Map(channels.map((c) => [c.id, c.id])), new Map(), now, 2);
    expect(w.spilled).toBeNull();
    expect(kv.used).toBeLessThan(QUOTA * 0.75); // room for the next guide beside it, or for the app's update
    const rows = await new GuideCache(kv, "p", meta, 2).channel("c1", now);
    expect(rows[0]!.start).toBeLessThanOrEqual(now - 7 * DAY + 40 * 60_000);
    expect(rows[0]!.title).not.toBe("");
  });

  it("gives fewer days, or none, as the room runs out", () => {
    const days = (all: number, archive: number, taken: number, quota = QUOTA) => oldPast(list(all, archive), oldRoom({ usage: taken, quota }, all), DAY) / DAY;
    expect(days(1253, 300, 5 * MB)).toBe(2);
    expect(days(1253, 1000, 5 * MB)).toBe(1);
    expect(days(300, 100, 11 * MB)).toBe(1);
    expect(days(1253, 300, 29 * MB, 80 * MB)).toBe(4); // a Tizen 10 of the reports
  });

  it("does not make a calm store one that is made anew before each download", () => {
    for (const taken of [0, MB, 2 * MB, 3 * MB, 4 * MB]) {
      const base = 300 * 3 * 40 * 32 + MB, before = taken + base;
      if (!noRoom({ usage: before, quota: QUOTA })) expect(noRoom({ usage: before + oldRoom({ usage: taken, quota: QUOTA }, 300), quota: QUOTA })).toBe(false);
    }
  });

  it("none without an archive, and none where the room is not told", () => {
    expect(oldPast(list(300, 0), 2 * MB, DAY)).toBe(DAY);
    expect(oldPast(list(300, 300, 1), 2 * MB, DAY)).toBe(DAY);
    expect(oldRoom(null, 300)).toBe(0);
    expect(oldPast(list(300, 100, 3), 2 * MB, DAY)).toBe(3 * DAY);
  });
});
