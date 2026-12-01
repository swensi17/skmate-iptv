import { describe, expect, it } from "vitest";
import type { Movie } from "@skmate/core";
import { sorted } from "./VodView";

const m = (id: string, year?: number): Movie => ({ id, name: id, ...(year ? { year } : {}) } as Movie);

describe("films by year", () => {
  it("puts the newest first, those with no year last, the provider's order inside a year", () => {
    const list = [m("a", 2019), m("b"), m("c", 2026), m("d", 2019), m("e", 2025)];
    expect(sorted(list, "year").map((x) => x.id)).toEqual(["c", "e", "a", "d", "b"]);
    expect(sorted(list, "provider").map((x) => x.id)).toEqual(["a", "b", "c", "d", "e"]);
  });
});
