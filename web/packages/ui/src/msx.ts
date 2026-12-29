/**
 * Media Station X on a TV, or a phone's own browser that once opened its address? MSX links to skmate.uz/?msx=1 and the
 * mark was kept for good, so a phone that had opened that link once was drawn as a television for ever.
 * index.html repeats these rules before the first paint: keep the two in step (msx.test.ts compares them).
 */
export interface MsxEnv {
  ua: string;
  search: string;
  /** `skmate.msx` is kept from an earlier start. */
  stored: boolean;
  /** `(pointer: coarse)` */
  coarse: boolean;
  /** navigator.maxTouchPoints */
  touches: number;
  /** The screen's smaller side, CSS px. */
  screenMin: number;
  /** The page is inside another page's frame (MSX on LG and Samsung). */
  framed: boolean;
}

/** A television by its own name. Philips says NETTV, SmartTvA, WhaleTV (Saphi) or TitanOS, Hisense VIDAA. */
export const TV_WORDS = /\b(TV|BRAVIA|AFT[A-Z]+|CrKey|Shield)\b|SmartTV|GoogleTV|MiTV|MiBOX|web0s|webos|tizen|NETTV|SmartTvA|WhaleTV|TitanOS|HbbTV|VIDAA/i;

/** A phone (or an iPad) held in a hand, whatever app shows the page. */
export function isPhone(e: MsxEnv): boolean {
  if (e.framed || !e.coarse || e.touches < 1 || TV_WORDS.test(e.ua)) return false;
  if (/iPhone|iPod|iPad/.test(e.ua) || (/Macintosh/.test(e.ua) && e.touches > 1)) return true;
  return /Android/.test(e.ua) && /Mobile/.test(e.ua) && e.screenMin > 0 && e.screenMin < 600;
}

/** An app's own web view: MSX is one, a phone's browser is not. */
const isWebView = (ua: string): boolean => /; wv\)/.test(ua) || (/iPhone|iPod|iPad/.test(ua) && !/Safari\//.test(ua));

export function decideMsx(e: MsxEnv): boolean {
  const phone = isPhone(e);
  if (/[?&]msx(=|&|$)/.test(e.search)) return !phone || isWebView(e.ua);
  return e.stored && !phone;
}

/** Decides for this page; the mark is kept on a television and taken off a phone. */
export function readMsx(win: Window = window): boolean {
  try {
    const nav = win.navigator, scr = win.screen;
    let framed = false;
    try { framed = win.top !== win.self; } catch { framed = true; }
    let stored = false;
    try { stored = win.localStorage.getItem("skmate.msx") === "1"; } catch { /* storage off */ }
    const env: MsxEnv = {
      ua: (nav && nav.userAgent) || "", search: win.location.search, stored, framed,
      coarse: !!win.matchMedia && win.matchMedia("(pointer: coarse)").matches,
      touches: (nav && nav.maxTouchPoints) || 0,
      screenMin: scr ? Math.min(scr.width, scr.height) : 0,
    };
    const msx = decideMsx(env);
    try {
      if (isPhone(env)) { if (stored) win.localStorage.removeItem("skmate.msx"); }
      else if (msx && !stored) win.localStorage.setItem("skmate.msx", "1");
    } catch { /* storage off */ }
    return msx;
  } catch { return false; }
}
