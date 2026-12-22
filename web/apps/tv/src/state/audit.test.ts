import { afterEach, expect, it, vi } from "vitest";
import { silenceFailed, soundBack, openGrid } from "@skmate/core";
import { defaultEngines } from "@skmate/player";
import { sameAddress } from "./archiveResume";
import { lifeEnd } from "./phoneRelay";
import { brokeWait } from "./stall";

afterEach(() => { vi.unstubAllGlobals(); vi.resetModules(); });

it("opens a stream that ended at once, then waits longer", () => {
  expect([0, 1, 2, 3, 9].map(brokeWait)).toEqual([2000, 15_000, 30_000, 60_000, 60_000]);
});

it("winds, opens again or leaves an archive whose address did not change", () => {
  expect(sameAddress(0, 300, true)).toBe("seek");
  expect(sameAddress(0, 300, false)).toBe("reopen");
  expect(sameAddress(300, 300.4, false)).toBe("stay");
  expect(sameAddress(320, 300, false)).toBe("next"); // forward where nothing can be wound: the next minute
});

it("gives the sound back to the only tile that plays", () => {
  const g = openGrid({ id: "1", name: "A", url: "a", group: "" }, 2);
  const mute = silenceFailed(g, new Set([0]));
  expect(mute.audible).toBe(-1);
  expect(soundBack(mute, 0, new Set()).audible).toBe(0);
  expect(soundBack({ ...g, audible: 0 }, 1, new Set()).audible).toBe(0);
});

it("leaves out the player that cannot be silent", () => {
  expect(defaultEngines({ agentFirst: true }).map((e) => e.id)).toContain("avplay");
  expect(defaultEngines({ agentFirst: true, silent: true }).map((e) => e.id)).not.toContain("avplay");
});

it("keeps a phone code alive on a TV whose clock is off", () => {
  expect(lifeEnd(1600, 1000)).toBe(1600);
  expect(lifeEnd(1600, 5000)).toBe(5600);
  expect(lifeEnd(1600, -90_000)).toBe(-89_400);
});

it("does not undo at the second start what was chosen in the first", async () => {
  const m = new Map<string, string>();
  vi.stubGlobal("localStorage", { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); }, removeItem: (k: string) => { m.delete(k); }, key: (i: number) => Array.from(m.keys())[i] ?? null, get length() { return m.size; } });
  const { load, save } = await import("./settings");
  save({ ...load(), threeColumns: true, preview: true, panelDwell: true, festive: true });
  const again = load();
  expect([again.threeColumns, again.preview, again.panelDwell, again.festive]).toEqual([true, true, true, true]);
});
