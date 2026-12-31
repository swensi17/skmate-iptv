import { xtreamGuide } from "./playlists";
import { readFileSync } from "node:fs";
import { createCipheriv, pbkdf2Sync, webcrypto } from "node:crypto";
import { strToU8, zipSync } from "fflate";
import { describe, expect, it, vi } from "vitest";
import type { Channel } from "@skmate/core";
import { copyLike, keepLeft, keptLeft, readCopy, restoreCopy, unableWhy } from "./androidBackup";
import { buildBackup, restoreBackup } from "./backup";
import { migrateFavorites } from "./favorites";
import { hashPin } from "@skmate/core";
import { loadPlace, savePlace } from "./place";
import { isLocked, setPinHash } from "./scope";
import { leftLines, pinless } from "../views/RestoreLeft";

if (typeof crypto === "undefined" || !crypto.subtle) vi.stubGlobal("crypto", webcrypto);

const store = (init: Record<string, string> = {}): Storage => {
  const m = new Map(Object.entries(init));
  return { get length() { return m.size; }, key: (i: number) => Array.from(m.keys())[i] ?? null, getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); }, removeItem: (k: string) => { m.delete(k); }, clear: () => m.clear() } as Storage;
};
const at = (b: { items: Record<string, string> }, key: string): any => JSON.parse(b.items[key] ?? "null");

const PASS = "тайна 1";
const seal = (key: Buffer, plain: Uint8Array) => { const iv = Buffer.alloc(12, 7), c = createCipheriv("aes-256-gcm", key, iv); return { iv, ct: Buffer.concat([c.update(plain), c.final(), c.getAuthTag()]) }; };
const keyOf = (salt: Buffer) => pbkdf2Sync(PASS, salt, 1000, 32, "sha256");
const block = (salt: Buffer) => ({ scheme: "x", kdf: "PBKDF2WithHmacSHA256", iterations: 1000, salt: salt.toString("base64") });

/** backup.json as BackupManager.kt writes it; [key]: with a password, so the secrets are in it. */
function json(key?: Buffer) {
  const secret = (v: string) => { if (!key) return null; const s = seal(key, Buffer.from(v)); return { iv: s.iv.toString("base64"), ct: s.ct.toString("base64") }; };
  const source = { username: null, password: null, mac: null, epgUrl: null, syncLive: true };
  return {
    version: 25, sections: ["SOURCES", "FAVORITES", "SETTINGS"],
    profiles: [{ id: 3, name: "Дом", avatarColor: 1, avatarId: 0, isKids: false, createdAt: 1, pinHash: null }, { id: 4, name: "Дети", avatarColor: 1, isKids: true, pinHash: null }],
    activeProfileId: 3, defaultSourceId: 12,
    sources: [
      { ...source, id: 11, name: "Первый", type: "M3U", url: "http://lists.example/one.m3u", epgUrl: "http://guide.example/one.xml.gz" },
      { ...source, id: 12, name: "Второй", type: "M3U", url: "https://lists.example/two.m3u8" },
      { ...source, id: 13, name: "Логин", type: "XTREAM", url: "http://portal.example:8080", username: "u", password: secret("p&1") },
      { ...source, id: 14, name: "С устройства", type: "M3U", url: "content://media/1" },
      { ...source, id: 15, name: "Новое", type: "FUTURE", url: "x" },
    ],
    links: [{ profileId: 3, sourceId: 11 }, { profileId: 3, sourceId: 12 }, { profileId: 3, sourceId: 13 }, { profileId: 4, sourceId: 12 }],
    epgSources: JSON.stringify([{ id: -1, name: "Гид", url: "https://guide.example/all.xml" }]),
    userData: [
      { t: "LIVE", src: 12, rid: "77", name: "Кино | HD", p: 3, kind: "fav", at: 20 },
      { t: "LIVE", src: 11, name: "Новости", p: 3, kind: "fav", at: 10 },
      { t: "LIVE", src: 13, rid: "5", name: "Спорт", p: 3, kind: "fav", at: 30 },
      { t: "MOVIE", src: 13, rid: "9", name: "Фильм", p: 3, kind: "fav", at: 1 },
      { t: "LIVE", src: 12, name: "Мульт", p: 4, kind: "fav", at: 1 },
      { t: "LIVE", src: 12, name: "Мульт", p: 3, kind: "his", at: 1 },
    ],
    settings: { theme_mode: "OLED", accent_color: "GREEN", seek_step_sec: 30, cyclic_scroll: true, live_engine: "MPV", hw_decoding: false, ui_language: "uz", font_size_percent: 900, live_latency_mode: "STABLE", unknown_key: 1, constructor: 1, default_zoom: "FILL" },
    device: { model: "x" }, wallpaper: "w.jpg",

  };
}
const zip = (o: unknown) => zipSync({ "backup.json": strToU8(JSON.stringify(o, null, 2)), "wallpaper/w.jpg": new Uint8Array(5000).fill(9) });
const own = (b: Uint8Array) => `data:application/octet-stream;base64,${Buffer.from(b).toString("base64")}`;
function sealed(whole?: unknown): string {
  const inner = Buffer.alloc(16, 1), outer = Buffer.alloc(16, 2), o = whole ?? { ...json(keyOf(inner)), crypto: block(inner) };
  const s = seal(keyOf(outer), zip(o)), head = Buffer.from(JSON.stringify(block(outer))), size = Buffer.alloc(4);
  size.writeUInt32BE(head.length);
  return own(Buffer.concat([Buffer.from("OWNTVBK1"), size, head, s.iv, s.ct]));
}
const good = async (text: string, here = store(), password?: string) => {
  const r = await readCopy(text, here, password);
  if (r === null || typeof r === "string") throw new Error(`not read: ${r}`);
  return r;
};

