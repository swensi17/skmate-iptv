import { describe, expect, it } from "vitest";
import { mayStartPlaying, startStood } from "./bootGuard";

const memory = () => {
  const m = new Map<string, string>();
  return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => void m.set(k, v), removeItem: (k: string) => void m.delete(k) };
};

describe("the channel at start", () => {
  it("plays, and again after a start that stood", () => {
    const s = memory();
    expect(mayStartPlaying(s)).toBe(true);
    startStood(s);
    expect(mayStartPlaying(s)).toBe(true);
  });
  it("is skipped once after a start that was cut off", () => {
    const s = memory();
    mayStartPlaying(s);
    expect(mayStartPlaying(s)).toBe(false);
    expect(mayStartPlaying(s)).toBe(true);
  });
});
