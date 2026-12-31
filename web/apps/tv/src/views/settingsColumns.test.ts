import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";
import { testDocument } from "../testDom";
import { DEFAULTS } from "../state/settings";
import { setLanguage } from "../i18n";
import { columnsFit, hasLeft, partsShown, sectionOf, sideStep } from "./settingsColumns";
import { buildRows, GROUP_ITEMS } from "./SettingsRows";
import peek from "./SettingsPeek.tsx?raw";
import sheet from "./SettingsSheet.tsx?raw";
import kit from "./SettingsKit.tsx?raw";
import social from "../../../../packages/ui/src/social.tsx?raw";

describe("the settings in two columns", () => {
  it("list a heading only over a row that is there now", () => {
    const items = [{ h: "a", first: true }, "one", "two", { h: "b" }, "three", { h: "c" }];
    expect(partsShown(items, () => true)).toEqual([{ h: "a", first: true }, "one", "two", { h: "b" }, "three"]);
    expect(partsShown(items, (k) => k === "two")).toEqual([{ h: "a", first: true }, "two"]);
    expect(partsShown(items, () => false)).toEqual([]);
    for (const list of Object.values(GROUP_ITEMS)) expect(partsShown(list, () => true)).toEqual(list);
  });
  it("mark the section a page belongs to", () => {
    expect([sectionOf("playlists"), sectionOf("player"), sectionOf(null)]).toEqual(["sources", "player", null]);
  });
  it("▶ on a section opens it as OK does, ◀ goes to the side menu", () => {
    const list = { onPage: false, beside: false };
    expect(sideStep({ ...list, dir: "right", held: false })).toBe("open");
    expect(sideStep({ ...list, dir: "right", held: true })).toBe("stay");
    expect(sideStep({ ...list, dir: "left", held: false })).toBe("let");
  });
  it("◀ on a page goes to what is on its left, else back; held, it does not run on into the menu", () => {
    expect(sideStep({ dir: "left", held: false, onPage: true, beside: true })).toBe("let");
    expect(sideStep({ dir: "left", held: false, onPage: true, beside: false })).toBe("back");
    expect(sideStep({ dir: "left", held: true, onPage: true, beside: false })).toBe("stay");
    expect(sideStep({ dir: "left", held: true, onPage: false, beside: false })).toBe("stay");
    expect(sideStep({ dir: "right", held: false, onPage: true, beside: false })).toBe("let");
  });
  it("see what is on the left of the row on its own line only", () => {
    const at = (left: number, top: number) => ({ getBoundingClientRect: () => ({ left, top, width: 200, height: 90 }) }) as unknown as HTMLElement;
    const row = at(760, 100), act = at(1200, 100), below = at(700, 400);
    const box = { querySelectorAll: () => [row, act, below] } as unknown as ParentNode;
    expect([hasLeft(act, box), hasLeft(row, box), hasLeft(below, box), hasLeft(at(1, 1), box)]).toEqual([true, false, false, false]);
  });
  it("both fit on the TV and on a tablet on its side; a phone and an upright tablet have one", () => {
    expect(columnsFit({ compact: false, size: "tablet", orient: "landscape" })).toBe(true);
    expect(columnsFit({ compact: true, size: "tablet", orient: "landscape" })).toBe(true);
    expect(columnsFit({ compact: true, size: "tablet", orient: "portrait" })).toBe(false);
    expect(columnsFit({ compact: true, size: "phone", orient: "landscape" })).toBe(false);
  });
  it("a row not opened yet looks as it does on its page: its value or switch is there without the focus", () => {
    expect(peek).toContain("<RowFace icon={r.icon} title={r.title} line={r.line} end={r.end} pinned={r.pinned} />");
    expect(kit).toContain("<RowFace {...p} />");
    expect(sheet).toContain("row: r.key, icon: r.icon, title: r.title, line: r.line, end: r.end");
    expect(sheet).toContain("profileFace(x, x.id === p.book.activeId)");
  });
  it("the section whose rows are shown is marked before it is opened, for a mouse and a finger", () => {
    expect(peek).toContain('line?.setAttribute("data-shown", "")');
    expect(peek).toContain('line?.removeAttribute("data-shown")');
  });
  it("a press on such a row opens the page on it and does what the row does", () => {
    expect(peek).toContain("e.stopPropagation(); p.onOpen(id, r.row);");
    expect(sheet).toContain("row.focus(); const r = rows[to]; if (r && !r.disabled) okOf(r)?.(); return;");
  });
  it("draw a section after the cursor has rested and the key is up, with nothing to land on", () => {
    expect(peek).toMatch(/runGate\.wait\(\(\) => setId\(next\)\); \}, PEEK_REST_MS\)/);
    expect(peek).not.toMatch(/ data-focus=\{|<button/);
  });
  it("are drawn once as they open: the focus, the first section's rows and the way back need no second drawing", () => {
    expect(sheet).toContain("if (now) go(); else setTimeout(go, 0);");
    expect(sheet).toMatch(/useLayoutEffect\(\(\) => \{\s*const now = /);
    expect(sheet).toContain('first={sectionOf(left.current) ?? "quick"}');
    expect(sheet).toMatch(/\.st-line\.open"\)\?\.focus\(\);\s*p\.onBack\(\);/);
  });
  it("keep the title over a page that was opened, How to use as well", () => {
    expect(sheet).toContain("{page ? <><PanelHeader title={title} tools={tools} />{rowsBox}</>");
    expect(sheet).toContain('case "help": return { title, rows: helpNames() };');
  });
});

describe("what every section says", () => {
  beforeEach(() => {
    const root = { lang: "ru", getAttribute: () => null, setAttribute: () => undefined, hasAttribute: () => false, removeAttribute: () => undefined, dataset: {}, style: {}, classList: { contains: () => false } };
    vi.stubGlobal("window", globalThis); vi.stubGlobal("__APP_BUILD__", "test"); vi.stubGlobal("document", { ...testDocument(), documentElement: root }); vi.stubGlobal("localStorage", { length: 0, key: () => null, getItem: () => null, setItem: () => undefined, removeItem: () => undefined }); setLanguage("ru");
  });
  afterEach(() => vi.unstubAllGlobals());
  const rows = (more = {}) => buildRows({
    s: { ...DEFAULTS, ...more }, set: () => undefined, playlists: [], epgCount: 0, players: [], throttled: false, channels: [], recents: 0,
    clearRecents: () => undefined, ask: () => undefined, openUpdate: () => undefined,
  }, () => undefined);
  /** They open something and hold no value of their own. */
  const OPEN = ["check_updates", "app_memory", "app_journal", "browsing_lists"];
  it("each row has its value or its switch", () => {
    const all = rows();
    const mute = [...DEFAULTS.quickPinned, ...Object.values(GROUP_ITEMS).reduce<string[]>((l, g) => l.concat(g.filter((x): x is string => typeof x === "string")), [])]
      .filter((k) => all[k] && !all[k]!.hidden && !all[k]!.line && !all[k]!.end && OPEN.indexOf(k) < 0);
    expect(mute).toEqual([]);
  });
  it("the days of guide tell where the week is, on a slow TV with fewer", () => {
    expect(rows({ guideDays: 3 }).guide_days!.line).toBe("3 дня");
    vi.stubGlobal("navigator", { userAgent: "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/53.0.2785.34 Safari/537.36 WebAppManager" });
    expect(rows({ guideDays: 3 }).guide_days!.line).toBe("3 дня. Неделю можно вернуть здесь");
    expect(rows({ guideDays: 7 }).guide_days!.line).toBe("7 дней");
  });
  it("GitHub's mark is drawn in the row's own ink: dark on the light theme and on the plate", () => {
    expect(social).toMatch(/github: \(\s*<svg[^>]*>\s*<path fill="currentColor"/);
  });
});
