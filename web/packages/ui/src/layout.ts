import { useEffect, useState } from "preact/hooks";
import { readMsx, TV_WORDS } from "./msx";

/**
 * Which interface the app draws: the fixed 1728x972 TV stage ("tv") or one that fills the window ("compact": tablets
 * and phones, touch). Decided at runtime and written on <html> as data-layout / data-orient / data-size / data-input,
 * so CSS can follow it (`:root[data-layout="compact"] ...`) and so can components (`useLayout()`). See docs/responsive.md.
 *
 * The same rules are repeated in a tiny inline script in index.html that only sets the viewport meta before the first
 * paint: keep the two in step.
 */
export type Layout = "tv" | "compact";
export type Orient = "portrait" | "landscape";
/** compact only: a phone (smaller side under 600 CSS px) or a tablet. */
export type Size = "phone" | "tablet";
/** The input used last: a finger, a key (remote, keyboard) or a mouse / Magic Remote pointer. */
export type Input = "touch" | "key" | "mouse";

export interface LayoutEnv {
  ua: string;
  /** The page's query string, e.g. "?layout=compact". */
  search: string;
  width: number;
  height: number;
  /** `(pointer: coarse)`: the main pointing device is a finger. */
  coarse: boolean;
  /** `(pointer: fine)`: a mouse or a trackpad. */
  fine: boolean;
  /** Running inside the Capacitor (Android) shell. */
  capacitor: boolean;
  /** Opened from Media Station X (msx.ts): a television, whatever its WebView's size says. */
  msx?: boolean;
}

export const WIDE_PX = 1280; // a non-touch window at least this wide is the TV layout
export const SMALL_PX = 900; // a screen whose smaller side is under this is compact
export const PHONE_PX = 600; // the smaller side under this is a phone

/** The pure decision. Order: the URL override, a TV's user agent, the Android shell, a wide mouse screen, then touch / small. */
export function decideLayout(env: LayoutEnv): Layout {
  const q = /[?&]layout=(tv|compact)\b/.exec(env.search);
  if (q) return q[1] as Layout;
  if (env.msx) return "tv";
  if (TV_WORDS.test(env.ua)) return "tv";
  if (env.capacitor) return "compact";
  if (env.width >= WIDE_PX && env.fine) return "tv";
  if (env.coarse || Math.min(env.width, env.height) < SMALL_PX) return "compact";
  return "tv";
}

export function orientOf(width: number, height: number): Orient {
  return height > width ? "portrait" : "landscape";
}

export function sizeOf(width: number, height: number): Size {
  return Math.min(width, height) < PHONE_PX ? "phone" : "tablet";
}

/** What to assume before the first touch / key / mouse: a touch device starts as "touch", a TV as "key". */
export function initialInput(layout: Layout, coarse: boolean): Input {
  return coarse ? "touch" : layout === "tv" ? "key" : "mouse";
}

export function readEnv(win: Window = window): LayoutEnv {
  const mq = (q: string) => { try { return !!win.matchMedia && win.matchMedia(q).matches; } catch { return false; } };
  return {
    ua: win.navigator.userAgent,
    search: win.location.search,
    width: win.innerWidth,
    height: win.innerHeight,
    coarse: mq("(pointer: coarse)"),
    fine: mq("(pointer: fine)"),
    capacitor: !!(win as unknown as { Capacitor?: unknown }).Capacitor,
    msx: readMsx(win),
  };
}

export interface LayoutState { layout: Layout; orient: Orient; size: Size; input: Input; compact: boolean }

let state: LayoutState = { layout: "tv", orient: "landscape", size: "tablet", input: "key", compact: false };
const listeners = new Set<(s: LayoutState) => void>();

export function isCompact(): boolean { return state.compact; }

function set(next: Partial<LayoutState>, doc: Document, force = false): void {
  const merged = { ...state, ...next };
  merged.compact = merged.layout === "compact";
  if (!force && merged.layout === state.layout && merged.orient === state.orient && merged.size === state.size && merged.input === state.input) return;
  state = merged;
  const root = doc.documentElement;
  root.setAttribute("data-layout", state.layout);
  root.setAttribute("data-orient", state.orient);
  root.setAttribute("data-size", state.size);
  root.setAttribute("data-input", state.input);
  listeners.forEach((f) => f(state));
}

