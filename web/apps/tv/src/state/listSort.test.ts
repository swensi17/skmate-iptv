import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { sorted } from "./listSort";

const ch = (id: string, name: string) => ({ id, name }) as Channel;
const list = [ch("1", "Рен"), ch("2", "Авто"), ch("3", "Моя")];
const ids = (x: readonly Channel[]) => x.map((c) => c.id).join("");

describe("the order of the channels", () => {
  it("keeps the playlist's own order", () => { expect(sorted(list, "provider", [])).toBe(list); });
  it("goes by name, both ways", () => {
    expect(ids(sorted(list, "az", []))).toBe("231");
    expect(ids(sorted(list, "za", []))).toBe("132");
  });
  it("puts the watched ones first, the rest as they were", () => { expect(ids(sorted(list, "recent", [list[2]!]))).toBe("312"); });
});
