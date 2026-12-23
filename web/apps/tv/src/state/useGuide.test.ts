import { describe, expect, it } from "vitest";
import { nextSmall, relinkLegacy, descSpan, ranOut, keptSpan, keepOld, sourcesPrint } from "./useGuide";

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
  it("a full store keeps fewer days, then fewer still, then gives up; also where the engine does not tell its room", () => {
    expect(nextSmall(false, null)).toBe("0"); // Chrome 53: no estimate
    expect(nextSmall(false, "0")).toBe("1");
    expect(nextSmall(true, null)).toBe("1");
    expect(nextSmall(true, "1")).toBe(null);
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
    expect(keptSpan({ persistent: true, small: true }, 7, 169 * H, 1)).toMatchObject({ days: 1, past: 6 * H, desc: 0 });
  });
});
