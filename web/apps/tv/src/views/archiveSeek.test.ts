import { describe, expect, it } from "vitest";
import { archiveSeekTarget, archiveStepSec } from "./archiveSeek";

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
