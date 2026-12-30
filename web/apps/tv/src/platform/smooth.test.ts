import { readFileSync } from "node:fs";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { forgetRough, motionRough, rememberRough } from "./smooth";

const TV = "Mozilla/5.0 (Web0S; Linux/SmartTV) Chrome/53.0.2785.34 Safari/537.36", RENEWED = TV.replace("53.0", "68.0");

describe("animations that dropped frames here", () => {
  beforeEach(() => {
    const kept = new Map<string, string>();
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); } });
  });
  afterEach(() => vi.unstubAllGlobals());
  it("stay off after a restart, until the viewer asks again or the TV's software is another", () => {
    expect(motionRough(TV)).toBe(false);
    rememberRough(TV);
    expect([motionRough(TV), motionRough(RENEWED)]).toEqual([true, false]);
    forgetRough();
    expect(motionRough(TV)).toBe(false);
  });
  it("cost nothing where nothing can be kept", () => {
    vi.stubGlobal("localStorage", undefined);
    rememberRough(TV); forgetRough();
    expect(motionRough(TV)).toBe(false);
  });
  it("are off before the first frame", () => {
    const says = (path: string, what: string) => expect(readFileSync(new URL(path, import.meta.url), "utf8")).toContain(what);
    says("../state/settings.ts", "applyMotion(s.motion, throttled || motionRough())");
    says("../main.tsx", "try { applyAll(load(), false); }");
  });
});
