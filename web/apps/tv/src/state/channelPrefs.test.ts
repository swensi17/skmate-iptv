import { describe, expect, it } from "vitest";
import type { Channel } from "@skmate/core";
import { dropHidden, loadHidden, withHidden, withoutHidden } from "./channelPrefs";
import { favKey } from "./favorites";

const ch = (name: string): Channel => ({ id: name, name, url: `http://x/${name}`, group: "g" } as Channel);

describe("hidden channels", () => {
  it("reads nothing where there is no storage", () => { expect(loadHidden()).toEqual({}); });
  it("hides by the channel's own key and shows it again", () => {
    const a = ch("A"), b = ch("B");
    const h = withHidden({}, a);
    expect(h[favKey(a)]).toBe("A");
    expect(dropHidden([a, b], h)).toEqual([b]);
    expect(dropHidden([a, b], withoutHidden(h, favKey(a)))).toEqual([a, b]);
  });
  it("hands back the same objects when nothing is hidden or changed", () => {
    const list = [ch("A")];
    expect(dropHidden(list, {})).toBe(list);
    const h = withHidden({}, list[0] as Channel);
    expect(withHidden(h, list[0] as Channel)).toBe(h);
    expect(withoutHidden(h, "nope")).toBe(h);
  });
});
