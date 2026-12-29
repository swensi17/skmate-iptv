import { describe, expect, it, vi } from "vitest";
import { decideLayout, initialInput, installLayout, keyboardRoom, orientOf, sizeOf, type LayoutEnv } from "./layout";
import { fitStage } from "./stage";

const env = (o: Partial<LayoutEnv> = {}): LayoutEnv => ({ ua: "Mozilla/5.0 (Windows NT 10.0) Chrome/120", search: "", width: 1920, height: 1080, coarse: false, fine: true, capacitor: false, ...o });

describe("decideLayout", () => {
  it("a TV user agent is always the TV layout, whatever the size", () => {
    expect(decideLayout(env({ ua: "Mozilla/5.0 (SMART-TV; Linux; Tizen 5.0) Chrome/63", width: 800, height: 600, fine: false }))).toBe("tv");
    expect(decideLayout(env({ ua: "Mozilla/5.0 (Web0S; Linux/SmartTV) Chrome/79", coarse: true }))).toBe("tv");
  });
  it("Philips, Hisense and Android televisions are the TV layout, however small their page is", () => {
    for (const ua of [
      "Mozilla/5.0 (Linux armv7l) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/84.0.4147.62 Safari/537.36 OPR/46.0.2207.0 OMI/4.20.4.116 (Philips, PUS8309, wired) CE-HTML/1.0 NETTV/4.6.0.7 SignOn/2.0 SmartTvA/5.0.0",
      "Mozilla/5.0 (Linux aarch64) Chrome/112.0 Safari/537.36 TitanOS/3.0 (Philips)", "Mozilla/5.0 (Linux) Chrome/88.0 Safari/537.36 VIDAA/6.0(Hisense)",
      "Mozilla/5.0 (Linux; Android 11; BRAVIA 4K) Chrome/120 Safari/537.36",
    ]) expect(decideLayout(env({ ua, width: 960, height: 540, fine: false, coarse: true }))).toBe("tv");
  });
  it("a wide window with a mouse is the TV layout (the desktop app)", () => {
    expect(decideLayout(env())).toBe("tv");
    expect(decideLayout(env({ width: 1280, height: 720 }))).toBe("tv");
  });
  it("the Android shell, a touch screen or a small window is compact", () => {
    expect(decideLayout(env({ capacitor: true, width: 1920, height: 1080 }))).toBe("compact");
    expect(decideLayout(env({ width: 960, height: 600, coarse: true, fine: false }))).toBe("compact");
    expect(decideLayout(env({ width: 1280, height: 800, coarse: true, fine: false }))).toBe("compact"); // a wide tablet
    expect(decideLayout(env({ width: 1000, height: 700 }))).toBe("compact");
    expect(decideLayout(env({ width: 412, height: 915, coarse: true, fine: false }))).toBe("compact");
  });
  it("Media Station X is a television, however small its WebView is", () => {
    expect(decideLayout(env({ msx: true, width: 960, height: 540, coarse: true, fine: false }))).toBe("tv");
    expect(decideLayout(env({ msx: true, width: 960, height: 540, fine: false }))).toBe("tv");
  });
  it("a window with no pointer information and a big side is the TV layout", () => {
    expect(decideLayout(env({ width: 1100, height: 950, fine: false }))).toBe("tv");
  });
  it("?layout= decides over everything", () => {
    expect(decideLayout(env({ search: "?layout=compact" }))).toBe("compact");
    expect(decideLayout(env({ search: "?a=1&layout=tv", capacitor: true, width: 400, height: 800 }))).toBe("tv");
    expect(decideLayout(env({ search: "?layout=other", width: 400, height: 800, coarse: true, fine: false }))).toBe("compact");
  });
});

describe("orientOf, sizeOf, initialInput", () => {
  it("tells portrait from landscape and a phone from a tablet", () => {
    expect(orientOf(800, 1280)).toBe("portrait");
    expect(orientOf(960, 600)).toBe("landscape");
    expect(orientOf(500, 500)).toBe("landscape");
    expect(sizeOf(412, 915)).toBe("phone");
    expect(sizeOf(915, 412)).toBe("phone");
    expect(sizeOf(960, 600)).toBe("tablet");
  });
  it("starts as touch on a touch screen, key on a TV, mouse otherwise", () => {
    expect(initialInput("compact", true)).toBe("touch");
    expect(initialInput("tv", false)).toBe("key");
    expect(initialInput("compact", false)).toBe("mouse");
  });
});

describe("fitStage in the compact layout", () => {
  const fake = (layout: string) => {
    const props: Record<string, string> = { "--stage-scale": "1.1" };
    const root = { getAttribute: (n: string) => (n === "data-layout" ? layout : null), style: { setProperty: (k: string, v: string) => { props[k] = v; }, removeProperty: (k: string) => { delete props[k]; } } } as unknown as HTMLElement;
    const win = { innerWidth: 960, innerHeight: 600, addEventListener() {}, removeEventListener() {}, document: { activeElement: null, addEventListener() {}, removeEventListener() {} } } as unknown as Window;
    return { props, run: () => fitStage(root, win) };
  };
  it("sets nothing and clears the stage variables", () => {
    const c = fake("compact");
    c.run();
    expect(c.props).toEqual({});
  });
  it("still fits the stage on the TV", () => {
    vi.stubGlobal("HTMLInputElement", class {});
    vi.stubGlobal("HTMLTextAreaElement", class {});
    const t = fake("tv");
    t.run();
    expect(Number(t.props["--stage-scale"])).toBeCloseTo(960 / 1728, 5);
  });
});

describe("installLayout", () => {
  it("a phone measured on the 1920 px page becomes a phone once the page has its width, without a resize event", () => {
    vi.useFakeTimers();
    const attrs: Record<string, string> = {};
    let content = "width=1920";
    const win = { innerWidth: 1920, innerHeight: 4155, navigator: { userAgent: "Mozilla/5.0 (Linux; Android 14) Mobile" }, location: { search: "" },
      matchMedia: (q: string) => ({ matches: /coarse/.test(q) }), addEventListener: () => {}, removeEventListener: () => {} };
    const meta = { getAttribute: () => content, setAttribute: (_: string, v: string) => { content = v; win.innerWidth = 390; win.innerHeight = 844; } };
    const doc = { documentElement: { setAttribute: (k: string, v: string) => { attrs[k] = v; } }, querySelector: () => meta, addEventListener: () => {}, removeEventListener: () => {} };
    const stop = installLayout(win as unknown as Window, doc as unknown as Document);
    expect(attrs["data-size"]).toBe("tablet");
    vi.advanceTimersByTime(500);
    expect(attrs["data-size"]).toBe("phone");
    stop();
    vi.useRealTimers();
  });
});

describe("keyboardRoom", () => {
  it("sees a keyboard only while a field is typed into", () => {
    expect(keyboardRoom(false, 800, 450, 450)).toBeNull();
    expect(keyboardRoom(true, 800, 800, 800)).toBeNull();
    expect(keyboardRoom(true, 800, 744, 744)).toBeNull(); // the address bar came back
  });
  it("tells a page that became shorter (Android) from one the keyboard lies over (iPhone)", () => {
    expect(keyboardRoom(true, 800, 450, 450)).toEqual({ over: false });
    expect(keyboardRoom(true, 664, 664, 330)).toEqual({ over: true });
  });
});
