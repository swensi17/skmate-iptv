import { describe, expect, it } from "vitest";
import { lagBehind, LIVE_EDGE_S } from "@skmate/core";
import { approachStep, archiveSeekTarget, arrowsWind, archiveStepSec, behindAt, freshTick, holdSpeed, holdStepSec, leftProgramme, liveRewindStepOf, pieceAfter, programmeMarks, seekWindow } from "./archiveSeek";

describe("the timeline's steps (Android ArchiveSeekStepTest)", () => {
  it("grows the step with the level", () => {
    expect([0, 1, 2, 5, 10, 20, 35].map((l) => archiveStepSec(l))).toEqual([10, 10, 30, 60, 120, 300, 600]);
    // The viewer's step comes first, and quick presses never go below it.
    expect([0, 1, 2, 5, 10].map((l) => archiveStepSec(l, 60))).toEqual([60, 60, 60, 60, 120]);
    expect(liveRewindStepOf({ liveRewindStep: 60 })).toBe(60);
    expect(liveRewindStepOf({ liveRewindStep: 45 })).toBe(30);
    expect(liveRewindStepOf({})).toBe(30);
    expect(holdStepSec(0, 100, 60)).toBe(6);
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
  it("slows down as live comes near, and stops a minute from it until pressed again", () => {
    let from = 2 * 3_600;
    let last = Infinity;
    for (let ms = 7_000; ms < 60_000; ms += 100) {
      const to = archiveSeekTarget(from, approachStep(holdStepSec(ms, 100, 30), from, 30, 0.1), false, 86_400, true);
      expect(from - to).toBeLessThanOrEqual(last + 1e-6);
      last = from - to;
      from = to;
    }
    expect(from).toBe(60);
    expect(archiveSeekTarget(from, approachStep(30, from, 30), false, 86_400)).toBe(0);
    // Far from live nothing changes, and the viewer's own step always holds.
    expect(approachStep(600, 7_200, 30)).toBe(600);
    expect(approachStep(600, 600, 30)).toBe(300);
    expect(approachStep(120, 100, 120)).toBe(120);
  });
});

describe("the seeking timeline", () => {
  const now = 10 * 3_600_000;
  it("ends at live and turns over a whole page once the dot reaches the first tenth, within the archive", () => {
    const w = 3 * 3_600_000;
    expect(seekWindow(now - 600_000, now, 86_400_000)).toEqual({ from: now - w, to: now });
    // Still on the first page down to its first tenth: the scale stands still while the dot moves.
    expect(seekWindow(now - 0.9 * w, now, 86_400_000)).toEqual({ from: now - w, to: now });
    // A step past it: the next page, the dot back near the right end.
    const next = seekWindow(now - 0.9 * w - 60_000, now, 86_400_000);
    expect(next.to - next.from).toBe(w);
    expect(next.from).toBe(now - w - 0.8 * w);
    expect((now - 0.9 * w - 60_000 - next.from) / w).toBeGreaterThan(0.85);
    // The same page for every place on it: the scale does not move under the dot.
    expect(seekWindow(now - 1.2 * w, now, 86_400_000)).toEqual(next);
    expect(seekWindow(now - 3_000_000, now, 3_600_000)).toEqual({ from: now - 3_600_000, to: now });
  });
  it("shows the programmes beside only once a rewind has left the one it began in (#5544)", () => {
    const list = [{ start: 0, stop: 50 }, { start: 50, stop: 100 }, { start: 120, stop: 150 }];
    expect(leftProgramme(list, 70, 70)).toBe(false);
    expect(leftProgramme(list, 70, 50)).toBe(false);
    expect(leftProgramme(list, 70, 49)).toBe(true);
    expect(leftProgramme(list, 70, 100)).toBe(true);
    expect(leftProgramme(list, 110, 110)).toBe(true); // nothing known there
  });
  it("marks where each programme starts", () => {
    expect(programmeMarks([{ start: 0 }, { start: 50 }, { start: 100 }], 0, 100)).toEqual([0.5]);
  });
});

describe("where a rewind counts from after the controls were hidden", () => {
  const T = 1_700_000_000_000, MIN = 60_000;
  it("a recording five minutes behind stays five behind however long the controls were away", () => {
    const place = { from: T - 5 * MIN, position: 10 * MIN, lag: 0 }; // ten minutes watched since
    expect(behindAt(T + 10 * MIN, place, 0)).toBe(300);
    // From the clock that stood still it came out as live: ▶ went to live, ◀ to a moment ten minutes earlier.
    expect(behindAt(T, place, 0)).toBe(0);
  });
  it("live keeps what was measured", () => expect(behindAt(T, null, 12)).toBe(12));
  it("the drawing clock is its last tick, the real time once it has stopped", () => {
    expect(freshTick(T, T + 900)).toBe(T);
    expect(freshTick(T, T + 10 * MIN)).toBe(T + 10 * MIN);
  });
});

describe("where a recording really starts", () => {
  it("an Xtream address knows the minute only, the others the second", async () => {
    const { openedAt } = await import("./archiveSeek");
    const at = Date.UTC(2026, 11, 22, 20, 0, 45);
    expect(openedAt("http://p/streaming/timeshift.php?username=u&stream=5&start=2026-12-22:20-00&duration=60", at)).toBe(at - 45_000);
    expect(openedAt("http://p/timeshift/u/p/60/2026-12-22:20-00/5.ts", at)).toBe(at - 45_000);
    expect(openedAt("http://p/ch/index-1766433645-3600.m3u8", at)).toBe(at);
    expect(openedAt("http://p/ch?utc=1766433645&lutc=1", at)).toBe(at);
  });
});

describe("a held channel key", () => {
  it("steps at each press, and at a repeat only once the last channel was drawn", async () => {
    const { heldZapDue, HELD_ZAP_MS } = await import("./archiveSeek");
    expect(heldZapDue(0, 0)).toBe(true);
    expect(heldZapDue(3, HELD_ZAP_MS - 1)).toBe(false);
    expect(heldZapDue(3, HELD_ZAP_MS)).toBe(true);
  });
});

describe("the end of a piece of the archive (#5718)", () => {
  it("goes on from the programme's end when it ran out a moment short of it, and from where it ended otherwise", () => {
    const stop = 1_000_000_000;
    expect(pieceAfter(stop - 700, stop)).toBe(stop);
    expect(pieceAfter(stop - 60_000, stop)).toBe(stop - 60_000); // cut short by the provider: nothing is jumped over
    expect(pieceAfter(stop + 5_000, stop)).toBe(stop + 5_000);
  });
});

describe("стрелки без панели (#6576)", () => {
  const air = { film: false, on: false, behind: false, canScrub: true, guided: true };
  it("выключено: прямой эфир не мотается, и отстав по часам после долгой загрузки", () => {
    // Двадцать секунд буферизации: по часам эфир отстал, но в архив никто не уходил.
    expect(lagBehind({ wall: 0, media: 0 }, 60, 40)).toBeGreaterThan(LIVE_EDGE_S);
    expect(arrowsWind(air)).toBe(false);
  });
  it("включено: мотается там, где есть архив и программа", () => {
    expect(arrowsWind({ ...air, on: true })).toBe(true);
    expect(arrowsWind({ ...air, on: true, canScrub: false })).toBe(false);
    expect(arrowsWind({ ...air, on: true, guided: false })).toBe(false);
  });
  it("уже в архиве и в фильме мотает и без настройки", () => {
    expect(arrowsWind({ ...air, behind: true })).toBe(true);
    expect(arrowsWind({ ...air, film: true, canScrub: false })).toBe(true);
  });
});
