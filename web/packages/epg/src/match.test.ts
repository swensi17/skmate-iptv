import { describe, expect, it } from "vitest";
import { GuideIndex } from "./match";

describe("the index of a guide's names, built in slices", () => {
  const names = Array.from({ length: 200 }, (_, i) => ({ id: `ch${i}`, name: `Спорт Канал ${i}` }));
  it("offers the thread back every few names and finds what the index built at once finds", async () => {
    let pauses = 0;
    const sliced = await GuideIndex.build(names, () => { pauses++; });
    expect(pauses).toBeGreaterThanOrEqual(names.length / 30);
    const whole = new GuideIndex(names);
    for (const q of ["Спорт Канал 7 HD", "спорт-канал 199", "нет такого"]) expect(sliced.best(q)).toEqual(whole.best(q));
  });
});
