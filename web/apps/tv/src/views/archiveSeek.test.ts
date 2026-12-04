import { describe, expect, it } from "vitest";
import { archiveSeekTarget, archiveStepSec, holdSpeed, holdStepSec, programmeMarks, seekWindow } from "./archiveSeek";

describe("the timeline's steps (Android ArchiveSeekStepTest)", () => {
  it("grows the step with the level", () => {
    expect([0, 1, 2, 5, 10, 20, 35].map(archiveStepSec)).toEqual([10, 10, 30, 60, 120, 300, 600]);
  });
  it("goes back at least a minute, never past the archive", () => {
    expect(archiveSeekTarget(0, 10, true, 3600)).toBe(60);
    expect(archiveSeekTarget(60, 10, true, 3600)).toBe(70);
    expect(archiveSeekTarget(3590, 30, true, 3600)).toBe(3600);
    expect(archiveSeekTarget(3600, 30, true, 3600)).toBe(3600);
  });
  it("forward ends on live", () => {
    expect(archiveSeekTarget(100, 10, false, 3600)).toBe(90);
    expect(archiveSeekTarget(65, 10, false, 3600)).toBe(0);
    expect(archiveSeekTarget(0, 10, false, 3600)).toBe(0);
  });
});

describe("holding ◀ ▶ (slow first, then faster)", () => {
  it("speeds up with the time held, not the key's repeats", () => {
    expect([0, 1_200, 3_000, 5_000, 9_000].map(holdSpeed)).toEqual([30, 90, 300, 900, 1_800]);
    expect(holdStepSec(0, 100)).toBe(3);
    // A TV that repeats slowly moves as far per second as a fast one; a pause is not counted as held time.
    expect(holdStepSec(5_000, 100) * 10).toBe(holdStepSec(5_000, 50) * 20);
    expect(holdStepSec(0, 5_000)).toBe(holdStepSec(0, 250));
  });
});

describe("the seeking timeline", () => {
  const now = 10 * 3_600_000;
  it("ends at live and slides back with a deep dot, within the archive", () => {
    expect(seekWindow(now - 600_000, now, 86_400_000)).toEqual({ from: now - 3 * 3_600_000, to: now });
    const deep = seekWindow(now - 5 * 3_600_000, now, 86_400_000);
    expect(deep.to - deep.from).toBe(3 * 3_600_000);
    expect((now - 5 * 3_600_000 - deep.from) / (deep.to - deep.from)).toBeCloseTo(0.1);
    expect(seekWindow(now - 3_000_000, now, 3_600_000)).toEqual({ from: now - 3_600_000, to: now });
  });
  it("marks where each programme starts", () => {
    expect(programmeMarks([{ start: 0 }, { start: 50 }, { start: 100 }], 0, 100)).toEqual([0.5]);
  });
});
