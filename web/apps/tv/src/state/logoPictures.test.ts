import { afterEach, describe, expect, it, vi } from "vitest";
import type { Channel } from "@skmate/core";
import { buildBackup, parseBackup } from "./backup";
import { applyEdits, loadEdits, saveEdits } from "./channelEdits";
import { followList } from "./followList";
import { FOLDER_KEY, isLogoRef, isPicture, LogoNames, PICTURE_CHARS, SIDES, shrink, stemOf, usedPictures } from "./logoPictures";

const ch = (name: string, more: Partial<Channel> = {}) => ({ id: name, name, url: `http://x/${name}`, group: "", ...more }) as Channel;
const store = (init: Record<string, string> = {}) => {
  const m = new Map(Object.entries(init));
  return { get length() { return m.size; }, key: (i: number) => Array.from(m.keys())[i] ?? null, getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); }, removeItem: (k: string) => { m.delete(k); } };
};

describe("a folder of logos (4PDA 32)", () => {
  const names = new LogoNames(["Лого/Первый канал.png", "Лого/Матч! ТВ.png", "Лого/Матч Футбол 1.png", "Лого/Матч Футбол 2.png", "Лого/mtv-hits.webp", "Лого/Viasat Sport East.png", "Лого/РЕН ТВ HD.png", "Лого/7.png", "Лого/cnn.png"]);
  it("gives the file of the same name, whatever the quality, the signs and the spaces", () => {
    expect(names.of(ch("Первый Канал HD"))).toBe("Лого/Первый канал.png");
    expect(names.of(ch("МАТЧ ТВ [4K]"))).toBe("Лого/Матч! ТВ.png");
    expect(names.of(ch("Рен ТВ"))).toBe("Лого/РЕН ТВ HD.png");
    expect(names.of(ch("MTV Hits"))).toBe("Лого/mtv-hits.webp");
  });
  it("gives a shifted copy its own channel's logo", () => {
    expect(names.of(ch("Первый канал +2"))).toBe("Лого/Первый канал.png");
    expect(names.of(ch("Первый канал (+4) HD"))).toBe("Лого/Первый канал.png");
  });
  it("never takes a similar name by itself", () => {
    expect(names.of(ch("Матч Футбол 3"))).toBe(null);
    expect(names.of(ch("Матч Футбол 2"))).toBe("Лого/Матч Футбол 2.png");
    expect(names.of(ch("Viasat Sport West"))).toBe(null);
    expect(names.of(ch(""))).toBe(null);
  });
  it("goes by the playlist's own name and the tvg-id too, but not by a bare number", () => {
    expect(names.of(ch("Мой канал", { ownName: "Матч ТВ" }))).toBe("Лого/Матч! ТВ.png");
    expect(names.of(ch("Новости", { tvgId: "CNN" }))).toBe("Лого/cnn.png");
    expect(names.of(ch("Новости", { tvgId: "7" }))).toBe(null);
  });
  it("lists the similar ones first, and searches", () => {
    expect(names.like("Viasat Sport").map((x) => x.name)[0]).toBe("Viasat Sport East");
    expect(names.like("Матч Футбол 3").map((x) => x.name).slice(0, 2).sort()).toEqual(["Матч Футбол 1", "Матч Футбол 2"]);
    expect(names.like("Первый канал", "футб").map((x) => x.name).sort()).toEqual(["Матч Футбол 1", "Матч Футбол 2"]);
    expect(names.like("Первый канал", "ъъъ")).toEqual([]);
    expect(names.like("Первый канал", "", 3)).toHaveLength(3);
  });
  it("knows a picture and its name", () => {
    expect(stemOf("a/b/Канал 5.1.png")).toBe("Канал 5.1");
    expect(["a.PNG", "a/b.jpeg", "x.svg"].every(isPicture)).toBe(true);
    expect(["a.txt", "a/._b.png", ".b.png", "png"].some(isPicture)).toBe(false);
  });
});

