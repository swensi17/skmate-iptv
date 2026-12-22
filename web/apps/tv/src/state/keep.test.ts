import { describe, expect, it } from "vitest";
import { ownItems, putBack } from "./keep";

const store = (init: Record<string, string> = {}, full = false) => {
  const m = new Map(Object.entries(init));
  return { get length() { return m.size; }, key: (i: number) => [...m.keys()][i] ?? null, getItem: (k: string) => m.get(k) ?? null,
    setItem: (k: string, v: string) => { if (full) throw new Error("quota"); m.set(k, v); } };
};
// No "skmate.profiles.v1": it is there only once a second profile was made.
const own = { "skmate.settings.v1": "{\"theme\":\"dark\"}", "skmate.playlists.v1": "{\"list\":[{\"url\":\"http://x\"}]}" };

describe("the second copy of the viewer's data", () => {
  it("keeps what the viewer set up, without caches and passing keys", () => {
    expect(ownItems(store({ ...own, "skmate.cache.a": "x", "skmate.ota.v1": "x", "skmate.update.at": "1" }))).toEqual(own);
    expect(ownItems(store({ "skmate.settings.v1": "{}", "skmate.playlists.v1": "{\"list\":[]}" }))).toBeNull();
  });
  it("comes back only into an emptied store", () => {
    const s = store();
    expect(putBack(own, s)).toBe(true);
    expect(s.getItem("skmate.playlists.v1")).toBe(own["skmate.playlists.v1"]);
    expect(putBack(own, store({ "skmate.settings.v1": "{}" }))).toBe(false);
    expect(putBack(undefined, store())).toBe(false);
    expect(putBack(own, store({}, true))).toBe(false); // a store that takes nothing: no reload in a circle
  });
});
