import { describe, expect, it } from "vitest";
import { GuideData } from "@skmate/epg";
import type { Channel } from "@skmate/core";
import { applyEdits, editGuide, editKey, loadEdits, patchEdit, saveEdits } from "./channelEdits";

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
  it("shows another channel's guide and moves one channel's guide", () => {
    const p = { start: 1_000_000, stop: 2_000_000, title: "T" };
    const data = new GuideData(new Map([["a", "g1"]]), new Map([["g1", [p]]]));
    let e = patchEdit({}, editKey(b), { epgFrom: editKey(a) });
    expect(editGuide(data, [a, b], {})).toBe(data);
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
