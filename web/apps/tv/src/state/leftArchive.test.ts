import { describe, expect, it } from "vitest";
import type { Programme } from "@skmate/epg";
import { recordedAt } from "./leftArchive";

const H = 3_600_000;
const prog = (start: number, title: string): Programme => ({ start: start * H, stop: (start + 1) * H, title });

describe("the programme of a recording", () => {
  const opened = prog(10, "Концерт");
  const today = [prog(60, "Новости"), prog(61, "Погода")];
  it("is the one that was opened while the guide in memory starts later, and nothing false follows it (#4747)", () => {
    expect(recordedAt(today, 10.5 * H, opened, "МУЗ ТВ", (from) => from >= 57 * H)).toEqual({ now: opened, next: null });
  });
  it("is the guide's once it is read that far back", () => {
    const list = [prog(10, "Концерт целиком"), prog(11, "Танцы"), ...today];
    expect(recordedAt(list, 10.5 * H, opened, "МУЗ ТВ", () => true)).toEqual({ now: list[0], next: list[1] });
  });
  it("is not told of an hour with no guide at all, which carries the channel's own name", () => {
    expect(recordedAt([], 10.5 * H, prog(10, "МУЗ ТВ"), "МУЗ ТВ", () => true).now).toBeNull();
  });
});
