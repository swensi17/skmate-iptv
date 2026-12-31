import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { describe, expect, it } from "vitest";

const need = createRequire(import.meta.url);
interface Rule { selector: string; toString(): string }
interface Decl { prop: string; value: string; parent: { selector?: string; type?: string; parent?: { type?: string; name?: string; params?: string } } }
const postcss = need("postcss") as { parse(css: string): { walkDecls(f: (d: Decl) => void): void; walkRules(f: (r: Rule) => void): void } };
const FILES = ["kino", "film", "guide", "screens", "player", "textEntry", "compact", "phone"].map((f) => `./${f}.css`);
const read = (f: string) => readFileSync(new URL(f, import.meta.url), "utf8");
const decls = (f: string): Decl[] => { const out: Decl[] = []; postcss.parse(read(f)).walkDecls((d) => { out.push(d); }); return out; };
const frames = (d: Decl) => (d.parent.parent?.type === "atrule" && /keyframes$/.test(d.parent.parent.name ?? "") ? d.parent.parent.params ?? "" : null);
/** Each part of a transition or an animation list, the brackets of its curve taken out. */
const parts = (v: string) => v.replace(/\([^()]*\)/g, "").split(",").map((x) => x.trim());
const ms = (part: string) => { const m = /(-?[\d.]+)(ms|s)\b/.exec(part); return m ? parseFloat(m[1]!) * (m[2] === "s" ? 1000 : 1) : 0; };

describe("what moves on the screens", () => {
  it("moves by transform and opacity alone", () => {
    const bad: string[] = [];
    for (const f of FILES) for (const d of decls(f)) {
      const k = frames(d);
      // The ring of three seconds is drawn round by its own stroke, 32 px wide.
      if (k && k !== "tp-ring-fill" && !/^(transform|opacity)$/.test(d.prop)) bad.push(`${f} @${k} ${d.prop}`);
      if (d.prop === "transition") for (const p of parts(d.value)) if (!/^(none|transform|opacity|visibility|z-index)\b/.test(p)) bad.push(`${f} ${d.parent.selector} ${p}`);
    }
    expect(bad).toEqual([]);
  });
  it("is over in 180 ms, but for a wait, a clock and a caption that says how long", () => {
    const LONG = /gd-enter|fade-in 200ms|fw|film-bone|pv-caret|pv-drain|tp-ring|sr-sweep|vod-wound|vod-skip|vod-upnext|pa-poster|pv-cover/, bad: string[] = [];
    for (const f of FILES) for (const d of decls(f)) if ((d.prop === "transition" || d.prop === "animation") && !LONG.test(`${d.parent.selector} ${d.value}`)) {
      for (const p of parts(d.value)) if (ms(p) > 180) bad.push(`${f} ${d.parent.selector} ${p}`);
    }
    expect(bad).toEqual([]);
  });
  it("is never a sheet as large as the screen", () => {
    const SHEET = /(^|\s)\.(screen[\w.-]*|film|film-art|film-clip|film-scroll|player|tb-hud|tp|tp-in|tp-group|tp-hole|pa-viewer|pv-cover|vod-upnext\.ch-next|gd|kn-page|kino)(\.(out|on|off))?$/, bad: string[] = [];
    for (const f of FILES) {
      // The last word on a selector counts: some rules are stated again below, where the desktop's patch does not reach.
      const last = new Map<string, string>();
      for (const d of decls(f)) if (/^(animation|transition)$/.test(d.prop)) for (const s of (d.parent.selector ?? "").split(",")) if (SHEET.test(s.trim())) last.set(`${s.trim()} ${d.prop}`, d.value);
      last.forEach((v, k) => { if (!/^(none|visibility)\b/.test(v)) bad.push(`${f} ${k} ${v}`); });
    }
    expect(bad).toEqual([]);
  });
  it("comes in by its words: the film's page, the player's list and categories, the guide's programme", () => {
    expect(read("./film.css")).toMatch(/\.film-side \{ animation: film-on 140ms /);
    // The player's channel list stands at once on a TV; only a phone has its step.
    const lists = read("./player.css").match(/^.*\.tp-list \{[^}]*animation[^}]*\}/gm) ?? [];
    expect(lists.length).toBe(2);
    for (const rule of lists) expect(rule).toMatch(/^:root\[data-layout="compact"\] /);
    expect(read("./player.css")).toMatch(/\.tp-cats \{ animation: tp-step 140ms /);
    expect(read("./guide.css")).toMatch(/\.gd-block \{ animation: gd-step 140ms /);
  });
  it("is not there from card to card in the library: the frame and the page come at once (measured, kinoKeys.ts)", () => {
    expect(decls("./kino.css").filter((d) => /^(animation|transition)$/.test(d.prop) && /kn-(card|pic|row|strip|page)(:focus|:hover)?(?![\w-])[^,]*$/.test(d.parent.selector ?? "") && !/^none/.test(d.value)).map((d) => `${d.parent.selector} ${d.value}`)).toEqual([]);
    expect(read("./kinoKeys.ts")).not.toMatch(/\.animate\(/);
  });
  it("leaves no layer behind an entrance: only a way out keeps its last frame", () => {
    const bad: string[] = [];
    for (const f of FILES) for (const d of decls(f)) if (d.prop === "animation" && /\b(both|forwards)\b/.test(d.value) && !/gd-enter|out\b|closing|fw|pv-drain|tp-ring/.test(`${d.parent.selector} ${d.value}`)) bad.push(`${f} ${d.parent.selector} ${d.value}`);
    expect(bad).toEqual([]);
  });
});
