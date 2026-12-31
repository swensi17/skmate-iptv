import { afterEach, describe, expect, it, vi } from "vitest";
import { resolveTheme, systemDark } from "./settings";

describe("resolveTheme", () => {
  it("follows the system by default", () => {
    expect(resolveTheme("system", true)).toBe("dark");
    expect(resolveTheme("system", false)).toBe("light");
  });
  it("an explicit choice wins", () => {
    expect(resolveTheme("light", true)).toBe("light");
    expect(resolveTheme("dark", false)).toBe("dark");
  });
});

describe("settings (Android)", async () => {
  const { accentColor, bufferFor, clampZoom, DEFAULTS } = await import("./settings");
  it("UI zoom is 50-100 in steps of 5, a larger one saved before counts as 100", () => {
    expect(clampZoom(100)).toBe(100);
    expect(clampZoom(42)).toBe(50);
    expect(clampZoom(120)).toBe(100);
    expect(clampZoom(83)).toBe(85);
  });
  it("the live delay presets set the buffer", () => {
    expect(bufferFor("low", 8)).toBe(10);
    expect(bufferFor("balanced", 8)).toBe(30);
    expect(bufferFor("stable", 8)).toBe(60);
    expect(bufferFor("custom", 75)).toBe(60);
    expect(bufferFor("custom", 4)).toBe(4);
  });
  it("INK keeps the theme's own accent; a hex wins over a preset", () => {
    expect(accentColor({ accent: "ink", accentHex: "" }, true)).toBeNull();
    expect(accentColor({ accent: "teal", accentHex: "" }, true)).toBe("#52DBC8");
    expect(accentColor({ accent: "teal", accentHex: "" }, false)).toBe("#006B5E");
    expect(accentColor({ accent: "teal", accentHex: "#4e952a" }, true)).toBe("#4E952A");
  });
  it("three columns are off by default (2.7.2): the programme opens with ▶", () => {
    expect(DEFAULTS.threeColumns).toBe(false);
  });
  it("Quick starts with Android's six rows", () => {
    expect(DEFAULTS.quickPinned).toEqual(["quick_live_preview", "quick_preview_sound", "quick_channel_numbers", "vp_zoom", "quick_hdr", "quick_autoplay", "quick_check_update"]);
  });
});

describe("the system's look on old TVs", () => {
  const mm = (dark: boolean | null, light: boolean | null) => (q: string) => {
    const known = q.includes("dark") ? dark : light;
    return known === null ? { matches: false, media: "not all" } : { matches: known, media: q };
  };
  it("is dark when the TV does not know prefers-color-scheme (webOS 4–6)", () => {
    expect(systemDark(mm(null, null))).toBe(true);
    expect(systemDark(undefined)).toBe(true);
  });
  it("follows the system where it answers", () => {
    expect(systemDark(mm(true, false))).toBe(true);
    expect(systemDark(mm(false, true))).toBe(false);
  });
});

describe("Media Station X: no preview by itself", () => {
  it("opens from MSX with the preview off, once even where it was saved on", async () => {
    const { vi } = await import("vitest");
    const store = new Map<string, string>([["skmate.settings.v1", JSON.stringify({ preview: true })]]);
    vi.stubGlobal("localStorage", { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => { store.set(k, v); }, removeItem: (k: string) => { store.delete(k); } });
    vi.stubGlobal("location", { search: "?msx=1" });
    const { load } = await import("./settings");
    expect(load().preview).toBe(false);
    store.set("skmate.settings.v1", JSON.stringify({ preview: true })); // the viewer turns it on in the settings
    expect(load().preview).toBe(true); // the next start keeps what the viewer saved
    vi.unstubAllGlobals();
  });
});

describe("Media Station X: an update is announced, never installed by itself", () => {
  it("turns the automatic install off once, also where an earlier build switched it on", async () => {
    const { vi } = await import("vitest");
    const store = new Map<string, string>([["skmate.settings.v1", JSON.stringify({ autoUpdate: true })]]);
    vi.stubGlobal("localStorage", { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => { store.set(k, v); }, removeItem: (k: string) => { store.delete(k); } });
    vi.stubGlobal("location", { search: "?msx=1" });
    const { load } = await import("./settings");
    expect(load().autoUpdate).toBe(false);
    store.set("skmate.settings.v1", JSON.stringify({ autoUpdate: true })); // the viewer turns it on in the settings
    expect(load().autoUpdate).toBe(true); // the next start keeps what the viewer saved
    vi.unstubAllGlobals();
  });
});

describe("the oldest TVs", () => {
  it("start with the guide's own sources off, everything else kept", async () => {
    const { DEFAULTS, lightGuide } = await import("./settings");
    expect(lightGuide(DEFAULTS)).toEqual({ ...DEFAULTS, epgAuto: false, epgShared: false });
  });
  it("read one of the playlist's guides, the light one when it names one (#2686)", async () => {
    const { lightSources } = await import("./settings");
    const author = ["http://epg.one/epg.xml.gz", "http://epg.usp11.com/epg.xml.gz", "http://iptvx.one/epg/epg_lite.xml.gz", "http://epg.team/tvteam.xml.gz"].map((url) => ({ url }));
    expect(lightSources(author)).toEqual([{ url: "http://iptvx.one/epg/epg_lite.xml.gz" }]);
    expect(lightSources(author.slice(0, 2))).toEqual([{ url: "http://epg.one/epg.xml.gz" }]);
    expect(lightSources([])).toEqual([]);
  });
});