/** In compact mode the page is as wide as the device (a TV keeps the 1920 px of index.html). */
function applyViewport(doc: Document, layout: Layout): void {
  if (layout !== "compact") return;
  const meta = doc.querySelector('meta[name="viewport"]');
  if (meta && !/device-width/.test(meta.getAttribute("content") || "")) meta.setAttribute("content", COMPACT_VIEWPORT);
}
/** `interactive-widget`: Chrome and Firefox make the page shorter for the soft keyboard; iPhones do not know it (trackKeyboard). */
export const COMPACT_VIEWPORT = "width=device-width, initial-scale=1, viewport-fit=cover, interactive-widget=resizes-content";

/** A field one types text into: the soft keyboard is up for it. */
export function isTextField(el: unknown): el is HTMLInputElement | HTMLTextAreaElement {
  const e = el as HTMLInputElement | null;
  if (!e || !e.tagName) return false;
  return e.tagName === "TEXTAREA" || (e.tagName === "INPUT" && !/^(file|checkbox|radio|range|button|submit|color)$/.test(e.type));
}

/** A keyboard takes at least this much of the screen; a browser's address bar coming and going takes less. */
const KEYBOARD_PX = 120;
/** What the soft keyboard leaves: null = no keyboard; `over` = it lies over the page, which keeps its full height (iPhone). */
export function keyboardRoom(typing: boolean, full: number, page: number, seen: number): { over: boolean } | null {
  if (!typing || Math.min(page, seen) > full - KEYBOARD_PX) return null;
  return { over: seen < page - 60 };
}

/**
 * Phone and tablet: `data-kb` on <html> while the soft keyboard is up ("on", or "over" where the page did not become
 * shorter: then --kb-top / --kb-h say which part of it is in sight and #app takes that part, ui.css). The field being
 * typed into is kept in the middle of what is left.
 */
function trackKeyboard(win: Window, doc: Document): () => void {
  const root = doc.documentElement, vv = win.visualViewport;
  let w = 0, full = 0, timer: ReturnType<typeof setTimeout> | undefined;
  const show = () => {
    const el = doc.activeElement as HTMLElement | null;
    if (state.compact && isTextField(el) && typeof el.scrollIntoView === "function") el.scrollIntoView({ block: "center" });
  };
  const apply = () => {
    if (!state.compact) { root.removeAttribute("data-kb"); return; }
    const typing = isTextField(doc.activeElement), page = win.innerHeight;
    if (win.innerWidth !== w || !typing || page > full) { w = win.innerWidth; full = page; }
    const seen = vv && vv.scale < 1.02 ? vv.height : page;
    const room = keyboardRoom(typing, full, page, seen);
    const was = root.getAttribute("data-kb"), now = room ? (room.over ? "over" : "on") : null;
    if (room?.over && vv) {
      root.style.setProperty("--kb-top", `${Math.max(0, Math.round(vv.offsetTop))}px`);
      root.style.setProperty("--kb-h", `${Math.round(seen)}px`);
    }
    if (was === now) return;
    if (now) root.setAttribute("data-kb", now); else root.removeAttribute("data-kb");
    // An iPhone leaves the page slid up after its keyboard: what is drawn and what the finger hits stood apart.
    if (was === "over") win.scrollTo(0, 0);
    if (now) { clearTimeout(timer); timer = setTimeout(show, 60); }
  };
  const later = () => { setTimeout(apply, 0); };
  win.addEventListener("resize", apply);
  doc.addEventListener("focusin", later);
  doc.addEventListener("focusout", later);
  vv?.addEventListener("resize", apply);
  vv?.addEventListener("scroll", apply);
  return () => {
    clearTimeout(timer);
    win.removeEventListener("resize", apply);
    doc.removeEventListener("focusin", later);
    doc.removeEventListener("focusout", later);
    vv?.removeEventListener("resize", apply);
    vv?.removeEventListener("scroll", apply);
  };
}

