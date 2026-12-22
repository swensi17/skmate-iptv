import { describe, expect, it, vi } from "vitest";
import { comparer } from "./collate";

const names = ["ТНТ", "Ёж", "Первый канал", "arte", "Беларусь 1", "ZDF", "Елка", "2x2", "первый HD", "Россия 24"];

describe("sorting by name", () => {
  it("the order localeCompare gives", () => {
    expect([...names].sort(comparer("ru"))).toEqual([...names].sort((a, b) => a.localeCompare(b, "ru")));
  });
  it("one collator however many times it is asked for", () => {
    const made = vi.spyOn(Intl, "Collator");
    comparer("pl"); comparer("pl"); [...names].sort(comparer("pl"));
    expect(made).toHaveBeenCalledTimes(1);
    made.mockRestore();
  });
});
