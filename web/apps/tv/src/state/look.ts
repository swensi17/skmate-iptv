/*
 * Settings › Внешний вид applied to the whole web app the way Android applies them to the whole Compose tree:
 *  - Font size 60–140 % scales every text (Android: root Density.fontScale), popup font size 50–120 % replaces it
 *    inside popups (OwnTVPopup.kt), popup size 50–120 % scales the whole popup card (OwnTVPopup density).
 *  - Animation speed: fast 0.6, normal 1.0, slow 1.5 times every duration (ui/theme/MotionPrefs.kt Speed).
 * The stylesheets are written in fixed px and ms. Every font size becomes `calc(Npx * var(--fs, 1))` as the app is built
 * (postcss/scale-fonts.cjs); every duration is kept and rewritten here, once a speed other than the usual is chosen: at
 * the usual one the stylesheets are not read at all. Nothing changes layout boxes (dp in Android): only text and time.
 */

import { setExitSpeed } from "@skmate/ui";
import { OLD_TV } from "../platform/oldTv";

/** Android MotionPrefs.Speed factors. */
/** The text scale at 100 %. */
export const TEXT_BASE = 1.08;

export const MOTION_FACTOR = { fast: 0.6, normal: 1, slow: 1.5 } as const;

/** Every time in a duration list scaled: "300ms, 0.2s" × 1.5 → "450ms, 300ms". */
export function scaleTimes(v: string, k: number): string {
  // A time stands alone (at the start, after a space, a comma or a bracket): "spin2s" is a name, not a time.
  return v.replace(/(^|[\s,(])(\d*\.?\d+)(ms|s)(?![\w-])/g,
    (_, pre: string, n: string, unit: string) => `${pre}${Math.round(parseFloat(n) * (unit === "s" ? 1000 : 1) * k)}ms`);
}

const PX = /^(-?\d*\.?\d+)px$/;

/** How much a px line height grows for a text of [k] times its size (1 = 100 %): with it, but never below the design's. */
export const lineScale = (k: number): number => Math.max(1, k);
/** The big headings of the screens drawn to a fixed grid (guide, search, sport) grow by half: they are large already, and the place under them is taken. */
export const headScale = (k: number): number => (k > 1 ? 1 + (k - 1) / 2 : k);

/** The icons beside a text follow it by three quarters, so a row keeps room for its words. */
export const iconScale = (k: number): number => 1 + (k - 1) * 0.75;

interface Times { rule: CSSStyleRule; props: Array<[string, string, string]> }

// The sheets already taken. An engine without WeakSet keeps them in a list: taking a sheet twice would scale its sizes twice.
const seenList: CSSStyleSheet[] = [];
const seen = typeof WeakSet === "function" ? new WeakSet<CSSStyleSheet>() : {
  has: (x: CSSStyleSheet) => seenList.indexOf(x) >= 0,
  add: (x: CSSStyleSheet) => { seenList.push(x); },
};
const timed: Times[] = [];
let factor = 1;

function rulesOf(list: CSSRuleList, out: CSSStyleRule[]): void {
  for (let i = 0; i < list.length; i++) {
    const r = list[i] as CSSRule & { cssRules?: CSSRuleList; style?: CSSStyleDeclaration };
    if (r.type === 1) out.push(r as CSSStyleRule);
    else if (r.cssRules) rulesOf(r.cssRules, out); // @media, @supports
  }
}

function prepare(rule: CSSStyleRule): void {
  const st = rule.style;
  if (OLD_TV) prepareOldFont(rule, st);
  prepareTimes(rule, st);
}

/**
 * The light build's font sizes (Tizen 2.4 knows no var()): each rule's own size is kept and written again in plain px
 * times the chosen scale. Settings › font size did nothing there before ("the text stays small from the sofa"). The
 * stylesheets are read only once the size is not 100 %, so an old TV at the usual size starts as fast as before.
 */
interface OldSize { rule: CSSStyleRule; prop: string; value: string; prio: string; /** A line height, or a height counted in lines: grows with the text, never shrinks. */ line?: boolean }
const oldSized: OldSize[] = [];
let oldScale = 1;

function prepareOldFont(rule: CSSStyleRule, st: CSSStyleDeclaration): void {
  const size = st.getPropertyValue("font-size");
  let o: OldSize | null = null;
  if (size && PX.test(size.trim())) o = { rule, prop: "font-size", value: size.trim(), prio: st.getPropertyPriority("font-size") };
  else if (!size) {
    const font = st.getPropertyValue("font");
    if (font && /(^|\s)\d*\.?\d+px(?=\s|\/|$)/.test(font)) o = { rule, prop: "font", value: font, prio: st.getPropertyPriority("font") };
  }
  if (o) keepOld(o);
  const line = st.getPropertyValue("line-height");
  if (!line || !PX.test(line.trim())) return;
  for (const prop of ["line-height", "height", "max-height", "min-height"]) {
    const v = st.getPropertyValue(prop).trim();
    if (PX.test(v)) keepOld({ rule, prop, value: v, prio: st.getPropertyPriority(prop), line: true });
  }
}

function keepOld(o: OldSize): void {
  oldSized.push(o);
  if (oldScale !== 1) resizeOld(o);
}

/** "20px" or "600 20px Sans" with its size times [k], in plain px. */
export function timesPx(v: string, k: number): string {
  return v.replace(/(^|\s)(\d*\.?\d+)px(?=\s|\/|$)/, (_, pre: string, n: string) => `${pre}${Math.round(parseFloat(n) * k * 10) / 10}px`);
}

function resizeOld(o: OldSize): void {
  const k = o.line ? lineScale(oldScale) : oldScale;
  o.rule.style.setProperty(o.prop, k === 1 ? o.value : timesPx(o.value, k), o.prio);
}

function prepareTimes(rule: CSSStyleRule, st: CSSStyleDeclaration): void {
  const props: Array<[string, string, string]> = [];
  for (const what of ["transition", "animation"]) {
    if (st.getPropertyValue(`${what}-duration`)) {
      for (const name of [`${what}-duration`, `${what}-delay`]) {
        const v = st.getPropertyValue(name);
        if (v && v.indexOf("var(") < 0 && /\d/.test(v)) props.push([name, v, st.getPropertyPriority(name)]);
      }
      continue;
    }
    // A shorthand with a var() in it (the easing token) keeps its longhands empty: its times are scaled in place.
    const sh = st.getPropertyValue(what);
    if (sh && /\dm?s/.test(sh)) props.push([what, sh, st.getPropertyPriority(what)]);
  }
  for (let i = 0; i < st.length; i++) {
    const name = st[i]!;
    if (name.indexOf("--") !== 0) continue;
    const v = st.getPropertyValue(name);
    if (/^\s*\d*\.?\d+m?s\s*$/.test(v)) props.push([name, v.trim(), st.getPropertyPriority(name)]);
  }
  if (props.length > 0) {
    const t: Times = { rule, props };
    timed.push(t);
    if (factor !== 1) speed(t);
  }
}

function speed(t: Times): void {
  for (const [name, v, prio] of t.props) t.rule.style.setProperty(name, scaleTimes(v, factor), prio);
}

/** Takes every stylesheet not yet taken (the app's, and those a lazy screen brings later). */
function scan(): void {
  if (typeof document === "undefined") return;
  for (let i = 0; i < document.styleSheets.length; i++) {
    const sheet = document.styleSheets[i] as CSSStyleSheet;
    if (seen.has(sheet)) continue;
    let list: CSSRuleList;
    try { list = sheet.cssRules; } catch { continue; } // another origin's sheet: not ours to change
    seen.add(sheet);
    const rules: CSSStyleRule[] = [];
    rulesOf(list, rules);
    rules.forEach(prepare);
  }
}

let watching = false;
function watch(): void {
  if (watching || typeof MutationObserver !== "function" || typeof document === "undefined") return;
  watching = true;
  let queued = false;
  const later = () => { if (queued) return; queued = true; setTimeout(() => { queued = false; scan(); }, 0); };
  new MutationObserver(later).observe(document.head, { childList: true, subtree: true, characterData: true });
  document.addEventListener("load", (e) => { if ((e.target as Element | null)?.tagName === "LINK") later(); }, true);
}

/** The stylesheets were written again (state/oldColours.ts): their rules are new, and [applyLook] takes them from the start. */
export function sheetsRewritten(): void {
  timed.length = 0;
  oldSized.length = 0;
}

/** Sets a custom property only when it changes: --fs feeds every font size, so a needless write restyles the page. */
export function setVar(root: HTMLElement, name: string, value: string | null): void {
  const now = root.style.getPropertyValue(name);
  if (value === null) { if (now) root.style.removeProperty(name); return; }
  if (now !== value) root.style.setProperty(name, value);
}

export interface Look {
  fontSize: number;
  popupFontSize: number;
  popupSize: number;
  motionSpeed: keyof typeof MOTION_FACTOR;
}

/** Applies the text sizes, the popup size and the animation speed; cheap when nothing changed. */
export function applyLook(l: Look, root: HTMLElement = document.documentElement): void {
  const k = MOTION_FACTOR[l.motionSpeed] ?? 1;
  // Thousands of rules are read here: only when there is a time (or, in the light build, a size) to change in them.
  const oldK = OLD_TV ? Math.max(60, Math.min(140, l.fontSize)) / 100 : 1;
  if (k !== 1 || timed.length > 0 || oldK !== 1 || oldSized.length > 0) { scan(); watch(); }
  if (oldK !== oldScale) { oldScale = oldK; oldSized.forEach(resizeOld); }
  const pctOf = (n: number, a: number, b: number) => String(Math.max(a, Math.min(b, n)) / 100);
  // 100 % is a little larger than the design sizes (2.7.1): easier to read from the sofa.
  setVar(root, "--fs", String(Math.round(Number(pctOf(l.fontSize, 60, 140)) * TEXT_BASE * 1000) / 1000));
  const text = Number(pctOf(l.fontSize, 60, 140));
  const three = (n: number) => String(Math.round(n * 1000) / 1000);
  setVar(root, "--fs-l", three(text));
  setVar(root, "--tl", three(lineScale(text)));
  setVar(root, "--ic", three(iconScale(text)));
  setVar(root, "--ic-popup", three(iconScale(Number(pctOf(l.popupFontSize, 50, 120)))));
  setVar(root, "--fs-h", three(headScale(text) * TEXT_BASE));
  setVar(root, "--tl-h", three(lineScale(headScale(text))));
  setVar(root, "--fs-popup", pctOf(l.popupFontSize, 50, 120));
  setVar(root, "--tl-popup", three(lineScale(Number(pctOf(l.popupFontSize, 50, 120)))));
  // Long texts under a fixed picture give up a line instead of running off the screen.
  if (text >= 1.15) root.setAttribute("data-big-text", ""); else root.removeAttribute("data-big-text");
  setVar(root, "--popup-zoom", pctOf(l.popupSize, 50, 120));
  if (k !== factor) {
    factor = k;
    setExitSpeed(k);
    timed.forEach(speed);
  }
}

/** The font families Android offers, as CSS stacks. Only Plus Jakarta Sans (and Roboto's Cyrillic) are bundled in the web app. */
export function fontStack(id: string): string | null {
  switch (id) {
    case "SYSTEM_SANS": return `Roboto, "Samsung One", "SamsungOneUI", "LG Smart UI", "Segoe UI", Arial, sans-serif`;
    case "MONOSPACE": return `"JetBrains Mono", "Roboto Mono", "DejaVu Sans Mono", monospace`;
    case "LORA": return `Lora, Georgia, "Times New Roman", serif`;
    case "PLAYFAIR_DISPLAY": return `"Playfair Display", Georgia, "Times New Roman", serif`;
    case "DANCING_SCRIPT": return `"Dancing Script", "Comic Sans MS", cursive`;
    case "POPPINS": return `Poppins, Roboto, "Samsung One", Arial, sans-serif`;
    default: return null; // PLUS_JAKARTA_SANS: the stack in tokens.css
  }
}

/** Focus highlight presets (SettingsScreen.kt FocusColorPresets): "" = the accent's own, then yellow, white, the six accents (dark primaries). */
export const FOCUS_PRESETS: Array<{ hex: string; key: string }> = [
  { hex: "", key: "sa_settings_subtitle_default" },
  { hex: "#F5B400", key: "sa_settings_clock_color_yellow" },
  { hex: "#FFFFFF", key: "sa_settings_clock_color_white" },
  { hex: "#52DBC8", key: "sa_settings_accent_teal" },
  { hex: "#6FB0FF", key: "sa_settings_accent_blue" },
  { hex: "#CBBEFF", key: "sa_settings_accent_violet" },
  { hex: "#6FDB94", key: "sa_settings_accent_green" },
  { hex: "#FFB95C", key: "sa_settings_accent_amber" },
  { hex: "#F2F0ED", key: "sa_settings_accent_ink" },
];
