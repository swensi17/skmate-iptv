import { describe, expect, it } from "vitest";
import { keepArchivePlace, resumeMoment } from "./archiveResume";

const memory = () => { const m = new Map<string, string>(); return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); } }; };

describe("where the archive was left", () => {
  const prog = { start: 10 * 3_600_000, stop: 11 * 3_600_000 };
  it("carries on from the minute it was left, in the same programme", () => {
    const s = memory();
    keepArchivePlace("ch1", prog.start + 25 * 60_000 + 30_000, s);
    expect(resumeMoment("ch1", prog, s)).toBe(prog.start + 25 * 60_000);
    expect(resumeMoment("ch2", prog, s)).toBe(prog.start);
  });
  it("starts over when left in the first minute, the last two, or another programme", () => {
    const s = memory();
    keepArchivePlace("ch1", prog.start + 30_000, s);
    expect(resumeMoment("ch1", prog, s)).toBe(prog.start);
    keepArchivePlace("ch1", prog.stop - 60_000, s);
    expect(resumeMoment("ch1", prog, s)).toBe(prog.start);
    keepArchivePlace("ch1", prog.stop + 20 * 60_000, s);
    expect(resumeMoment("ch1", prog, s)).toBe(prog.start);
  });
  it("lives without storage", () => {
    expect(resumeMoment("ch1", prog, null)).toBe(prog.start);
    expect(() => keepArchivePlace("ch1", 5, null)).not.toThrow();
  });
});
