import { describe, expect, it } from "vitest";
import { GuideData, normalizeForEpg } from "@skmate/epg";
import type { Channel } from "@skmate/core";
import { followEdits, applyEdits, laterShift, editGuide, editKey, isAdultFor, loadEdits, mayBeOneOf, patchEdit, saveEdits, zoneCopies } from "./channelEdits";

const ch = (id: string, name: string): Channel => ({ id, name, url: `http://x/${id}`, group: "" });
const a = ch("a", "Первый"), b = ch("b", "Первый +2"), c = ch("c", "Россия");

describe("channel edits", () => {
  it("renames, gives a logo, hides; an empty field goes back to the playlist's", () => {
    let e = patchEdit({}, editKey(a), { name: "Мой первый", logo: "https://l/1.png" });
    e = patchEdit(e, editKey(c), { hidden: true });
    const r = applyEdits([a, b, c], e);
    expect(r.shown.map((x) => x.name)).toEqual(["Мой первый", "Первый +2"]);
    expect(r.shown[0]!.logo).toBe("https://l/1.png");
    expect(r.shown[0]!.id).toBe("a");
    expect(r.hidden.map((x) => x.id)).toEqual(["c"]);
    e = patchEdit(e, editKey(a), { name: "", logo: "" });
    expect(e[editKey(a)]).toBeUndefined();
  });
  it("nothing set: the same list, no copies", () => {
    const list = [a, b];
    expect(applyEdits(list, {}).shown).toBe(list);
  });
  it("keeps only what makes sense when read back", () => {
    const m = new Map<string, string>();
    const store = { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v); } };
    saveEdits({ x: { name: "  N  ", logo: "javascript:alert(1)", shiftMin: 30, hidden: true }, y: {} } as never, store);
    expect(loadEdits(store)).toEqual({ x: { name: "N", hidden: true, shiftMin: 30 } });
  });
  it("follows the playlist's own tvg-shift until the viewer sets another", () => {
    const p = { start: 1_000_000, stop: 2_000_000, title: "T" };
    const data = new GuideData(new Map([["a", "g1"], ["b", "g1"]]), new Map([["g1", [p]]]));
    const plus2 = { ...b, guideShiftMin: 120 };
    expect(editGuide(data, [a, plus2], {}).of("b")[0]!.start).toBe(1_000_000 + 7_200_000);
    expect(editGuide(data, [a, plus2], {}).of("a")[0]!.start).toBe(1_000_000);
    expect(laterShift({}, [a, plus2])).toBe(120);
    expect(editGuide(data, [a, plus2], patchEdit({}, editKey(b), { shiftMin: 0 })).of("b")[0]!.start).toBe(1_000_000);
  });
  it("moves a channel's whole programme, read from storage, by the same minutes", async () => {
    const p = { start: 1_000_000, stop: 2_000_000, title: "T" };
    const data = new GuideData(new Map([["a", "g1"]]), new Map(), 0, new Map(), { backing: { need: () => undefined, describe: () => Promise.resolve(undefined), channel: (epg) => Promise.resolve(epg === "g1" ? [p] : []) } });
    const g = editGuide(data, [a, b], patchEdit({}, editKey(b), { epgFrom: editKey(a), shiftMin: 60 }));
    expect((await g.whole("b"))[0]!.start).toBe(1_000_000 + 3_600_000);
    expect((await g.whole("a"))[0]!.start).toBe(1_000_000);
  });
  it("shows another channel's guide and moves one channel's guide", () => {
    const p = { start: 1_000_000, stop: 2_000_000, title: "T" };
    const data = new GuideData(new Map([["a", "g1"]]), new Map([["g1", [p]]]));
    let e = patchEdit({}, editKey(b), { epgFrom: editKey(a) });
    expect(editGuide(data, [a, c], {})).toBe(data);
    let g = editGuide(data, [a, b], e);
    expect(g.of("b")).toEqual([p]);
    expect(g.nowNext("b", 1_500_000).now?.title).toBe("T");
    expect(data.of("b")).toEqual([]);
    e = patchEdit(e, editKey(b), { shiftMin: 60 });
    g = editGuide(data, [a, b], e);
    expect(g.of("b")[0]!.start).toBe(1_000_000 + 3_600_000);
    expect(g.of("a")[0]!.start).toBe(1_000_000);
    expect(g.of("b")).toBe(g.of("b"));
  });
});

