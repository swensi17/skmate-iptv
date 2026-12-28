import { expect, it } from "vitest";
import { buildBackup, parseBackup, restoreBackup } from "./backup";
import { newKey } from "./pairCrypto";
import { copyLink, openCopy, sealCopy, TooBig } from "./phoneCopy";
import type { RelayCode } from "./phoneRelay";

const code = (): RelayCode => ({ code: "123456", secret: "s/=", until: 0, key: newKey(), way: "1" });

it("a backup goes sealed, short or long, and opens only with its own key", async () => {
  for (const text of ['{"a":"Первый"}', `{"a":"${Array.from({ length: 30_000 }, (_, i) => `Канал ${i}`).join(",")}"}`]) {
    const c = code(), p = await sealCopy(c, text);
    expect(p.kind).toBe("backup");
    expect(p.text!.startsWith("{") && p.text!.length < 200_000 && !/Первый|Канал/.test(p.text!)).toBe(true); // what the service asks for, and nothing to read in it
    expect(await openCopy(c, p)).toBe(text);
    expect(await openCopy({ ...c, key: newKey() }, p)).toBeNull();
    expect(await openCopy({ ...c, code: "654321" }, p)).toBeNull();
  }
});
it("a plain backup sent by someone who guessed the code is not taken", async () => {
  expect(await openCopy(code(), { kind: "backup", text: '{"app":"skmate-web","version":1,"items":{"a":"b"}}' })).toBeNull();
});
it("one too large is said so", async () => {
  await expect(sealCopy(code(), Array.from({ length: 60_000 }, () => Math.random().toString(36)).join(""))).rejects.toBeInstanceOf(TooBig);
});
it("the key and the secret stay behind the #, which no server gets", () => {
  const c = code();
  for (const way of ["save", "load"] as const) expect(copyLink(c, way).split("#")[0]).not.toMatch(new RegExp(`${c.key}|s/=|s%2F`));
});

it("everything set up comes back after the app was removed: profiles, playlists, favourites, history, settings (#5552, #5566, #5568)", async () => {
  const store = (m: Map<string, string>) => ({ get length() { return m.size; }, key: (i: number) => [...m.keys()][i] ?? null, getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); }, removeItem: (k: string) => { m.delete(k); } });
  const mine: Array<[string, string]> = ["profiles.v1", "playlists.v1", "playlists.v1@p2", "settings.v1", "settings.v1@p2", "favorites.v1", "history.v1", "channelOrder.v1", "channelEdits.v1", "liveCategories.v1", "reminders.v1", "progress.v1", "vodFavorites.v1", "itemPrefs.v1", "engineFor.v1", "archiveResume.v1"]
    .map((k) => [`skmate.${k}`, JSON.stringify({ k, name: "Первый канал", list: Array.from({ length: 300 }, (_, i) => `канал ${i} ${k}`) })]);
  const old = new Map([...mine, ["skmate.cache.1", "#EXTM3U"], ["skmate.ota.v1", "{}"]]);
  const c = code();
  const file = await openCopy(c, await sealCopy(c, JSON.stringify(buildBackup(store(old)), null, 1)));
  const anew = new Map([["skmate.settings.v1", "{}"], ["skmate.ota.v1", "this one's"]]);
  expect(restoreBackup(parseBackup(file!)!, store(anew))).toBe(mine.length);
  for (const [k, v] of mine) expect(anew.get(k)).toBe(v);
  expect(anew.get("skmate.ota.v1")).toBe("this one's");
});