describe("a logo chosen by hand (4PDA 30)", () => {
  it("is kept as a short reference, comes back after a restart and never as anything else", () => {
    const s = store();
    vi.stubGlobal("localStorage", s);
    saveEdits({ "http://x/a": { logo: "pic:abc1" }, "http://x/b": { logo: "guide" }, "http://x/c": { logo: "https://y/z.png" }, "http://x/d": { logo: "data:image/png;base64,AAAA" } } as never, s);
    const back = loadEdits(s);
    expect(back["http://x/a"]?.logo).toBe("pic:abc1");
    expect(back["http://x/d"]).toBeUndefined();
    const { shown } = applyEdits([ch("a", { logo: "own" }), ch("b", { logo: "own" }), ch("c")], back);
    expect(shown[0]).toMatchObject({ logo: "own", logoPick: "pic:abc1" });
    expect(shown[0]?.ownLogo).toBeUndefined();
    expect(shown[1]).toMatchObject({ logo: "own", logoPick: "guide" });
    expect(shown[2]).toMatchObject({ logo: "https://y/z.png", ownLogo: true });
    expect(isLogoRef("pic:")).toBe(false);
  });
  it("leaves the pictures and the folder out of the copy of the settings", () => {
    const b = buildBackup(store({ "skmate.channelEdits.v1": '{"u":{"logo":"pic:abc1"}}', [FOLDER_KEY]: '{"gen":"g","name":"n","count":4000}' }));
    expect(Object.keys(b.items)).toEqual(["skmate.channelEdits.v1"]);
    expect(JSON.stringify(b).length).toBeLessThan(200);
    expect(parseBackup(JSON.stringify({ ...b, items: { ...b.items, [FOLDER_KEY]: "{}" } }))?.items[FOLDER_KEY]).toBeUndefined();
  });
  it("counts the pictures of every profile as used", () => {
    const s = store({ "skmate.channelEdits.v1": '{"u":{"logo":"pic:a1"}}', "skmate.channelEdits.v1@p1": '{"u":{"name":"pic:zz","logo":"pic:b2"}}', "skmate.settings.v1": '{"x":"pic:c3"}' });
    const used = usedPictures(s);
    expect(used.has("a1") && used.has("b2")).toBe(true);
    expect(used.has("c3")).toBe(false);
  });
  it("reaches the player's list while a channel plays", () => {
    const a = ch("a"), b = ch("b");
    expect(followList([a, b], [{ ...a, logoPick: "pic:x" }, b], a)[0]?.logoPick).toBe("pic:x");
  });
});

describe("the size of a kept picture", () => {
  afterEach(() => vi.unstubAllGlobals());
  const screen = (w: number, h: number, perPixel: number) => {
    const drawn: number[][] = [];
    vi.stubGlobal("Image", class { naturalWidth = w; naturalHeight = h; onload = () => undefined; set src(_: string) { setTimeout(() => this.onload(), 0); } });
    vi.stubGlobal("document", { createElement: () => { const cv = { width: 0, height: 0, getContext: () => ({ drawImage: () => drawn.push([cv.width, cv.height]) }), toDataURL: () => `data:image/png;base64,${"A".repeat(Math.round(cv.width * cv.height * perPixel))}` }; return cv; } });
    return drawn;
  };
  it("a small one stays as it is", async () => {
    const drawn = screen(200, 100, 1);
    expect(await shrink("data:image/png;base64,AA")).toBe("data:image/png;base64,AA");
    expect(drawn).toEqual([]);
  });
  it("a large one is made smaller until it fits the limit, its shape kept", async () => {
    const drawn = screen(2000, 1000, 4);
    const out = await shrink(`data:image/jpeg;base64,${"A".repeat(90_000)}`);
    expect(out.length).toBeLessThanOrEqual(PICTURE_CHARS);
    expect(drawn).toEqual([[256, 128], [192, 96], [128, 64]].slice(0, drawn.length));
  });
  it("the smallest side fits even unpacked, and what is not a picture is refused", async () => {
    expect(Math.ceil((SIDES[SIDES.length - 1] as number) ** 2 * 4 * 4 / 3) + 2000).toBeLessThan(PICTURE_CHARS);
    await expect(shrink("data:text/html,x")).rejects.toThrow("bad");
  });
});