/**
 * Decides the layout now and keeps the attributes on <html> up to date (resize, rotation, last input used).
 * Returns the function that stops it. Call once, before `fitStage`.
 */
export function installLayout(win: Window = window, doc: Document = win.document, tvOnly = false): () => void {
  // [tvOnly]: the light build for the oldest TVs has no other layout in its stylesheet.
  const decide = (env: LayoutEnv): Layout => (tvOnly ? "tv" : decideLayout(env));
  const first = readEnv(win);
  const layout = decide(first);
  set({ layout, orient: orientOf(first.width, first.height), size: sizeOf(first.width, first.height), input: initialInput(layout, first.coarse) }, doc, true);
  applyViewport(doc, layout);
  // The page has just become as wide as the device, and not every browser says so with a "resize": a phone would stay a
  // "tablet", as measured on the 1920 px page.
  const again = layout === "compact" ? [50, 400].map((ms) => setTimeout(() => update(), ms)) : [];

  let lastWidth = first.width;
  const update = () => {
    const env = readEnv(win);
    const l = decide(env);
    // The keyboard of a small phone leaves less height than width: the phone was not turned on its side for that.
    if (l === "compact" && state.compact && env.width === lastWidth && isTextField(doc.activeElement)) return;
    lastWidth = env.width;
    set({ layout: l, orient: orientOf(env.width, env.height), size: sizeOf(env.width, env.height) }, doc);
    applyViewport(doc, l);
  };
  let lastTouch = 0;
  const onTouchEnd = () => { lastTouch = Date.now(); };
  const onTouch = (e: Event) => {
    lastTouch = Date.now();
    set({ input: "touch" }, doc);
    // A slow tap's mouse events come after the finger has gone. On the target itself: drawn anew meanwhile, it is off the page.
    e.target?.addEventListener("touchend", onTouchEnd, { once: true, passive: true });
  };
  // A tap makes the browser send mouse events a moment later: they are not a mouse.
  const onMouse = (e: MouseEvent) => {
    if (Date.now() - lastTouch < 800) return;
    if (e.type === "mousemove" && e.movementX === 0 && e.movementY === 0) return;
    set({ input: "mouse" }, doc);
  };
  // The letters of a phone's own keyboard are keys too: the finger is still the input, no remote's highlight for them.
  // Nor is the Escape the app sends itself for the browser's Back (webBack.ts): taken for a remote, the second Back left the site.
  const onKey = (e: KeyboardEvent) => {
    if (state.compact && state.input === "touch" && (e.keyCode === 229 || (isTextField(e.target) && e.keyCode !== 38 && e.keyCode !== 40) || (e.key === "Escape" && !e.isTrusted))) return;
    set({ input: "key" }, doc);
  };

  win.addEventListener("resize", update);
  win.addEventListener("orientationchange", update);
  doc.addEventListener("touchstart", onTouch, { capture: true, passive: true });
  doc.addEventListener("mousedown", onMouse, true);
  doc.addEventListener("mousemove", onMouse, { capture: true, passive: true });
  // A phone turned while its keyboard was up is measured again once the typing is over.
  const onLeave = (e: Event) => { if (state.compact && isTextField(e.target)) setTimeout(update, 400); };
  doc.addEventListener("keydown", onKey, true);
  doc.addEventListener("focusout", onLeave);
  const noKeyboard = tvOnly ? () => undefined : trackKeyboard(win, doc);
  return () => {
    noKeyboard();
    doc.removeEventListener("focusout", onLeave);
    again.forEach((id) => clearTimeout(id));
    win.removeEventListener("resize", update);
    win.removeEventListener("orientationchange", update);
    doc.removeEventListener("touchstart", onTouch, true);
    doc.removeEventListener("mousedown", onMouse, true);
    doc.removeEventListener("mousemove", onMouse, true);
    doc.removeEventListener("keydown", onKey, true);
  };
}

/** Preact hook: the current layout; the component is drawn again when it changes. */
export function useLayout(): LayoutState {
  const [s, setS] = useState(state);
  useEffect(() => {
    listeners.add(setS);
    setS(state); // it may have changed between the first draw and this effect
    return () => { listeners.delete(setS); };
  }, []);
  return s;
}