describe("the channel list's views (Android 7897594f)", () => {
  it("tiles across: three up to six on screen, four up to twelve, else five", async () => {
    const { tileColumns, CHANNEL_ROWS, DEFAULTS } = await import("./settings");
    expect([5, 6, 7, 12, 15, 20].map(tileColumns)).toEqual([3, 3, 4, 4, 5, 5]);
    expect(CHANNEL_ROWS).toEqual([0, 5, 7, 10, 15, 20]);
    expect(DEFAULTS.channelView).toBe("list");
    expect(DEFAULTS.channelRows).toBe(0);
  });
});

describe("one row for looking for updates (#5977)", () => {
  it("says what the two kept settings do, and keeps them as they are", async () => {
    const { updateCheckOf, withUpdateCheck, pinsNow, DEFAULTS } = await import("./settings");
    expect(updateCheckOf({ updateOnStart: true, updateEvery: "start" })).toBe("start");
    expect(updateCheckOf({ updateOnStart: false, updateEvery: "start" })).toBe("never");
    expect(updateCheckOf({ updateOnStart: false, updateEvery: "day" })).toBe("day");
    expect(updateCheckOf(DEFAULTS)).toBe("6h");
    for (const v of ["never", "start", "6h", "day"] as const) expect(updateCheckOf(withUpdateCheck(v))).toBe(v);
    expect(pinsNow(["a", "update_startup", "update_every"])).toEqual(["a", "update_every"]);
  });
});

describe("the days of guide a slow TV begins with", () => {
  const TIZEN4 = "Mozilla/5.0 (SMART-TV; LINUX; Tizen 4.0) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 TV Safari/537.36 Chrome/56.0.2924.0";
  const WEBOS4 = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/53.0.2785.34 Safari/537.36 WebAppManager";
  const WEBOS5 = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/68.0.3440.106 Safari/537.36 WebAppManager";
  const start = (ua: string, days?: number, more: object = {}) => {
    const kept = new Map<string, string>();
    vi.stubGlobal("navigator", { userAgent: ua, language: "ru" });
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => { kept.set(k, v); }, removeItem: (k: string) => { kept.delete(k); } });
    vi.resetModules();
    // Kept by a version before this one: the whole of the settings, the usual week in them.
    return async () => { const { load, save, DEFAULTS } = await import("./settings"); if (days !== undefined) { save(DEFAULTS); for (const [k, v] of Array.from(kept)) if (v === "1") kept.delete(k); else if (v.charAt(0) === "{") kept.set(k, JSON.stringify({ ...DEFAULTS, ...more, guideDays: days })); } return { load, save, DEFAULTS }; };
  };
  afterEach(() => vi.unstubAllGlobals());

  it("are three on Tizen 4 and webOS 4, where a week was only the usual, and a week elsewhere", async () => {
    for (const ua of [TIZEN4, WEBOS4]) for (const days of [undefined, 7]) expect((await start(ua, days)()).load().guideDays).toBe(3);
    expect((await start(WEBOS5)()).load().guideDays).toBe(7);
    expect((await start("Mozilla/5.0 (Windows NT 10.0) Chrome/56.0.0.0")()).load().guideDays).toBe(7);
  });
  it("stay a week where the guide never comes by itself", async () => {
    expect((await start(TIZEN4, 7, { epgEvery: 0 })()).load().guideDays).toBe(7);
    expect((await start(TIZEN4, 7, { epgEvery: 12 })()).load().guideDays).toBe(3);
  });
  it("are three again after the settings are reset", async () => {
    expect((await start(TIZEN4)()).DEFAULTS.guideDays).toBe(3);
  });
  it("are the viewer's own once he chose, a week too", async () => {
    expect((await start(TIZEN4, 5)()).load().guideDays).toBe(5);
    const { load, save } = await start(TIZEN4)();
    save({ ...load(), guideDays: 7 });
    expect(load().guideDays).toBe(7);
  });
  it("are never changed again after a choice: at every start, for any number, after another setting", async () => {
    const { load, save } = await start(TIZEN4, 7)();
    expect(load().guideDays).toBe(3);
    for (const days of [7, 1, 14, 7]) {
      save({ ...load(), guideDays: days });
      for (let i = 0; i < 3; i++) { expect(load().guideDays).toBe(days); save({ ...load(), theme: i % 2 ? "dark" : "light" }); }
    }
  });
  it("hold in a copy put on a slow TV when they were chosen on a TV that keeps a week", async () => {
    const { load, save, DEFAULTS } = await start(WEBOS5, 5)();
    save({ ...load(), guideDays: 7 });
    vi.stubGlobal("navigator", { userAgent: TIZEN4, language: "ru" });
    expect(DEFAULTS.guideDays).toBe(7);
    expect(load().guideDays).toBe(7);
  });
  it("are left alone where the mark cannot be kept", async () => {
    const { load } = await start(TIZEN4, 7)();
    const kept = localStorage;
    vi.stubGlobal("localStorage", { getItem: (k: string) => kept.getItem(k), removeItem: () => undefined, setItem: () => { throw new Error("full"); } });
    expect(load().guideDays).toBe(7);
  });
});
