import { describe, expect, it } from "vitest";
import { hasLeft, partsShown, sectionOf, sideStep } from "./settingsColumns";
import { GROUP_ITEMS } from "./SettingsRows";
import peek from "./SettingsPeek.tsx?raw";
import sheet from "./SettingsSheet.tsx?raw";

describe("the settings in two columns", () => {
  it("list a heading only over a row that is there now", () => {
    const items = [{ h: "a", first: true }, "one", "two", { h: "b" }, "three", { h: "c" }];
    expect(partsShown(items, () => true)).toEqual([{ h: "a", first: true }, "one", "two", { h: "b" }, "three"]);
    expect(partsShown(items, (k) => k === "two")).toEqual([{ h: "a", first: true }, "two"]);
    expect(partsShown(items, () => false)).toEqual([]);
    for (const list of Object.values(GROUP_ITEMS)) expect(partsShown(list, () => true)).toEqual(list);
  });
  it("mark the section a page belongs to", () => {
    expect([sectionOf("playlists"), sectionOf("player"), sectionOf(null)]).toEqual(["sources", "player", null]);
  });
  it("▶ on a section opens it as OK does, ◀ goes to the side menu", () => {
    const list = { onPage: false, beside: false };
    expect(sideStep({ ...list, dir: "right", held: false })).toBe("open");
    expect(sideStep({ ...list, dir: "right", held: true })).toBe("stay");
    expect(sideStep({ ...list, dir: "left", held: false })).toBe("let");
  });
  it("◀ on a page goes to what is on its left, else back; held, it does not run on into the menu", () => {
    expect(sideStep({ dir: "left", held: false, onPage: true, beside: true })).toBe("let");
    expect(sideStep({ dir: "left", held: false, onPage: true, beside: false })).toBe("back");
    expect(sideStep({ dir: "left", held: true, onPage: true, beside: false })).toBe("stay");
    expect(sideStep({ dir: "left", held: true, onPage: false, beside: false })).toBe("stay");
    expect(sideStep({ dir: "right", held: false, onPage: true, beside: false })).toBe("let");
  });
  it("see what is on the left of the row on its own line only", () => {
    const at = (left: number, top: number) => ({ getBoundingClientRect: () => ({ left, top, width: 200, height: 90 }) }) as unknown as HTMLElement;
    const row = at(760, 100), act = at(1200, 100), below = at(700, 400);
    const box = { querySelectorAll: () => [row, act, below] } as unknown as ParentNode;
    expect([hasLeft(act, box), hasLeft(row, box), hasLeft(below, box), hasLeft(at(1, 1), box)]).toEqual([true, false, false, false]);
  });
  it("draw a section's names after the cursor has rested and the key is up, with nothing to land on", () => {
    expect(peek).toMatch(/runGate\.wait\(\(\) => setId\(next\)\); \}, PEEK_REST_MS\)/);
    expect(peek).not.toMatch(/data-focus|<button/);
  });
  it("keep the title over a page that was opened, How to use as well", () => {
    expect(sheet).toContain("{page ? <><PanelHeader title={title} tools={tools} />{rowsBox}</>");
    expect(sheet).toContain('case "help": return { title, rows: helpNames() };');
  });
});
