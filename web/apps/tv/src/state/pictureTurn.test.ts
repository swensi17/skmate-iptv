import { describe, expect, it, vi } from "vitest";
import { createLogoGate } from "@skmate/ui";
import { createPictureTurn } from "./pictureTurn";

describe("the pictures of a row that stays made", () => {
  const gate = () => createLogoGate({ set: () => 0, clear: () => undefined }, 220, 1);

  it("leave the queue while the row is far, and the row that is looked at loads first", () => {
    const all = gate(), far = createPictureTurn(all), here = createPictureTurn(all), log: string[] = [];
    all.request("busy", () => undefined);
    ["a", "b"].forEach((x) => far.request(x, () => log.push(x)));
    far.set(false);
    here.request("c", () => log.push("c"));
    all.done("busy"); all.done("c");
    expect(log).toEqual(["c"]);
    far.set(true);
    all.done("a"); all.done("b");
    expect(log).toEqual(["c", "a", "b"]);
  });
  it("one that has begun is loaded to its end, one of a card that is gone is not asked for", () => {
    const all = gate(), row = createPictureTurn(all), first = vi.fn(), gone = vi.fn();
    row.request("a", first);
    const cancel = row.request("b", gone);
    row.set(false); cancel(); row.set(true);
    all.done("a");
    expect(first).toHaveBeenCalledTimes(1);
    expect(gone).not.toHaveBeenCalled();
  });
  it("one asked for in a far row waits for the row", () => {
    const row = createPictureTurn(gate()), go = vi.fn();
    row.set(false);
    row.request("a", go);
    expect(go).not.toHaveBeenCalled();
    row.set(true);
    expect(go).toHaveBeenCalledTimes(1);
  });
});
