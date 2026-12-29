import { describe, expect, it } from "vitest";
import { BRIEF_BUDGET_OLD, BRIEF_FAR, BRIEF_MAX, briefText, Briefs, sentText, SLOT_MS, TAIL_BUDGET } from "./briefs";
import { copyGuide, GuideCache, GuideWriter } from "./cache";
import { MemoryKv } from "./kv";

const H = 3_600_000, now = 480_000 * H - (480_000 * H) % SLOT_MS;
const prog = (h: number, desc = "о".repeat(300)) => ({ start: now + h * H, stop: now + (h + 1) * H, title: `П${h}`, desc });

/** A store that takes [room] characters of descriptions and no more; [frees]: what is deleted gives its room back at once. */
class Tight extends MemoryKv {
  private readonly all: number;
  constructor(private room: number, private readonly frees = true, private readonly only = /^x\|/) { super(); this.all = room; }
  override async write(...a: Parameters<MemoryKv["write"]>): Promise<void> {
    if (this.frees && a[1]?.some(([lo]) => this.only.test(lo))) this.room = this.all;
    const n = a[0].reduce((s, [k, v]) => s + (this.only.test(k) ? JSON.stringify(v).length : 0), 0);
    if (n > this.room) throw Object.assign(new Error("full"), { name: "QuotaExceededError" });
    this.room -= n;
    return super.write(...a);
  }
}

describe("short descriptions within a fixed size", () => {
  it("drop the far hours when there are too many, never what is on", () => {
    const b = new Briefs(now, 60_000);
    for (let c = 0; c < 40; c++) for (let h = 0; h < 24; h++) b.add(`c${c}`, prog(h, `${c} ${h} ${"о".repeat(300)}`));
    expect(b.size).toBeLessThanOrEqual(60_000);
    expect(b.until).toBeLessThan(now + 24 * H);
    expect(b.records().some((r) => r.slot === Math.floor(now / SLOT_MS) && r.rows.size > 0)).toBe(true);
    let on = 0;
    for (const r of b.records()) r.rows.forEach((flat) => { if (flat.indexOf(now) >= 0) on++; });
    expect(on).toBe(40);
  });
  it("reach half a day ahead with 1253 channels, as in the guides of the viewers (#5286)", () => {
    const b = new Briefs(now);
    // As measured in it999 and iptvx.one: 24 000-33 000 programmes a day, 4 of 5 with a text of about 300, half of them repeated.
    for (let c = 0; c < 1253; c++) for (let h = 0; h < 24; h++) if ((c + h) % 5) b.add(`c${c}`, prog(h, `${c >> 1} ${h} ${"о".repeat(290)}`));
    expect(b.size).toBeLessThanOrEqual(2_000_000);
    expect(b.until).toBeGreaterThanOrEqual(now + 12 * H);
  });
  it("counts a text that repeats once", () => {
    const b = new Briefs(now);
    for (let c = 0; c < 50; c++) b.add(`c${c}`, prog(0));
    expect(b.size).toBe(300);
  });
  it("a text cut on the way stays as it was cut", () => {
    for (const h of [0, 9]) { const once = briefText("ж".repeat(5_000), now + h * H, now); expect(once.length).toBe(h ? BRIEF_FAR : BRIEF_MAX); expect(briefText(once, now + h * H, now)).toBe(once); }
  });
  it("are cut to a few sentences", () => {
    const b = new Briefs(now);
    b.add("a", prog(0, "ж".repeat(5_000)));
    expect(b.size).toBe(BRIEF_MAX);
  });
});