describe("a backup of the Android app", () => {
  it("puts its playlists, favourites, guides and settings on an empty TV; what cannot be used is passed over", async () => {
    const r = await good(own(zip(json()))), here = store();
    expect(r.android).toBe(true);
    expect(r.left).toEqual({ xtream: ["Логин"], other: [], pin: [] }); // those no profile has are not missed
    expect(restoreBackup(r.copy, here)).toBeGreaterThan(3);
    const b = buildBackup(here);
    expect(at(b, "skmate.profiles.v1")).toEqual({ profiles: [{ id: "main", name: "Дом" }, { id: "p1", name: "Дети", kids: true }], activeId: "main" });
    expect(at(b, "skmate.playlists.v1")).toEqual({ list: [{ id: "1", name: "Первый", url: "http://lists.example/one.m3u" }, { id: "2", name: "Второй", url: "https://lists.example/two.m3u8" }], activeId: "2" });
    expect(at(b, "skmate.playlists.v1@p1").list.map((p: { name: string }) => p.name)).toEqual(["Второй"]);
    expect(at(b, "skmate.favorites.v1")).toEqual(["a1|1||Новости", "a1|2|77|Кино | HD"]);
    expect(at(b, "skmate.favorites.v1@p1")).toEqual(["a1|1||Мульт"]);
    expect(at(b, "skmate.settings.v1")).toEqual({
      theme: "black", accent: "green", seekStep: 30, listWrap: true, language: "uz", liveLatency: "stable", buffer: 60, zoomMode: "crop", aspect: "cover",
      epgSources: [{ id: "own:https://guide.example/all.xml", name: "Гид", url: "https://guide.example/all.xml" }, { id: "own:http://guide.example/one.xml.gz", name: "guide.example / one.xml", url: "http://guide.example/one.xml.gz" }],
    });
  });
  it("adds to what is here and takes nothing away; the same copy twice changes nothing more", async () => {
    const here = store({
      "skmate.profiles.v1": JSON.stringify({ profiles: [{ id: "main", name: "дом" }], activeId: "main" }),
      "skmate.playlists.v1": JSON.stringify({ list: [{ id: "4", name: "Мой", url: "http://my.example/a.m3u" }, { id: "5", name: "Был", url: "http://lists.example/one.m3u" }], activeId: "4" }),
      "skmate.playlistSeq.v1": "8", "skmate.favorites.v1": '["f3|Мой канал|http://my.example/1"]', "skmate.settings.v1": '{"theme":"light","rowSize":96}', "skmate.history.v1": '["x"]',
    });
    restoreBackup((await good(own(zip(json())), here)).copy, here);
    const b = buildBackup(here);
    expect(at(b, "skmate.playlists.v1").list.map((p: { id: string; name: string }) => [p.id, p.name])).toEqual([["4", "Мой"], ["5", "Был"], ["9", "Второй"]]);
    expect(at(b, "skmate.playlists.v1").activeId).toBe("4");
    expect(at(b, "skmate.favorites.v1")).toEqual(["f3|Мой канал|http://my.example/1", "a1|5||Новости", "a1|9|77|Кино | HD"]);
    expect(at(b, "skmate.settings.v1")).toMatchObject({ theme: "black", rowSize: 96 });
    expect(b.items["skmate.history.v1"]).toBe('["x"]');
    restoreBackup((await good(own(zip(json())), here)).copy, here);
    expect(buildBackup(here).items).toEqual(b.items);
  });
  it("asks for the password of a sealed copy, and with it brings the Xtream login too", async () => {
    const text = sealed();
    expect(copyLike(text)).toBe(true);
    expect(await readCopy(text, store())).toBe("password");
    expect(await readCopy(text, store(), "не та")).toBe("wrong");
    const r = await good(text, store(), PASS);
    expect(r.left).toEqual({ xtream: [], other: [], pin: [] });
    expect(at(r.copy, "skmate.playlists.v1").list[2]).toEqual({ id: "3", name: "Логин", url: "http://portal.example:8080/get.php?username=u&password=p%261&type=m3u_plus&output=m3u8" });
  });
  it("reads the JSON of the oldest Android copies, this app's own copy under any name, and nothing else", async () => {
    expect((await good(JSON.stringify(json()))).android).toBe(true);
    expect((await good(own(strToU8(JSON.stringify(json()))))).android).toBe(true);
    const mine = '{"app":"skmate-web","version":1,"at":5,"items":{"skmate.settings.v1":"{}"}}';
    for (const text of [mine, own(strToU8(mine))]) expect(await good(text)).toEqual({ copy: JSON.parse(mine), android: false, left: { xtream: [], other: [], pin: [] } });
    for (const text of ["", "нет", "{}", '{"version":1}', own(new Uint8Array([1, 2, 3])), own(zipSync({ "a.txt": strToU8("x") })), own(zip(json()).slice(0, 200)), own(strToU8("OWNTVBK1"))]) expect(await readCopy(text, store(), "x"), text.slice(0, 60)).toBeNull();
  });
  it("restarts on the channels, not in the settings, when something is left to say", () => {
    vi.stubGlobal("sessionStorage", store());
    savePlace({ section: "live", guideAsLive: false, sheet: "backup" });
    keepLeft({ xtream: [], other: [], pin: [] }, store());
    expect(loadPlace()?.sheet).toBe("backup"); // all came over: back where the viewer was
    keepLeft({ xtream: ["A"], other: [], pin: [] }, store());
    expect(loadPlace()).toBeNull();
    vi.stubGlobal("sessionStorage", undefined);
  });

  it("names what did not come after the restart, until it is read, and is silent when all came (#6655)", async () => {
    const o = json();
    o.links.push({ profileId: 3, sourceId: 14 });
    const r = await good(own(zip(o))), here = store();
    keepLeft(r.left, here);
    expect(leftLines(keptLeft(here))).toEqual(["Add Xtream again, the backup has no password: Логин", "Will not open here: С устройства"]);
    expect(buildBackup(here).items).toEqual({}); // not a part of a copy, and a restore does not take it away
    keepLeft({ xtream: [], other: [], pin: [] }, here);
    expect(here.length).toBe(0);
    expect(leftLines(keptLeft(here))).toEqual([]);
    for (const bad of ["", "{", "[]", '{"xtream":5}']) expect(keptLeft(store({ "skmate.restoreLeft": bad }))).toBeNull();
    // The login added again by hand: the same copy finds it, with its favourite, and nothing is missed.
    const url = "http://portal.example:8080/get.php?username=u&password=mine&type=m3u_plus&output=m3u8";
    const again = await good(own(zip(json())), store({ "skmate.playlists.v1": JSON.stringify({ list: [{ id: "1", name: "Дом", url }], activeId: "1" }) }));
    expect(again.left).toEqual({ xtream: [], other: [], pin: [] });
    expect(at(again.copy, "skmate.playlists.v1").list.filter((p: { url: string }) => p.url === url)).toHaveLength(1);
    expect(at(again.copy, "skmate.favorites.v1")).toContain("a1|1|5|Спорт");
  });
  it("keeps a profile closed whose PIN the copy does not have, and says so until a new one is set", async () => {
    const o = json() as any;
    o.profiles[0].pinLocked = true; o.profiles[1].pinLocked = true;
    const here = store();
    expect(await restoreCopy(own(zip(o)), here)).toBeGreaterThan(3);
    let book = JSON.parse(here.getItem("skmate.profiles.v1")!);
    expect(book.profiles).toEqual([{ id: "main", name: "Дом", pinLost: true }, { id: "p1", name: "Дети", kids: true, pinLost: true }]);
    expect(book.profiles.map(isLocked)).toEqual([true, true]);
    expect(leftLines(keptLeft(here), book.profiles)).toEqual(["Add Xtream again, the backup has no password: Логин", "Set the PIN again: Дом, Дети"]);
    book = setPinHash(book, "main", hashPin("1234"));
    expect(book.profiles[0]).not.toHaveProperty("pinLost");
    expect(pinless(keptLeft(here), book.profiles).map((p) => p.name)).toEqual(["Дети"]);
    here.setItem("skmate.profiles.v1", JSON.stringify(book)); // the same copy again: the new PIN stays
    await restoreCopy(own(zip(o)), here);
    expect(JSON.parse(here.getItem("skmate.profiles.v1")!)).toEqual(book);
    expect(keptLeft(here)!.pin).toEqual(["p1"]);
  });
  it("brings the PIN itself from a copy with a password, for the first profile as well", async () => {
    const salt = Buffer.alloc(16, 3), key = keyOf(salt), o = json(key) as any, pin = hashPin("4321"), s = seal(key, Buffer.from(pin));
    o.crypto = block(salt); o.profiles[0].pinLocked = true; o.profiles[0].pinHash = { iv: s.iv.toString("base64"), ct: s.ct.toString("base64") };
    const here = store(), text = sealed(o);
    expect(await restoreCopy(text, here)).toBe("password");
    expect(here.length).toBe(0);
    expect(await restoreCopy(text, here, "не та")).toBe("wrong");
    expect(await restoreCopy(text, here, PASS)).toBeGreaterThan(3);
    expect(JSON.parse(here.getItem("skmate.profiles.v1")!).profiles[0]).toEqual({ id: "main", name: "Дом", pinHash: pin });
    expect(keptLeft(here)).toBeNull();
  });
  it("says that a sealed copy cannot be opened here before it asks for a password; a plain one still opens", async () => {
    const text = sealed();
    vi.stubGlobal("crypto", { getRandomValues: () => undefined }); // a page by http
    try {
      for (const p of [undefined, PASS]) expect(await restoreCopy(text, store(), p)).toBe("unable");
      expect(await restoreCopy(own(zip(json())), store())).toBeGreaterThan(3);
      expect(await restoreCopy("нет", store())).toBe("broken");
      vi.stubGlobal("crypto", { subtle: { importKey: () => Promise.reject(new Error("NotSupported")) } }); // an engine that does not know the way
      expect(await restoreCopy(text, store(), PASS)).toBe("unable");
    } finally { vi.stubGlobal("crypto", webcrypto); }
    expect([unableWhy({ protocol: "http:" }, false), unableWhy({ protocol: "http:" }, true), unableWhy({ protocol: "https:" }, true), unableWhy({ protocol: "file:" }, undefined)]).toEqual(["bkNeedHttps", "bkNoSealed", "bkNoSealed", "bkNoSealed"]);
  });
  it("is read the same way wherever a backup can be picked: the first start, Settings, the phone", () => {
    for (const f of ["Wizard", "BackupPanel", "PhoneCopy"]) {
      const code = readFileSync(new URL(`../views/${f}.tsx`, import.meta.url), "utf8");
      expect(code, f).toMatch(/await (restoreCopy|readCopy)\(text, localStorage, password\)/);
      expect(code, f).toMatch(/type="password"/);
      expect(code, f).toContain("unableWhy()");
    }
  });
  it("does not keep the guide of an Xtream login beside it, with the password an older Android app left in the copy", async () => {
    const guide = (url: string, id: number) => ({ id, name: `Г${id}`, url });
    const copy = (password: string | null) => own(zip({
      version: 25, profiles: [{ id: 1, name: "Дом" }], links: [{ profileId: 1, sourceId: 1 }, { profileId: 1, sourceId: 2 }],
      sources: [{ id: 1, type: "XTREAM", name: "X", url: "http://panel.example:8080/c/", username: "ulogin", password }, { id: 2, type: "M3U", name: "M", url: "http://list.example/get.php?username=u2&password=p2&type=m3u" }],
      epgSources: JSON.stringify([guide("http://panel.example:8080/c/xmltv.php?username=ulogin&password=psecret", -1), guide("http://list.example/xmltv.php?username=u2&password=p2", -2),
        guide("http://panel.example:8080/xmltv.php?username=other&password=p3", -3), guide("https://guide.example/all.xml", -4), { id: -5, name: "X", url: "", sourceId: 1 }]),
    }));
    const bare = (await good(copy(null))).copy;
    expect(JSON.stringify(bare)).not.toContain("psecret");
    expect(at(bare, "skmate.settings.v1").epgSources.map((x: { name: string }) => x.name)).toEqual(["Г-3", "Г-4"]);
    const full = (await good(copy("psecret"))).copy, url = at(full, "skmate.playlists.v1").list[0].url;
    expect([url, xtreamGuide(url)]).toEqual(["http://panel.example:8080/get.php?username=ulogin&password=psecret&type=m3u_plus&output=m3u8", "http://panel.example:8080/xmltv.php?username=ulogin&password=psecret"]);
    expect(at(full, "skmate.settings.v1").epgSources).toHaveLength(2);
  });
  it("brings the favourite films and shows of an Xtream login by their numbers, those of a playlist by link are passed over", async () => {
    const fav = (t: string, src: number, rid: string | null, p: number, at: number) => ({ t, src, rid, name: "Н", p, kind: "fav", at });
    const o = { version: 25, profiles: [{ id: 1, name: "Дом" }, { id: 2, name: "Дача" }], sources: [{ id: 1, type: "M3U", name: "M", url: "http://list.example/a.m3u" }, { id: 2, type: "XTREAM", name: "X", url: "http://panel.example", username: "u", password: "p" }],
      links: [{ profileId: 1, sourceId: 1 }, { profileId: 1, sourceId: 2 }, { profileId: 2, sourceId: 2 }],
      userData: [fav("MOVIE", 2, "3", 1, 1), fav("SERIES", 2, "44", 1, 2), fav("MOVIE", 1, "Фильм\u0001Группа", 1, 3), fav("MOVIE", 2, null, 1, 4), fav("MOVIE", 2, "9", 2, 5), { ...fav("MOVIE", 2, "8", 1, 6), kind: "hist" }] };
    const here = store({ "skmate.vodFavorites.v1": '["7|movie|1"]' });
    for (let i = 0; i < 2; i++) restoreBackup((await good(own(zip(o)), here)).copy, here);
    const b = buildBackup(here);
    expect([at(b, "skmate.vodFavorites.v1"), at(b, "skmate.vodFavorites.v1@p1")]).toEqual([["7|movie|1", "2|series|44", "2|movie|3"], ["1|movie|9"]]);
  });
  it("lives through a copy with odd values in it", async () => {
    const o = { version: 25, profiles: [null, { id: "x" }], sources: [null, { id: 1, type: "M3U" }, { id: 2, type: "M3U", name: 5, url: "http://a.example/x.m3u" }], links: 5, userData: [null, { kind: "fav", t: "LIVE", name: "А", src: 2, p: 1 }], epgSources: "{", settings: [] };
    expect(at((await good(own(zip(o)))).copy, "skmate.playlists.v1").list).toEqual([{ id: "1", name: "a.example", url: "http://a.example/x.m3u" }]);
  });
  it("is the file the phone's page sends: the JSON of the ZIP, or the sealed file whole", async () => {
    const page = readFileSync(new URL("../../public/copy/index.html", import.meta.url), "utf8"), from = page.indexOf("function b64u("), a = page.indexOf("function android(b)");
    const code = `${page.slice(from, page.indexOf("function unb64u"))}${page.slice(page.indexOf("function through("), page.indexOf("function open("))}${page.slice(a, page.indexOf("function told("))}; return android;`;
    const android = new Function(code)() as (b: Uint8Array) => Promise<string>;
    const plain = await android(new Uint8Array(zip(json())));
    expect(JSON.parse(plain)).toEqual(json());
    expect(copyLike(plain)).toBe(true);
    const text = sealed(), whole = await android(new Uint8Array(Buffer.from(text.slice(text.indexOf(",") + 1), "base64")));
    expect(whole).toBe(text);
    await expect(android(new Uint8Array(300))).rejects.toThrow("bad");
  });
});

