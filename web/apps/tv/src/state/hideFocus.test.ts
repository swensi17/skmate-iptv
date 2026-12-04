import { describe, expect, it } from "vitest";
import { focusSurvivor, rowsAround } from "./hideFocus";

let focused = "";
const list = (ids: string[]) => ({
  querySelectorAll: () => ids.map((id) => ({ dataset: { focus: `ch-${id}` }, focus: () => { focused = `ch-${id}`; } })),
}) as unknown as ParentNode;

describe("the cursor after a channel is hidden", () => {
  it("notes the next rows first, then the ones before", () => {
    expect(rowsAround("ch-", "b", list(["a", "b", "c", "d"]))).toEqual(["ch-c", "ch-d", "ch-a"]);
    expect(rowsAround("ch-", "x", list(["a"]))).toEqual([]);
  });

  it("lands on the nearest row still there, passing over the copies hidden with it", () => {
    const ids = rowsAround("ch-", "b", list(["a", "b", "b2", "c"]));
    expect(focusSurvivor(ids, list(["a", "c"]))).toBe(true);
    expect(focused).toBe("ch-c");
  });

  it("goes up when the last row is hidden", () => {
    const ids = rowsAround("ch-", "b", list(["a", "b"]));
    focusSurvivor(ids, list(["a"]));
    expect(focused).toBe("ch-a");
  });
});
