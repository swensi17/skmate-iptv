import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { keptChannel, landing } from "./LiveView";
import { dockRect } from "./PlayerPanel";
import { COLS_WINDOW_W, GUIDE_WINDOW_H, HOME_WINDOW, previewClass, previewSizeOf, tilesAcross } from "./previewSize";


const css = (f: string) => readFileSync(new URL(`./${f}`, import.meta.url), "utf8");

describe("the preview window's size (#5787, #5792)", () => {
  it("is one of three, whatever was kept", () => {
    expect([undefined, 0, 1, 2, 7].map((previewSize) => previewSizeOf(previewSize === undefined ? {} : { previewSize }))).toEqual([0, 0, 1, 2, 0]);
    expect([previewClass(0), previewClass(1), previewClass(2)]).toEqual(["", " pv-1", " pv-2"]);
  });
  it("makes the player's own window larger over the list and in three columns", () => {
    for (const cols of [false, true]) {
      const [a, b, c] = ([0, 1, 2] as const).map((s) => dockRect(0, 0, cols, s)) as [ReturnType<typeof dockRect>, ReturnType<typeof dockRect>, ReturnType<typeof dockRect>];
      expect(b.w).toBeGreaterThan(a.w + 90); expect(c.w).toBeGreaterThan(b.w + 90);
      for (const r of [a, b, c]) { expect(Math.abs(r.h - (r.w * 9) / 16)).toBeLessThanOrEqual(1); expect(r.x + r.w).toBeLessThanOrEqual(1704); }
    }
  });
  it("is what the styles say", () => {
    const home = css("home.css"), guide = css("guide.css"), player = css("player.css");
    for (const s of [1, 2] as const) {
      expect(home).toContain(`left: ${HOME_WINDOW[s].x}px; width: ${HOME_WINDOW[s].w}px`);
      expect(guide).toContain(`.gd.pv-${s} .gd-video { width: ${(GUIDE_WINDOW_H[s] * 16) / 9}px; height: ${GUIDE_WINDOW_H[s]}px; }`);
      expect(player).toContain(`.tp-cols.pv-${s} .tp-mid`);
    }
    expect(COLS_WINDOW_W[2]).toBeGreaterThan(COLS_WINDOW_W[0]);
  });
  it("takes tiles from a row, not their size", () => {
    expect([0, 1, 2].map((s) => tilesAcross(4, s as 0 | 1 | 2))).toEqual([4, 3, 2]);
    expect(tilesAcross(3, 2)).toBe(2);
  });
});

describe("the row a list opens on (#5805)", () => {
  const ch = (id: string, group = "News"): Channel => ({ id, name: id, group, url: id }) as Channel;
  const list = [ch("a"), ch("b"), ch("c")];
  it("is the channel in the preview, then the last one watched that the list holds", () => {
    expect(landing(list, "b", [ch("c")])).toBe("b");
    expect(landing(list, "x", [ch("y"), ch("c"), ch("a")])).toBe("c");
    expect(landing(list, "x", [{ ...ch("b"), id: "b2", group: "All" } as Channel, ch("a")])).toBe("b");
    expect(landing(list, null, [ch("y")])).toBeNull();
    expect(landing([], "b", list)).toBeNull();
  });
  it("is the copy in the category on screen, not the same channel's in another", () => {
    const twin = { ...list[1]!, id: "b2", group: "All" } as Channel;
    const KEY = "|b";
    expect(keptChannel(KEY, list, [twin, ...list])!.id).toBe("b");
    expect(keptChannel(KEY, [], [twin, ...list])!.id).toBe("b2");
  });
});