describe("18+ set by hand from the channel menu", () => {
  const ch = (name: string, group: string) => ({ id: name, url: `http://x/${encodeURIComponent(name)}`, name, group });
  it("follows the words unless the viewer said otherwise, both ways, and survives a reload", () => {
    const film = ch("Кино 1", "Кино");
    const wrong = ch("Эротик Клуб", "Развлекательные");
    expect(isAdultFor(film, {})).toBe(false);
    expect(isAdultFor(wrong, {})).toBe(true);
    let edits = patchEdit({}, editKey(film), { adult: "yes" });
    edits = patchEdit(edits, editKey(wrong), { adult: "no" });
    expect(isAdultFor(film, edits)).toBe(true);
    expect(isAdultFor(wrong, edits)).toBe(false);
    const store = new Map<string, string>();
    saveEdits(edits, { setItem: (k, v) => store.set(k, v) });
    const back = loadEdits({ getItem: (k) => store.get(k) ?? null });
    expect(isAdultFor(film, back)).toBe(true);
    expect(isAdultFor(wrong, back)).toBe(false);
    expect(isAdultFor(film, patchEdit(back, editKey(film), { adult: undefined }))).toBe(false);
  });
});

describe("edits follow a new address", () => {
  it("moves an edit whose address is gone to the one channel of its name", async () => {
    const { followEdits, patchEdit } = await import("./channelEdits");
    const edits = patchEdit({}, "http://a.tv/1?t=old", { hidden: true, was: "Первый" });
    const moved = followEdits(edits, [{ id: "1", name: "Первый", url: "http://a.tv/1?t=new" }, { id: "2", name: "Второй", url: "http://a.tv/2" }]);
    expect(moved).toEqual({ "http://a.tv/1?t=new": { hidden: true, was: "Первый" } });
    const two = [{ id: "1", name: "Первый", url: "http://a.tv/1?t=new" }, { id: "3", name: "Первый", url: "http://b.tv/1" }];
    expect(followEdits(edits, two)).toEqual(moved); // the other one is another provider's
    expect(followEdits(edits, [...two, { id: "4", name: "Первый", url: "http://a.tv/4" }])).toBe(edits); // two at the same provider: which is not known
    expect(patchEdit(edits, "http://a.tv/1?t=old", { hidden: false })).toEqual({});
  });
  it("another provider's channel of the same name does not take the edit", async () => {
    const { followEdits, patchEdit } = await import("./channelEdits");
    const edits = patchEdit({}, "http://a.tv/1", { hidden: true, was: "Первый" });
    expect(followEdits(edits, [{ id: "3", name: "Первый", url: "http://b.tv/1" }])).toBe(edits);
  });
  it("a renamed channel keeps its own name beside the new one, so its heart and history stay", async () => {
    const { applyEdits } = await import("./channelEdits");
    const { favKey, migrateFavorites } = await import("./favorites");
    const { historyKey, historyResolver } = await import("./history");
    const c = { id: "1", name: "Первый", url: "http://a.tv/1", group: "" };
    const mine = applyEdits([c], { [c.url]: { name: "Мой" } }).shown[0];
    expect(mine).toMatchObject({ name: "Мой", ownName: "Первый" });
    expect(favKey(mine!)).toBe(favKey(c));
    expect(historyKey(mine!)).toBe(historyKey(c));
    // Set while the channel already had the viewer's name (up to 2.9.16).
    expect(historyResolver([mine!])("Мой|http://a.tv/1")?.id).toBe("1");
    expect(migrateFavorites(new Set(["f3|Мой|http://a.tv/1"]), [mine!])).toEqual(new Set([favKey(c)]));
  });
});

