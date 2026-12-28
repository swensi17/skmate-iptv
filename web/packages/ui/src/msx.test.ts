import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { decideMsx, readMsx } from "./msx";

const PHONE = "Mozilla/5.0 (Linux; Android 14; SM-S921B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36";
const TELEGRAM = "Mozilla/5.0 (Linux; Android 14; SM-S921B; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/130.0.0.0 Mobile Safari/537.36";
const IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1";
const BOX = "Mozilla/5.0 (Linux; Android 9; MIBOX4 Build/PI; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/110.0.0.0 Safari/537.36";
const LG = "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/79.0.3945.79 Safari/537.36 WebAppManager";
const TIZEN = "Mozilla/5.0 (SMART-TV; Linux; Tizen 5.0) AppleWebKit/537.36 (KHTML, like Gecko) Version/5.0 TV Safari/537.36";

interface Page { ua: string; touch?: boolean; side?: number; framed?: boolean; search?: string; kept?: boolean }
const cases: [string, Page, boolean][] = [
  ["a phone that once opened the MSX address", { ua: PHONE, touch: true, side: 375, kept: true }, false],
  ["a phone opening it now", { ua: PHONE, touch: true, side: 375, search: "?msx=1" }, false],
  ["an iPhone with the mark", { ua: IPHONE, touch: true, side: 390, kept: true }, false],
  ["Telegram's browser with the mark", { ua: TELEGRAM, touch: true, side: 375, kept: true }, false],
  ["a box's MSX", { ua: BOX, side: 540, search: "?msx=1" }, true],
  ["a box's MSX, the next start", { ua: BOX, side: 540, kept: true }, true],
  ["a box that says it has a touch screen", { ua: BOX, touch: true, side: 540, kept: true }, true],
  ["MSX on LG, in a frame", { ua: LG, side: 1080, framed: true, search: "?msx=1" }, true],
  ["MSX on Samsung", { ua: TIZEN, side: 1080, kept: true }, true],
  ["the site itself on a TV", { ua: LG, side: 1080 }, false],
];

function win(p: Page) {
  const store = new Map(p.kept ? [["skmate.msx", "1"]] : []);
  const w: Record<string, unknown> = {
    navigator: { userAgent: p.ua, maxTouchPoints: p.touch ? 5 : 0 }, screen: { width: p.side ?? 375, height: 900 }, location: { search: p.search ?? "" },
    matchMedia: (q: string) => ({ matches: q === "(pointer: coarse)" && !!p.touch }),
    localStorage: { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => { store.set(k, v); }, removeItem: (k: string) => { store.delete(k); } },
  };
  w.self = w; w.top = p.framed ? {} : w;
  return { w: w as unknown as Window, store };
}

describe("Media Station X or a phone", () => {
  it.each(cases)("%s", (_name, p, msx) => {
    const { w, store } = win(p);
    expect(readMsx(w)).toBe(msx);
    expect(store.has("skmate.msx")).toBe(msx);
  });

  it("index.html decides the same before the first paint", () => {
    const html = readFileSync("apps/tv/index.html", "utf8");
    const script = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)].map((m) => m[1]!).find((s) => s.includes("skmate.msx"))!;
    for (const [name, p, msx] of cases) {
      const { w, store } = win(p);
      let content = "";
      const vp = { setAttribute: (_k: string, v: string) => { content = v; } };
      const document = { querySelector: () => vp, getElementById: () => vp, documentElement: { setAttribute: () => undefined } };
      new Function("window", "document", "navigator", "location", "localStorage", script)(w, document, w.navigator, w.location, w.localStorage);
      expect(store.has("skmate.msx"), name).toBe(msx);
      expect(/viewport-fit=cover/.test(content), name).toBe(!!p.touch && !msx);
    }
  });

  it("a page in a phone app's own view may still ask for it", () => {
    expect(decideMsx({ ua: TELEGRAM, search: "?msx=1", stored: false, coarse: true, touches: 5, screenMin: 375, framed: false })).toBe(true);
  });
});
