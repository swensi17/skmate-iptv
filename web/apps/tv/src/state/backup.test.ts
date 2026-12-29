import { describe, expect, it } from "vitest";
import { buildBackup, clearCaches, parseBackup, restoreBackup } from "./backup";

function fakeStore(initial: Record<string, string>) {
  const m = new Map(Object.entries(initial));
  return {
    get length() { return m.size; },
    key: (i: number) => Array.from(m.keys())[i] ?? null,
    getItem: (k: string) => m.get(k) ?? null,
    setItem: (k: string, v: string) => { m.set(k, v); },
    removeItem: (k: string) => { m.delete(k); },
    keys: () => Array.from(m.keys()),
  };
}

describe("backup", () => {
  const data = {
    "skmate.settings.v1": "{}", "skmate.playlists.v1": "[1]", "skmate.favorites.v1@p1": "[]",
    "skmate.cache.1": "BIG", "skmate.epg.1": "BIG", "other.app": "x",
  };
  it("keeps the viewer's choices and leaves out caches and strangers", () => {
    const b = buildBackup(fakeStore(data), 5);
    expect(Object.keys(b.items).sort()).toEqual(["skmate.favorites.v1@p1", "skmate.playlists.v1", "skmate.settings.v1"]);
    expect(b.at).toBe(5);
  });
  it("takes the sound along: its language, the tracks picked and the player they are heard on", () => {
    const kept = { "skmate.settings.v1": '{"audioLang":"rus"}', "skmate.itemPrefs.v1": '{"a":{"audio":"rus"}}', "skmate.hlsSubs.a": "1", "skmate.avplay.a": "1" };
    const target = fakeStore({});
    restoreBackup(parseBackup(JSON.stringify(buildBackup(fakeStore(kept))))!, target);
    for (const k of Object.keys(kept)) expect(target.getItem(k)).toBe(kept[k as keyof typeof kept]);
  });
  it("round-trips through text and restores into a store", () => {
    const text = JSON.stringify(buildBackup(fakeStore(data)));
    const back = parseBackup(text);
    expect(back).not.toBeNull();
    const target = fakeStore({});
    expect(restoreBackup(back!, target)).toBe(3);
    expect(target.getItem("skmate.playlists.v1")).toBe("[1]");
  });
  it("refuses a file that is not ours or carries foreign keys", () => {
    expect(parseBackup("not json")).toBeNull();
    expect(parseBackup('{"app":"other","version":1,"items":{}}')).toBeNull();
    const sneaky = parseBackup('{"app":"skmate-web","version":1,"items":{"evil.key":"x","skmate.settings.v1":"{}"}}');
    expect(Object.keys(sneaky!.items)).toEqual(["skmate.settings.v1"]);
  });
  it("puts nothing of another TV's own run over this one's", () => {
    const b = parseBackup('{"app":"skmate-web","version":1,"items":{"skmate.ota.v1":"x","skmate.pair.a":"x","skmate.msx":"1","skmate.msx.preview":"1","skmate.settings.v1":"{}"}}');
    expect(Object.keys(b!.items).sort()).toEqual(["skmate.msx.preview", "skmate.settings.v1"]);
  });
  it("replaces what was here: no downloads of the old playlists, no keys the copy does not have", () => {
    const here = fakeStore({ ...data, "skmate.ota.v1": "mine", "skmate.reminders.v1": "[]" });
    restoreBackup({ app: "skmate-web", version: 1, at: 0, items: { "skmate.playlists.v1": "[2]", "skmate.settings.v1": "{}" } }, here);
    expect(here.getItem("skmate.playlists.v1")).toBe("[2]");
    expect(here.getItem("skmate.cache.1")).toBeNull();
    expect(here.getItem("skmate.reminders.v1")).toBeNull();
    expect(here.getItem("skmate.ota.v1")).toBe("mine");
    expect(here.getItem("other.app")).toBe("x");
  });
  it("a store too full for it keeps what it had", () => {
    const here = fakeStore({ "skmate.settings.v1": "{}", "skmate.playlists.v1": "[1]" });
    const set = here.setItem;
    here.setItem = (k, v) => { if (v === "HUGE") throw new Error("quota"); set(k, v); };
    const b = { app: "skmate-web" as const, version: 1 as const, at: 0, items: { "skmate.settings.v1": "{2}", "skmate.favorites.v1": "HUGE" } };
    expect(restoreBackup(b, here)).toBe(0);
    expect(here.getItem("skmate.settings.v1")).toBe("{}");
    expect(here.getItem("skmate.playlists.v1")).toBe("[1]");
  });
  it("clears only the caches", () => {
    const s = fakeStore(data);
    expect(clearCaches(s)).toBe(2);
    expect(s.keys().sort()).toEqual(["other.app", "skmate.favorites.v1@p1", "skmate.playlists.v1", "skmate.settings.v1"]);
  });
});
