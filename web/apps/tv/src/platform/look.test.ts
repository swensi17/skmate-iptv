import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { buildBackup, parseBackup } from "../state/backup";
import { DEFAULTS, applyAll } from "../state/settings";
import { setLanguage, t } from "../i18n";
import { testDocument } from "../testDom";
import { buildRows, GROUP_ITEMS, type RowsCtx } from "../views/SettingsRows";
import { applyDeviceLook, channelStopsUnder, chosenLook, isLite, LOOK_KEY, pickLook, weakDevice } from "./look";
import { openMotion, ROUGH_KEY } from "./smooth";

const PC = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";
const LG4 = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/53.0.2785.34 Safari/537.36 WebAppManager";
const IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1";

let kept: Map<string, string>;
let root: Record<string, string>;
const rootNode = () => ({
  getAttribute: (k: string) => root[k] ?? null, setAttribute: (k: string, v: string) => { root[k] = v; },
  hasAttribute: (k: string) => k in root, removeAttribute: (k: string) => { delete root[k]; },
  dataset: {}, style: { setProperty: () => undefined, removeProperty: () => undefined, getPropertyValue: () => "" }, classList: { contains: () => false },
});
beforeEach(() => {
  kept = new Map(); root = {};
  vi.stubGlobal("localStorage", {
    get length() { return kept.size; }, key: (i: number) => Array.from(kept.keys())[i] ?? null,
    getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); },
  });
  vi.stubGlobal("navigator", { userAgent: PC, deviceMemory: 8, hardwareConcurrency: 8 });
});
afterEach(() => { vi.unstubAllGlobals(); setLanguage("ru"); });

describe("a weak device", () => {
  const strong = { old: false, ua: PC, memoryGb: 8, cores: 8 };
  it("is told by any one sign", () => {
    expect(weakDevice(strong)).toBe(false);
    expect(weakDevice({ ...strong, old: true })).toBe(true);
    expect(weakDevice({ ...strong, ua: LG4 })).toBe(true);
    expect(weakDevice({ ...strong, ua: PC.replace("126", "68") })).toBe(true);
    expect(weakDevice({ ...strong, ua: PC.replace("126", "69") })).toBe(false);
    expect(weakDevice({ ...strong, memoryGb: 2 })).toBe(true);
    expect(weakDevice({ ...strong, memoryGb: 4 })).toBe(false);
    expect(weakDevice({ ...strong, cores: 2 })).toBe(true);
    expect(weakDevice({ ...strong, cores: 4 })).toBe(false);
  });
  it("is not taken from what the browser does not tell", () => {
    expect(weakDevice({ old: false, ua: IPHONE })).toBe(false);
    expect(weakDevice({ old: false, ua: PC, memoryGb: undefined, cores: undefined })).toBe(false);
  });
});

describe("the look", () => {
  it("goes by the device until the viewer chooses, and then by the choice", () => {
    expect([isLite("auto", true), isLite("auto", false)]).toEqual([true, false]);
    expect([isLite("light", false), isLite("full", true)]).toEqual([true, false]);
    expect(chosenLook()).toBe("auto");
    pickLook("light");
    expect(chosenLook()).toBe("light");
    kept.set(LOOK_KEY, "old");
    expect(chosenLook()).toBe("auto");
  });
  it("stands on the page's root once the settings are applied", () => {
    vi.stubGlobal("document", { documentElement: rootNode(), styleSheets: [], getElementById: () => null, querySelectorAll: () => [] });
    applyAll({ ...DEFAULTS, theme: "dark" }, false);
    expect(root["data-look"]).toBe("full");
    pickLook("light");
    applyAll({ ...DEFAULTS, theme: "dark" }, false);
    expect(root["data-look"]).toBe("lite");
    applyDeviceLook(rootNode() as unknown as HTMLElement, false);
    expect(root["data-look"]).toBe("full");
  });
  it("stops the channel under the settings where the device is weak, and always where the picture shows through", () => {
    expect([channelStopsUnder(true, false), channelStopsUnder(false, false), channelStopsUnder(false, true)]).toEqual([true, false, true]);
    expect(channelStopsUnder()).toBe(false);
    pickLook("light");
    expect(channelStopsUnder()).toBe(true);
  });
  it("stays on this device: no copy of the settings carries it", () => {
    kept.set("skmate.settings.v1", "{}");
    pickLook("light");
    openMotion(1, "1"); expect(kept.has(ROUGH_KEY)).toBe(true); // nor what the animations cost here: a strong TV with the same engine would start without them
    expect(Object.keys(buildBackup(localStorage).items)).toEqual(["skmate.settings.v1"]);
    const foreign = JSON.stringify({ app: "skmate-web", version: 1, at: 1, items: { [LOOK_KEY]: "light", [ROUGH_KEY]: "Chrome/53", "skmate.settings.v1": "{}" } });
    expect(Object.keys(parseBackup(foreign)!.items)).toEqual(["skmate.settings.v1"]);
  });
});

describe("the row in Appearance", () => {
  const rowNow = (set: RowsCtx["set"] = () => undefined) => buildRows({
    s: DEFAULTS, set, playlists: [], epgCount: 0, players: [], throttled: false, channels: [], recents: 0,
    clearRecents: () => undefined, ask: () => undefined, openUpdate: () => undefined,
  }, () => undefined).interface_look!;
  beforeEach(() => { vi.stubGlobal("window", globalThis); vi.stubGlobal("__APP_BUILD__", "test"); vi.stubGlobal("document", { ...testDocument(), documentElement: rootNode() }); setLanguage("ru"); });
  it("stands right before the animations", () => {
    const at = GROUP_ITEMS.appearance!.indexOf("interface_look");
    expect(GROUP_ITEMS.appearance![at + 1]).toBe("animations");
  });
  it("says what Auto came to, and nothing under a choice", () => {
    expect(rowNow().title).toBe("Вид интерфейса");
    expect(rowNow().line).toBe("Сейчас полный");
    vi.stubGlobal("navigator", { userAgent: LG4 });
    expect(rowNow().line).toBe("Сейчас лёгкий");
    pickLook("full");
    expect(rowNow().line).toBeUndefined();
  });
  it("steps through the three, and each step draws the app again", () => {
    let drawn = 0;
    const step = (d: number) => rowNow(() => { drawn++; }).step!(d);
    step(1); expect(chosenLook()).toBe("light");
    step(1); expect(chosenLook()).toBe("full");
    step(1); expect(chosenLook()).toBe("auto");
    step(-1); expect(chosenLook()).toBe("full");
    expect(drawn).toBe(4);
    expect([t("sa_settings_auto"), t("lookLight"), t("lookFull")]).toEqual(["Авто", "Лёгкий", "Полный"]);
  });
});
