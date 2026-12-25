import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { doubled, heal, HEAL_MAX, taken } from "./otaCare";
import type { OtaState } from "./otaStore";

const b = (build: number) => ({ build, version: String(build) });
const state = (o: Partial<OtaState> = {}): OtaState => ({ current: null, previous: null, candidate: null, tries: 0, bad: [], ...o });

// The rules of the shells before 2.9.20, as they are in the packages.
const fail = (s: OtaState, build: number): OtaState => {
  const n = state({ current: s.current, previous: s.previous, candidate: s.candidate, bad: s.bad.concat(build) });
  if (n.candidate?.build === build) n.candidate = null;
  if (n.current?.build === build) { n.current = n.previous; n.previous = null; }
  if (n.previous?.build === build) n.previous = null;
  return n;
};
const miss = (s: OtaState, build: number): OtaState => ({ ...fail(s, build), bad: s.bad });
const pick = (s: OtaState): number | null => {
  if (s.candidate && s.tries < 2 && !s.bad.includes(s.candidate.build)) return s.candidate.build;
  return [s.current, s.previous].find((x) => x && !s.bad.includes(x.build))?.build ?? null;
};

describe("the record left for an old shell", () => {
  const kept = doubled(state({ current: b(3), previous: b(2) }), b(3), 1);
  it("starts the same build as before", () => { expect(pick(kept)).toBe(3); expect(kept.candidate).toEqual(b(2)); });
  it("2.9.17-2.9.19: after a start that read too long the same build is next", () => {
    expect(pick(miss(doubled(state({ current: b(3), previous: b(2) }), b(3), 1, true), 3))).toBe(3);
  });
  it("2.7.1-2.9.16: the version before is next, not the package's, and it brings the build back", () => {
    const after = fail(kept, 3);
    expect(pick(after)).toBe(2);
    const healed = heal(after, 2, [], {}, [3]);
    expect(healed.bad).toEqual([]);
    expect(pick(taken(healed, b(2)))).toBe(3);
  });
  it("without the care both fell to the version before or lower", () => {
    const plain = state({ current: b(3), previous: null });
    expect(pick(fail(plain, 3))).toBeNull();
    expect(pick(miss(plain, 3))).toBeNull();
  });
  it("leaves its place to a new build waiting there, and nothing at or below the package's own", () => {
    expect(doubled(state({ current: b(3), candidate: b(4) }), b(3), 1).candidate).toEqual(b(4));
    expect(doubled(state({ current: b(3), previous: b(2) }), b(3), 2)).toMatchObject({ candidate: null, tries: 0 });
  });
  it("a build that is drawn is taken for good at once", () => {
    expect(taken(state({ current: b(2), candidate: b(3), tries: 1 }), b(3))).toMatchObject({ current: b(3), previous: b(2), candidate: null, tries: 0 });
  });
  it("lifts the marks a few times only, and never from a build the viewer left", () => {
    const heals: Record<string, number> = {};
    for (let i = 0; i < HEAL_MAX; i++) expect(heal(state({ bad: [3] }), 2, [], heals, [3]).bad).toEqual([]);
    expect(heal(state({ bad: [3] }), 2, [], heals, [3]).bad).toEqual([3]);
    expect(heal(state({ bad: [3] }), 2, [3], {}, [3]).bad).toEqual([3]);
  });
  it("a build never drawn here is not brought back again and again: each try is a start of the package's version", () => {
    const heals: Record<string, number> = {};
    expect(heal(state({ bad: [4] }), 3, [], heals).bad).toEqual([]); // 2.7.1-2.9.16 mark a slow start the same way: once more
    expect(heal(state({ bad: [4] }), 3, [], heals).bad).toEqual([4]);
    expect(heal(state({ bad: [4] }), 3, [], {}, [], true).bad).toEqual([4]); // 2.9.17-2.9.19 know the difference
  });
  it("a new build closed twice before it held is started again", () => {
    expect(heal(state({ current: b(2), candidate: b(3), tries: 2 }), 2, [], {}).tries).toBe(0);
    expect(heal(kept, 3, [], {})).toBe(kept);
  });
});

it("the shell in the package says that it keeps its builds", () => {
  expect(readFileSync(new URL("../../platform/shell/shell.js", import.meta.url), "utf8")).toContain("KEEPS: 1");
});