describe("favourites from an Android backup", () => {
  const c = (id: string, name: string, url: string, more: Partial<Channel> = {}): Channel => ({ id, name, url, group: "", ...more });
  it("become the channels of their own playlist, by name and by the provider's number", () => {
    const favs = new Set(["a1|2|77|Кино | HD", "a1|2||Новости", "a1|3||Спорт", "a1|2||Нет такого"]);
    const list = [c("1", "Кино | HD", "http://s/live/u/p/76.m3u8"), c("2", "Кино | HD", "http://s/live/u/p/77.m3u8?t=1"), c("3", "Мои новости", "http://s/3", { ownName: "Новости" }), c("4", "Спорт", "http://s/4")];
    expect(Array.from(migrateFavorites(favs, list, undefined, "2")!)).toEqual(["f3|Кино | HD|http://s/live/u/p/77.m3u8?t=1", "f3|Новости|http://s/3", "a1|3||Спорт", "a1|2||Нет такого"]);
    expect(migrateFavorites(favs, list, undefined, "8")).toBeNull();
    expect(migrateFavorites(favs, list)).toBeNull();
  });
  it("find their playlist where all are read together", () => {
    const list = [c("1@1", "Спорт", "http://a/4"), c("1@3", "Спорт", "http://b/4")];
    expect(Array.from(migrateFavorites(new Set(["a1|3||Спорт"]), list, undefined, "*all")!)).toEqual(["f3|Спорт|http://b/4"]);
  });
});
