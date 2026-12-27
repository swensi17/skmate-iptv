import { describe, expect, it } from "vitest";
import { fromAhead, missWait, noneAnswered } from "./useGuide";

const MIN = 60_000;
describe("the guide asked for again by itself", () => {
  it("comes back within seconds while no server is reached (a TV just switched on)", () => {
    let was = { n: 0, quick: 0 };
    const waits: number[] = [];
    for (let i = 0; i < 6; i++) { const w = missWait(was, true); waits.push(w.ms); was = w; }
    expect(waits).toEqual([15_000, 30_000, MIN, 3 * MIN, 10 * MIN, 30 * MIN]);
  });
  it("waits long when a server answered and had nothing", () => {
    expect(missWait({ n: 0, quick: 0 }, false)).toEqual({ n: 1, quick: 0, ms: 30 * MIN });
    expect(missWait({ n: 5, quick: 2 }, false).ms).toBe(180 * MIN);
  });
  it("tells no network from an answer with an error", () => {
    expect(noneAnswered([{ ok: false, error: "Failed to fetch" }, { ok: false, error: "no answer" }])).toBe(true);
    expect(noneAnswered([{ ok: false, error: "Failed to fetch" }, { ok: false, error: "HTTP 404" }])).toBe(false);
    expect(noneAnswered([])).toBe(false);
  });
  it("does not trust a guide dated in the future", () => {
    expect(fromAhead(1000 * MIN, 0)).toBe(true);
    expect(fromAhead(10 * MIN, 0)).toBe(false);
  });
});