describe("the guide of another channel", () => {
  it("is found again when that channel's address changes", () => {
    const edits = patchEdit({}, "http://a.tv/1", { epgFrom: "http://a.tv/2?t=old", epgWas: "Второй", was: "Первый" });
    const list = [{ url: "http://a.tv/1", id: "1", name: "Первый" }, { url: "http://a.tv/2?t=new", id: "2", name: "Второй" }];
    expect(followEdits(edits, list)["http://a.tv/1"]?.epgFrom).toBe("http://a.tv/2?t=new");
    expect(patchEdit(edits, "http://a.tv/1", { epgFrom: undefined, epgWas: undefined })).toEqual({});
  });
});

describe("copies of a network for other time zones", () => {
  it("looks closely only at names that can be the network's, and misses none", () => {
    const nets = ["НТВ", "Пятый канал", "Five", "СТС Love", "Канал one", "Ё-TV 24", "5"];
    const forms = (n: string) => [n, `${n} HD`, `RU| ${n.toUpperCase()} [FHD]`, `${n.replace(/ /g, ".")} ᴴᴰ`, `(RU) ${n} 1080p`, n.replace("one", "1").replace("Five", "5"), `${n} Плюс`, `Мой ${n}`];
    const names = nets.concat("Ностальгия", "Канал 8", "Love Story", "Матч! Пятый", "").reduce<string[]>((out, n) => out.concat(forms(n)), []);
    for (const some of [nets, nets.slice(0, 4), ["НТВ"], ["Пятый канал", "Канал one"]]) {
      const wanted = new Set(some.map(normalizeForEpg)), may = mayBeOneOf(wanted);
      for (const n of names) if (wanted.has(normalizeForEpg(n))) expect(may(n), n).toBe(true);
    }
    const many = Array.from({ length: 6000 }, (_, i) => `Канал о природе ${i} HD`).concat("НТВ HD", "НТВ Мир");
    expect(many.filter(mayBeOneOf(new Set(["нтв", "пятый канал"])))).toEqual(["НТВ HD", "НТВ Мир"]);
    const list = many.map((n, i) => zone(`c${i}`, n)).concat(zone("two", "НТВ +2"));
    expect(Array.from(zoneCopies(new GuideData(new Map([["c6000", "g"]]), new Map([["g", [p]]])), list))).toEqual([["two", { epg: "g", min: -120 }]]);
  });
  const H = 3_600_000, p = { start: 100 * H, stop: 101 * H, title: "Время" };
  const zone = (id: string, name: string, group = "Плюсовые (RU)"): Channel => ({ ...ch(id, name), group });
  it("without a programme of its own take the network's, so many hours earlier", () => {
    const list = [zone("n", "НТВ HD"), zone("n2", "НТВ +2"), zone("n4", "НТВ (+4) HD"), zone("x", "ТНТ +2")];
    const g = editGuide(new GuideData(new Map([["n", "g"], ["n2", "empty"]]), new Map([["g", [p]]])), list, {});
    expect(g.of("n2")[0]!.start).toBe(98 * H);
    expect(g.of("n4")[0]!.start).toBe(96 * H);
    expect(g.of("n")[0]!.start).toBe(100 * H);
    expect(g.of("x")).toEqual([]);
  });
  it("keep their own programme, the viewer's shift, and names that only have a plus", () => {
    const own = { ...p, title: "Своя" };
    const data = new GuideData(new Map([["n", "g"], ["n2", "g2"]]), new Map([["g", [p]], ["g2", [own]]]));
    expect(editGuide(data, [zone("n", "НТВ"), zone("n2", "НТВ +2")], {}).of("n2")).toEqual([own]);
    const bare = new GuideData(new Map([["n", "g"]]), new Map([["g", [p]]]));
    const n2 = zone("n2", "НТВ +2");
    expect(editGuide(bare, [zone("n", "НТВ"), n2], patchEdit({}, editKey(n2), { shiftMin: -60 })).of("n2")[0]!.start).toBe(99 * H);
    expect(editGuide(bare, [zone("n", "НТВ"), zone("k", "НТВ+ 2"), ch("w", "HTB +1")], {})).toBe(bare);
  });
});
