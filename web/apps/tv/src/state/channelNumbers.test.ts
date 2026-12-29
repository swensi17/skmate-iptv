import type { Channel } from "@skmate/core";
import { expect, it } from "vitest";
import { channelNumbers, placesInGroups } from "./channelNumbers";

const list = [["a", "Кино"], ["b", "Спорт"], ["c", "Кино"], ["d", undefined], ["e", "Спорт"]].map(([id, group]) => ({ id, group }) as unknown as Channel);

it("numbers one run for all, or each group from one", () => {
  expect([...channelNumbers(list).values()]).toEqual([1, 2, 3, 4, 5]);
  expect([...placesInGroups(list).values()]).toEqual([1, 1, 2, 1, 2]);
});
