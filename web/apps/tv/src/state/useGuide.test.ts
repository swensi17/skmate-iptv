import { describe, expect, it, vi } from "vitest";
import { copyText, keepCopy, memoryOnly, givenUp, nextSmall, relinkLegacy, descSpan, ranOut, keptSpan, keepOld, sourcesPrint, eased, descsOver, keepShort, descsNever, stepsLeft } from "./useGuide";
import { GuideCache, GuideData, GuideWriter, MemoryKv } from "@skmate/epg";

describe("a refresh with a failed source", () => {
  it("does not take a fuller guide's place, unless that one is over", () => {
    expect(keepOld(1000, 300, false)).toBe(true);
    expect(keepOld(1000, 950, false)).toBe(false);
    expect(keepOld(1000, 300, true)).toBe(false);
  });
  it("another choice of sources is told apart", () => {
    expect(sourcesPrint(true, true, ["http://a"])).toBe(sourcesPrint(true, true, ["http://a"]));
    expect(sourcesPrint(true, true, ["http://a"])).not.toBe(sourcesPrint(true, true, ["http://b"]));
    expect(sourcesPrint(true, true, [])).not.toBe(sourcesPrint(true, false, []));
  });
});

describe("a guide linked by place in the list (before 2.7.0)", () => {
  const meta = { v: 3, gen: 1, at: 1, days: 7, links: [["0", "perviy"], ["1", "ntv"]], logos: [], ids: [], blocks: [], until: 0 } as never;
  it("moves its links to the lasting ids of the same entries, so it shows at once", () => {
    const out = relinkLegacy(meta, () => [{ id: "c1" }, { id: "c2" }]);
    expect(out.links).toEqual([["c1", "perviy"], ["c2", "ntv"]]);
  });
  it("is left as it is without a kept list, or when already lasting", () => {
    expect(relinkLegacy(meta, () => null)).toBe(meta);
    const fresh = { ...(meta as object), links: [["c1", "perviy"]] } as never;
    expect(relinkLegacy(fresh, () => [{ id: "x" }])).toBe(fresh);
  });
});

describe("stored descriptions", () => {
  const noon = new Date(2026, 10, 30, 12).getTime();
  const day = 86_400_000;
  const start = new Date(2026, 10, 30).getTime();

  it("cover yesterday, today and tomorrow", () => {
    expect(descSpan(noon, 12)).toEqual({ from: start - day, until: start + 2 * day });
    expect(descSpan(noon, 0).until).toBe(start + 2 * day);
  });

  it("reach further for a guide renewed rarely", () => {
    expect(descSpan(noon, 72).until).toBe(noon + 4 * day);
  });
});

describe("a kept guide that has run out (#4006)", () => {
  const data = (on: string[]) => ({ links: new Map([["a", "1"], ["b", "2"], ["c", "3"], ["d", "4"], ["e", "5"]]), nowNext: (id: string) => ({ now: on.includes(id) ? ({} as never) : null, next: null, progress: 0 }) });
  const channels = ["a", "b", "c", "d", "e", "unlinked"].map((id) => ({ id }));
  it("is told by almost nothing on now or later", () => {
    expect(ranOut(data([]), channels, 0)).toBe(true);
    expect(ranOut(data(["a"]), channels, 0)).toBe(true);
    expect(ranOut(data(["a", "b"]), channels, 0)).toBe(false);
  });
  it("is not claimed for a list with nothing linked", () => {
    expect(ranOut(data([]), [{ id: "unlinked" }], 0)).toBe(false);
  });
});

describe("nextSmall", () => {
  it("leaves the last step two tries, also to a TV that began with it", () => {
    expect(stepsLeft(false, null)).toEqual(["0", "1", "1"]);
    expect(stepsLeft(false, "0")).toEqual(["1", "1"]);
    expect(stepsLeft(false, "1")).toEqual(["1", "1"]);
    expect(stepsLeft(true, null)).toEqual(["1", "1"]);
  });
  it("a full store keeps fewer days, then fewer still, then gives up; also where the engine does not tell its room", () => {
    expect(nextSmall(false, null)).toBe("0"); // Chrome 53: no estimate
    expect(nextSmall(false, "0")).toBe("1");
    expect(nextSmall(true, null)).toBe("1");
    expect(nextSmall(true, "1")).toBe(null);
  });
});

