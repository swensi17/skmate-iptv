import { readFileSync } from "node:fs";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { busy, during, forgetRough, motionRough, motionRun, openMotion, ROUGH_KEY } from "./smooth";

const HOUR = 3_600_000, DAY = 24 * HOUR;
let kept: Map<string, string>, wall: number, up = 1_000_000;
const pass = (ms: number) => { wall += ms; up += ms; };
/** [n] animations, a second apart. */
const move = (rough: boolean, n = 12) => { for (let i = 0; i < n; i++) { pass(1000); motionRun(rough, wall); } };
/** One opening of the app, looked at once it has settled; true when it had no animations. */
const opening = (rough: boolean, n = 12): boolean => {
  openMotion(wall, "1");
  const off = motionRough();
  pass(10_000); move(rough, n);
  return off;
};
const slow = () => (JSON.parse(kept.get(ROUGH_KEY) ?? "{}") as { slow?: number }).slow;

describe("who loses the animations: whole days of a TV, opening by opening", () => {
  beforeEach(() => {
    kept = new Map();
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); } });
    vi.spyOn(performance, "now").mockImplementation(() => up);
    wall = 1000 * DAY;
    openMotion(wall, "1");
    pass(2 * DAY); // the first day is over, and what an earlier test was busy with
  });
  afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); });

  it("a playlist being read takes none away, nor the minute after it", async () => {
    const free = busy("download");
    for (let i = 0; i < 5; i++) { opening(true); pass(DAY); }
    expect(slow()).toBe(0);
    free(); free();
    openMotion(wall, "1"); pass(10_000); move(true, 12);
    expect(slow()).toBe(0);
    pass(60_000); move(true);
    expect(slow()).toBe(1);
    await during("download", Promise.reject(new Error("no answer"))).catch(() => undefined);
    pass(DAY); opening(true);
    expect(slow()).toBe(2);
  });
  it("a channel being opened, a video over the screen and the first seconds take none either", () => {
    openMotion(wall, "1"); move(true, 9);
    expect(slow()).toBe(0);
    pass(DAY); openMotion(wall, "1"); pass(10_000); move(true, 8);
    const channel = busy("channel"); move(true); channel(); move(true, 4);
    const video = busy("video"); move(true); video();
    expect(slow()).toBe(0);
  });
  it("nor the first day of a new version; a clock that is behind does not stop the watch", () => {
    openMotion(wall, "2"); pass(10_000); move(true);
    expect(slow()).toBe(0);
    pass(DAY); openMotion(wall, "2"); pass(10_000); move(true);
    expect(slow()).toBe(1);
    openMotion(wall, "3"); wall -= 5 * DAY; pass(10_000); move(true);
    expect(slow()).toBe(2);
  });
  it("a slow TV loses them at the next opening and not before", () => {
    for (let i = 0; i < 3; i++) { expect(opening(true)).toBe(false); expect(motionRough()).toBe(false); pass(3 * HOUR); }
    expect(opening(true)).toBe(true);
    openMotion(wall, "4");
    expect(motionRough()).toBe(true); // another version changes nothing
  });
  it("one evening is one answer", () => {
    for (let i = 0; i < 10; i++) opening(true);
    move(true, 400);
    expect(slow()).toBe(1);
  });
  it("a strong TV with a bad day in three keeps them, and so does one with a rough animation now and then", () => {
    for (let i = 0; i < 30; i++) { expect(opening(i % 3 === 0)).toBe(false); pass(DAY); }
    openMotion(wall, "1"); pass(10_000);
    for (let i = 0; i < 60; i++) { pass(1000); motionRun(i % 5 === 0, wall); }
    expect(slow()).toBeLessThan(2);
  });
  it("a slow TV is asked again seldom and ever more seldom", () => {
    const shown: number[] = [];
    for (let day = 0; day < 100; day++) { if (!opening(true)) shown.push(day); pass(DAY); }
    expect(shown).toEqual([0, 1, 2, 5, 11, 23, 47, 71, 95]);
  });
  it("a TV that has become fast is trusted again", () => {
    for (let i = 0; i < 3; i++) { opening(true); pass(DAY); }
    pass(3 * DAY);
    for (let i = 0; i < 2; i++) { expect(opening(false)).toBe(false); pass(DAY); }
    expect(JSON.parse(kept.get(ROUGH_KEY)!)).toMatchObject({ slow: 0, off: 0, tries: 0 });
  });
  it("is forgotten when the viewer asks to follow the device again; the old note is not read", () => {
    for (let i = 0; i < 3; i++) { opening(true); pass(DAY); }
    forgetRough();
    expect([motionRough(), slow()]).toEqual([false, 0]);
    kept.set(ROUGH_KEY, "Chrome/53");
    openMotion(wall, "1");
    expect(motionRough()).toBe(false);
  });
  it("costs nothing where nothing can be kept", () => {
    vi.stubGlobal("localStorage", undefined);
    openMotion(wall, "1"); forgetRough();
    expect(motionRough()).toBe(false);
  });
});

describe("where it is told of the work", () => {
  const says = (path: string, what: string) => expect(readFileSync(new URL(path, import.meta.url), "utf8")).toContain(what);
  it("the animations are off before the first frame", () => {
    says("../state/settings.ts", "applyMotion(s.motion, throttled || motionRough())");
    says("../main.tsx", "try { const s = load(); openMotion(); applyAll(s, false); }");
  });
  it("playlists, guides, collections, channels and the video over the screen", () => {
    says("../state/usePlaylists.ts", 'during("download", fetchPlaylist(');
    says("../state/textOf.ts", 'during("download", fetchPlaylist(');
    says("../state/usePlaylists.ts", 'void during("download", done)');
    says("../state/useGuide.ts", 'useEffect(() => (status.kind === "idle" ? undefined : busy("download")), [status.kind === "idle"]);');
    for (const what of ["kept = during(", "news = during(", "const work = during("]) says("../state/kino.ts", what);
    says("../state/usePlayback.ts", 'useEffect(() => (state === "loading" ? busy("channel") : undefined), [state, channel.url]);');
    says("../App.tsx", 'useEffect(() => (overScreen ? busy("video") : undefined), [overScreen]);');
  });
});
