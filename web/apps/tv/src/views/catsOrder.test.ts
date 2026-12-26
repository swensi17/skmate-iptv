import { readFileSync } from "node:fs";
import { Fragment, h, render, type VNode } from "preact";
import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";
import { testDocument, type TestNode } from "../testDom";

type Node_ = VNode<any>;
interface Panel { lists: string[]; at: number; folded: boolean; groups: string[]; search: boolean }
const NAMES = ["1", "2", "3", "4", "5"];
const heads = (s: Panel, g: string, i: number) => g[0] !== "~" && (i === 0 || (s.groups[i - 1] as string)[0] === "~");
const line = (x: string): Node_ => h("b", { key: `pl:${x}`, id: `P${x}` });

/** The categories panel as LiveView lays it out: one flat list between the playlists' lines. */
const flat = (s: Panel): Node_ => h("div", null, s.search ? h("i", { id: "search" }) : null,
  s.lists.slice(0, s.at + 1).map(line),
  (s.folded ? [] : s.groups).reduce<Node_[]>((out, g, i) => {
    if (heads(s, g, i)) out.push(h("u", { key: "__groups__", id: "HEAD" }));
    out.push(h("a", { key: `g:${g}`, id: g }));
    return out;
  }, []),
  s.lists.slice(s.at + 1).map(line));
/** As it was up to 2.9.21: a wrapper around every category. */
const wrapped = (s: Panel): Node_ => h("div", null, s.search ? h("i", { id: "search" }) : null,
  s.lists.slice(0, s.at + 1).map(line),
  (s.folded ? [] : s.groups).map((g, i) => h(Fragment, { key: g }, heads(s, g, i) ? h("u", { key: "__groups__", id: "HEAD" }) : null, h("a", { id: g }))),
  s.lists.slice(s.at + 1).map(line));

const wanted = (s: Panel) => [
  ...(s.search ? ["search"] : []), ...s.lists.slice(0, s.at + 1).map((x) => `P${x}`),
  ...(s.folded ? [] : s.groups).flatMap((g, i) => (heads(s, g, i) ? ["HEAD", g] : [g])),
  ...s.lists.slice(s.at + 1).map((x) => `P${x}`),
].join(" ");

/** How many of [rounds] walks from playlist to playlist leave a line out of its place. */
function misplaced(view: (s: Panel) => Node_, rounds: number): number {
  let seed = 1, bad = 0;
  const r = (n: number) => { seed = (seed * 1103515245 + 12345) & 0x7fffffff; return (seed >> 8) % n; };
  for (let k = 0; k < rounds; k++) {
    const root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
    for (let j = 0; j < 6; j++) {
      const groups = "abcdefgh".split("").filter(() => r(3) > 0);
      if (r(2)) groups.sort(() => r(2) - 0.5);
      const s: Panel = { lists: NAMES, at: r(5), folded: r(5) === 0, groups: ["~f", "~a", ...groups], search: r(4) === 0 };
      render(view(s), root as unknown as Element);
      if ((root.childNodes[0] as TestNode).childNodes.map((x) => x.id).join(" ") !== wanted(s)) { bad++; break; }
    }
  }
  return bad;
}

describe("the categories panel with several playlists", () => {
  beforeAll(() => { vi.stubGlobal("document", testDocument()); });
  afterAll(() => { vi.unstubAllGlobals(); });

  it("keeps the open playlist's groups together, whatever was open before", () => {
    expect(misplaced(flat, 1500)).toBe(0);
  });

  it("still needs that: a wrapper around each category puts them among other playlists", () => {
    expect(misplaced(wrapped, 1500)).toBeGreaterThan(0); // 0: Preact has mended it, the flat list is no longer a must
    expect(readFileSync(new URL("./LiveView.tsx", import.meta.url), "utf8")).not.toMatch(/<Fragment/);
  });
});