describe("a store that takes nothing", () => {
  it("is tried again at the next two starts before the week in memory: its room comes back when the app closes (#4851)", () => {
    const first = givenUp(null, false, 5);
    expect([first, memoryOnly(first, 6), nextSmall(false, first)]).toEqual(["0r", false, "1"]);
    const second = givenUp(first, false, 5);
    expect([second, memoryOnly(second, 6), nextSmall(false, second)]).toEqual(["1r", false, null]);
    expect(givenUp(second, false, 5)).toBe("m5");
    expect(givenUp(null, true, 5)).toBe("1r"); // a TV known for its little room has one step
  });
  it("is left alone for a week, then tried again", () => {
    const day = 86_400_000;
    expect([memoryOnly("m1000", 1000 + day), memoryOnly("m1000", 1000 + 8 * day), memoryOnly("1", 5), memoryOnly(null, 5)]).toEqual([true, false, false, false]);
    expect(nextSmall(false, `m${Date.now() - 1000}`)).toBeNull();
  });
  const text = (n: number) => { let t = ""; for (let i = 0; t.length < n; i++) t += `[${i * 7919},"Новости ${i % 97}"]`; return t; };
  const data = { serialize: (_at?: number, budget = 0) => text(budget / 10) };
  it("the copy for the next start goes into the app's files, packed (#4707)", async () => {
    const put = vi.fn(async (_k: string, v: string | Uint8Array) => { expect(v).toBeInstanceOf(Uint8Array); });
    expect(await keepCopy("p", data, 1, put, { setItem: () => { throw new Error("not here"); }, removeItem: () => undefined })).toBe("file");
    expect(put).toHaveBeenCalledTimes(1);
  });
  it("and into localStorage when they take none, as long as there is room for", async () => {
    const full = async () => { throw new Error("QuotaExceededError"); };
    const kept: string[] = [];
    const store = { setItem: (_k: string, v: string) => { if (v.length > 60_000) throw new Error("QuotaExceededError"); kept.push(v); }, removeItem: () => undefined };
    expect(await keepCopy("p", data, 1, full, store)).toBe("local");
    expect(kept).toHaveLength(1);
    const back = copyText(kept[0] as string) as string;
    expect([text(120_000), text(30_000)]).toContain(back);
    expect(kept[0]!.length).toBeLessThan(back.length);
    expect(copyText('{"v":2}')).toBe('{"v":2}'); // one kept before it was packed
  });
});

describe("keptSpan", () => {
  const H = 3_600_000;
  it("keeps all that was asked for where there is room", () => {
    expect(keptSpan({ persistent: true, small: false }, 7, 169 * H)).toMatchObject({ days: 7, past: 169 * H });
  });
  it("keeps fewer days on a TV with little room, never more than asked", () => {
    expect(keptSpan({ persistent: true, small: true }, 7, 169 * H, 0)).toMatchObject({ days: 2, past: 24 * H });
    expect(keptSpan({ persistent: true, small: true }, 1, 6 * H, 0)).toMatchObject({ days: 1, past: 6 * H });
    expect(keptSpan({ persistent: true, small: true }, 7, 169 * H, 1)).toMatchObject({ days: 1, past: 6 * H, brief: true });
  });
});

describe("a TV with little room and its descriptions (#5032, #5047, #5132)", () => {
  const DAY = 86_400_000, HOUR = 3_600_000;
  it("tries the longer step again after two weeks, a mark from before counted from now", () => {
    expect(eased("1", 0, 100 * DAY)).toBe("1");
    expect(eased("0", 0, 100 * DAY)).toBe("0");
    expect(eased("0", 80 * DAY, 100 * DAY)).toBeNull();
    expect(eased("1", 95 * DAY, 100 * DAY)).toBe("1");
    expect(eased("1", 80 * DAY, 100 * DAY)).toBe("0");
    expect(eased("m5", 0, 100 * DAY)).toBe("m5");
    expect(eased("1r", 0, 100 * DAY)).toBe("1r");
  });
  it("asks for the guide again when they have run out, or a stored guide never had them", () => {
    const now = 100 * DAY;
    expect(descsOver({ at: now - 7 * HOUR, descTo: now - 1 }, now)).toBe(true);
    expect(descsOver({ at: now - 7 * HOUR }, now)).toBe(true);
    expect(descsOver({ at: now - 7 * HOUR, descTo: now + HOUR }, now)).toBe(false);
    expect(descsOver({ at: now - HOUR, descTo: now - 1 }, now)).toBe(false); // read just now: that is all there was room for
  });
  it("asks at once for a guide stored before 2.9.21 without them, never twice (#5286, #5294)", async () => {
    expect(descsNever({ desc: false }, false)).toBe(true);
    expect(descsNever({ desc: false }, true)).toBe(true);
    expect(descsNever({ desc: true }, true)).toBe(true); // six hours of them, and a TV that dropped the rest
    expect(descsNever({ desc: true }, false)).toBe(false); // a TV with room has them all
    const w = new GuideWriter(new MemoryKv(), "p", DAY);
    w.brief();
    w.add("e", { start: DAY, stop: DAY + HOUR, title: "без описания" });
    expect(descsNever(await w.commit(new Map([["a", "e"]]), new Map(), DAY, 1), true)).toBe(false);
  });
  it("keeps them in the short copy for half a day, not for two hours", async () => {
    const now = 1_000 * DAY;
    const kv = new MemoryKv();
    const w = new GuideWriter(kv, "p", now);
    w.brief();
    for (let h = 0; h < 14; h++) w.add("e", { start: now + h * HOUR, stop: now + (h + 1) * HOUR, title: `П${h}`, desc: `О${h}` });
    const c = new GuideCache(kv, "p", await w.commit(new Map([["a", "e"]]), new Map(), now, 1));
    await c.ensure([[now, now + 14 * HOUR]], now);
    let text = "";
    await keepShort("p", c, now, async (_p, d) => { text = d.serialize(now); return "file"; });
    const back = GuideData.restore(text);
    expect(back.nowNext("a", now + 9.5 * HOUR).now?.desc).toBe("О9");
    expect(c.snapshot(now).nowNext("a", now + 9.5 * HOUR).now?.desc).toBeUndefined(); // memory is as before
  });
});
