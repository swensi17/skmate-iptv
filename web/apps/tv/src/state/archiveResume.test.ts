import { describe, expect, it } from "vitest";
import { insidePiece, keepArchivePlace, resumeMoment } from "./archiveResume";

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

describe("a rewind inside the recording on screen (#4859)", () => {
  it("is wound to where the TV holds that moment, and opened anew where it does not", () => {
    const whole = [[0, 3600]] as const;
    expect([insidePiece(0, whole), insidePiece(1800, whole), insidePiece(3590, whole)]).toEqual([true, true, true]);
    expect([insidePiece(-30, whole), insidePiece(3598, whole), insidePiece(5000, whole)]).toEqual([false, false, false]);
    expect(insidePiece(600, [])).toBe(false); // Samsung's own player and a raw stream name nothing to wind to
    expect(insidePiece(600, [[590, 700]])).toBe(true);
    expect(insidePiece(500, [[590, 700]])).toBe(false);
  });
});
