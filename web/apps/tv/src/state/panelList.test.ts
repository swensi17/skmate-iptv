import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { backRow, panelList } from "./panelList";

const ch = (id: string, group: string): Channel => ({ id, name: id, group, url: `http://x/${id}` });
const all = [ch("a", "Кино"), ch("b", "Кино"), ch("c", "Спорт"), ch("d", "Спорт")];
const cats = [
  { key: "~all", channels: all }, { key: "~groups-head", channels: [], head: true },
  { key: "Кино", channels: all.slice(0, 2) }, { key: "Спорт", channels: all.slice(2) },
];

describe("the player's list after a search (#6504)", () => {
  it("is the category of the channel that plays, not what was found", () => {
    expect(panelList([all[3]!, all[0]!], all[3]!, "Спорт", cats)).toBe(cats[3]!.channels);
  });
  it("stays the list that plays while that is a category, in its own order", () => {
    const turned = [all[1]!, all[0]!];
    expect(panelList(turned, all[0]!, "Кино", cats)).toBe(turned);
    expect(panelList(all, all[0]!, "~all", cats)).toBe(all);
  });
  it("stays as it was for a channel the category does not hold", () => {
    const found = [all[0]!];
    expect(panelList(found, all[0]!, "Спорт", cats)).toBe(found);
  });
  it("the search comes back to the channel gone to, else to the row left from", () => {
    expect(backRow("ca", "a", "c")).toBe("cc");
    expect(backRow("pa-1", "a", "a")).toBe("pa-1");
    expect(backRow(null, null, "c")).toBeNull();
    expect(backRow("mfilm", null, "c")).toBe("mfilm");
  });
});
