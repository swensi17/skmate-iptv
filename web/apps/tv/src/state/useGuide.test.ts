import { describe, expect, it } from "vitest";
import { relinkLegacy, descSpan } from "./useGuide";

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
