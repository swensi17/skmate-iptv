import { describe, expect, it } from "vitest";
import { findSettings } from "./settingsSearch";
import type { RowDef } from "./SettingsRows";
import { ru } from "../i18n/ru";

const row = (key: string, title: string, line = "", hidden = false): RowDef => ({ key, icon: "INFO", title, line, hidden });
const rows = Object.fromEntries([
  row("theme", "Тема", "Тёмная"), row("vp_clock", "Часы поверх видео", "Время в углу экрана"), row("vp_info_clock", "Дата при переключении", "Часы и дата рядом"),
  row("vp_live_preview", "Мини-экран", "Звук и картинка"), row("vp_mini", "Мини-плеер", "", true),
].map((r) => [r.key, r]));

describe("search in settings", () => {
  it("finds by the name first, then by the line, under the row's group", () => {
    expect(findSettings("часы", rows)).toEqual([{ group: "player", keys: ["vp_clock"] }, { group: "player", keys: ["vp_info_clock"] }]);
  });
  it("takes ё for е, any case, every word, and lists a row of two groups once", () => {
    expect(findSettings("ТЕМНАЯ", rows)).toEqual([{ group: "appearance", keys: ["theme"] }]);
    expect(findSettings("видео часы", rows)).toEqual([{ group: "player", keys: ["vp_clock"] }]);
    expect(findSettings("мини", rows).flatMap((f) => f.keys)).toEqual(["vp_live_preview"]);
  });
  it("finds by the longer words that the row does not show", () => {
    expect(findSettings("угол", { theme: { key: "theme", icon: "INFO", title: "Тема", find: "Часы в угол" } })).toEqual([{ group: "appearance", keys: ["theme"] }]);
  });
  it("finds the order of the player's buttons by the words people use (4PDA 31)", () => {
    const own = { vp_tiles_edit: { key: "vp_tiles_edit", icon: "GRID", title: ru.ptTitle, find: ru.ptDesc } };
    for (const q of ["порядок", "кнопки", "плеер", "порядок кнопок", "порядок кнопок плеера", "порядок кнопки плеер"])
      expect(findSettings(q, own).flatMap((f) => f.keys), q).toEqual(["vp_tiles_edit"]);
  });
  it("finds nothing for nothing", () => {
    expect(findSettings("  ", rows)).toEqual([]);
    expect(findSettings("ъъъ", rows)).toEqual([]);
  });
});
