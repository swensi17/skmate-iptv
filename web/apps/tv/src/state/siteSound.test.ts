import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { talkOf } from "../views/clips";
import { HOLD_MS, REFUSED_MS, siteSound } from "./siteSound";

const make = () => {
  const said: string[] = [];
  const seen = { muted: false, waits: false };
  const sound = siteSound({ loud: () => said.push("loud"), hush: () => said.push("hush"), play: () => said.push("play"), show: (muted, waits) => { seen.muted = muted; seen.waits = waits; } });
  return { said, seen, sound };
};
beforeEach(() => { vi.useFakeTimers(); });
afterEach(() => { siteSound({ loud: () => 0, hush: () => 0, play: () => 0, show: () => 0 }).set(false); vi.useRealTimers(); });

it("a film slow to open gets its sound back with the picture (#6380, #6385)", () => {
  const { said, seen, sound } = make();
  sound.late();
  expect(seen.muted).toBe(true);
  sound.heard(true); // the site repeats what it was told
  sound.begin();
  sound.heard(true); // an old word, still on its way
  sound.heard(false);
  vi.advanceTimersByTime(REFUSED_MS * 2);
  expect(said).toEqual(["hush", "play", "loud"]);
  expect(seen).toEqual({ muted: false, waits: false });
});

it("a player that keeps its silence from the last time is asked for the sound", () => {
  const { said, seen, sound } = make();
  sound.heard(true);
  expect(said).toEqual(["loud"]);
  sound.begin(); // nothing changed by then: once more, with the picture
  sound.heard(false);
  vi.advanceTimersByTime(REFUSED_MS * 2);
  expect(seen.muted).toBe(false);
});

it("a sound refused leaves the film running, and any press gives it", () => {
  const { said, seen, sound } = make();
  const told = vi.fn();
  sound.late(); sound.begin();
  expect(sound.stopped(told)).toBe(true);
  vi.advanceTimersByTime(HOLD_MS + 1);
  expect(said).toEqual(["hush", "play", "loud", "hush", "play"]);
  expect(seen).toEqual({ muted: true, waits: true });
  expect(told).not.toHaveBeenCalled();
  sound.pressed();
  vi.advanceTimersByTime(REFUSED_MS * 2);
  expect(said[said.length - 1]).toBe("loud");
  expect(seen).toEqual({ muted: false, waits: false });
});

it("a TV that refuses every time is not asked for ever", () => {
  const { said, seen, sound } = make();
  sound.late(); sound.begin();
  for (let i = 0; i < 9; i++) { sound.stopped(() => undefined); vi.advanceTimersByTime(HOLD_MS + 1); sound.pressed(); }
  expect(said.filter((x) => x === "loud")).toHaveLength(4);
  expect(seen).toEqual({ muted: true, waits: false });
});

it("a short stop of the site's own, and a pause much later, are no refusal", () => {
  const { said, sound } = make();
  sound.late(); sound.begin();
  sound.stopped(() => undefined); sound.goesOn();
  vi.advanceTimersByTime(REFUSED_MS * 2);
  expect(said).toEqual(["hush", "play", "loud"]);
  expect(sound.stopped(() => undefined)).toBe(false);
});

it("the viewer's choice holds for the next film", () => {
  const a = make();
  a.sound.begin(); a.sound.set(true); a.sound.end();
  const b = make();
  b.sound.late(); b.sound.begin(); b.sound.pressed();
  expect(b.said).not.toContain("loud");
  expect(b.seen.muted).toBe(true);
  b.sound.set(false); b.sound.end();
  const c = make();
  c.sound.late(); c.sound.begin();
  expect(c.said).toContain("loud");
});

it("YouTube says that it is silent, and what else it says with it is not lost", () => {
  expect(talkOf("abcdefghijk")!.hear({ event: "infoDelivery", info: { playerState: 1, muted: true } })).toEqual({ quiet: true, state: "play" });
});