describe("a guide on a TV with little room", () => {
  const write = async (kv: MemoryKv, brief: boolean) => {
    const w = new GuideWriter(kv, "p", now);
    if (brief) w.brief();
    for (let c = 0; c < 20; c++) for (let h = 0; h < 24; h++) w.add(`c${c}`, prog(h, `${c} ${h} ${"о".repeat(300)}`));
    return { w, meta: await w.commit(new Map([["a", "c1"]]), new Map(), now, 1) };
  };
  it("tells the whole of a long description of what is on and what follows, out of what is kept apart (#6137)", async () => {
    for (const via of [(d: string) => d, (d: string, start: number) => sentText(d, start, now)]) {
      const kv = new MemoryKv(), long = (h: number) => `${h} ${"slovo ".repeat(200)}konec`;
      const w = new GuideWriter(kv, "p", now);
      w.brief(0, BRIEF_BUDGET_OLD);
      for (const h of [0, 1, 5, 20]) w.add("c1", { ...prog(h), desc: via(long(h), now + h * H) });
      const c = new GuideCache(kv, "p", await w.commit(new Map([["a", "c1"]]), new Map(), now, 1));
      expect((await c.describe("c1", now))?.length).toBe(BRIEF_MAX);
      for (const h of [0, 1, 5]) expect(await c.describeWhole("c1", now + h * H)).toBe(long(h));
      expect((await c.describeWhole("c1", now + 20 * H))?.length).toBe(BRIEF_FAR);
    }
  });
  it("the rests never pass their size, however long the guide's texts are", () => {
    const t = new Briefs(now, TAIL_BUDGET, 0, true);
    for (let c = 0; c < 1500; c++) for (let h = 0; h < 9; h++) t.add(`c${c}`, prog(h, `${c} ${h} ${"о".repeat(2_000)}`));
    expect(t.size).toBeLessThanOrEqual(TAIL_BUDGET);
  });
  it("tells about what is on and what follows", async () => {
    const kv = new MemoryKv();
    const { meta } = await write(kv, true);
    const c = new GuideCache(kv, "p", meta);
    expect(await c.describe("c1", now)).toBeTruthy();
    expect(await c.describe("c1", now + 20 * H)).toBeTruthy();
    expect(meta.descTo).toBe(now + 24 * H);
  });
  it("keeps the nearest when the store has no room for all", async () => {
    for (const brief of [true, false]) {
      const kv = new Tight(40_000);
      const { meta } = await write(kv, brief);
      const c = new GuideCache(kv, "p", meta);
      expect(meta.desc).toBe(true);
      expect(await c.describe("c1", now)).toBeTruthy();
      expect(await c.describe("c1", now + 23 * H)).toBeUndefined();
      expect(meta.descTo).toBeLessThan(now + 24 * H);
    }
  });
  it("says so when neither fitted, so that the next one brings short ones alone", async () => {
    expect((await write(new Tight(40_000, false), false)).w.lost).toBe(true);
    expect((await write(new Tight(40_000, false), true)).w.lost).toBe(false);
    expect((await write(new MemoryKv(), false)).w.lost).toBe(false);
  });
  it("goes on in memory when not even the programmes fit beside the guide kept, instead of being thrown away", async () => {
    const kv = new Tight(60_000, false, /^b\|/);
    const w = new GuideWriter(kv, "p", now);
    w.brief();
    for (let h = 0; h < 24; h++) { for (let c = 0; c < 60; c++) w.add(`c${c}`, prog(h, `${c} ${h}`)); await w.flush(); }
    const meta = await w.commit(new Map([["a", "c1"]]), new Map(), now, 1);
    expect(w.spilled).not.toBeNull();
    const c = new GuideCache(w.store, "p", meta);
    expect(await c.describe("c1", now)).toBe("1 0");
    expect(await c.describe("c59", now + 23 * H)).toBe("59 23");
  });
  it("moves to a store made anew together with them", async () => {
    const { w, meta } = await write(new MemoryKv(), true);
    const next = new Tight(40_000);
    const kept = await copyGuide(w.store, next, "p", meta, { days: 1, past: 6 * H }, now);
    const c = new GuideCache(next, "p", kept);
    expect(await c.describe("c1", now)).toBeTruthy();
    expect(await c.describe("c1", now + 23 * H)).toBeUndefined();
  });
});
