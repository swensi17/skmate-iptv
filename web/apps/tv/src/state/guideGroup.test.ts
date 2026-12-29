import { expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { guideGroups, keepGuideGroup, openingGroup, rowsOf } from "./guideGroup";

const ch = (id: string, group: string): Channel => ({ id, name: id, url: `http://h/${id}`, group }) as Channel;
const all = [ch("a", "Кино"), ch("b", "Спорт"), ch("c", "Кино")];
const none = new Set<string>();

it("the guide shows one group, or every channel", () => {
  expect(guideGroups(all)).toEqual(["Кино", "Спорт"]);
  expect(rowsOf(all, "Кино", none).map((c) => c.id)).toEqual(["a", "c"]);
  expect(rowsOf(all, null, none)).toBe(all);
});
it("opens on the group left last, and on all when the channel watched is in another one or the group has gone", () => {
  keepGuideGroup("Кино");
  expect(openingGroup(all, "c", none)).toBe("Кино");
  expect(openingGroup(all, "b", none)).toBeNull();
  keepGuideGroup("Нет такой");
  expect(openingGroup(all, null, none)).toBeNull();
});
