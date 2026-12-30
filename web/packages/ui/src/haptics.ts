/**
 * A light touch of the phone's vibration under the finger (phone and tablet only; a TV, a remote and a mouse never feel
 * it). Android vibrates through navigator.vibrate. iPhone Safari and its web views (MSX) have no vibrate: there the
 * one thing that makes the Taptic Engine tick is a native switch (`<input type="checkbox" switch>`, iOS 17.4+) being
 * toggled, so a hidden one is clicked through its label. Older iPhones simply stay still.
 */

import { isTextField } from "./layout";

export type HapticKind = "tap" | "select" | "press" | "success" | "warning";

/** Android patterns (ms): a tap barely felt, a choice a little firmer, a long press firm, two beats for done / wrong. */
export const HAPTIC_PATTERN: Record<HapticKind, number | number[]> = {
  tap: 8,
  select: 12,
  press: 22,
  success: [12, 60, 16],
  warning: [24, 70, 24],
};
/** How many switch ticks each kind is on an iPhone, and how far apart. */
const IOS_TICKS: Record<HapticKind, number> = { tap: 1, select: 1, press: 1, success: 2, warning: 2 };
const IOS_GAP_MS = 80;
/** Taps closer than this make one tick: a fast double tap or a click that bubbles twice never buzzes twice. */
const MIN_GAP_MS = 40;

let enabled = true;
let lastAt = 0;
let host: HTMLLabelElement | null = null;

/** Settings › vibration: off makes every call do nothing. */
export function setHaptics(on: boolean): void { enabled = on; }

/** An iPhone or an iPad (iPadOS says it is a Mac, but a Mac has no touch points). */
export function isIos(ua = typeof navigator !== "undefined" ? navigator.userAgent : "", touchPoints = typeof navigator !== "undefined" ? navigator.maxTouchPoints || 0 : 0): boolean {
  return /iP(hone|ad|od)/.test(ua) || (/Macintosh/.test(ua) && touchPoints > 1);
}

function iosHost(): HTMLLabelElement | null {
  if (host && host.isConnected) return host;
  if (typeof document === "undefined" || !document.body) return null;
  const label = document.createElement("label");
  label.setAttribute("aria-hidden", "true");
  label.className = "st-haptic";
  label.style.cssText = "position:fixed;left:0;top:0;width:1px;height:1px;opacity:0;pointer-events:none;overflow:hidden;";
  const input = document.createElement("input");
  input.type = "checkbox";
  input.setAttribute("switch", "");
  input.tabIndex = -1;
  label.appendChild(input);
  document.body.appendChild(label);
  host = label;
  return label;
}

/** True for an element of the hidden switch (its clicks are not taps to answer). */
export function isHapticHost(el: EventTarget | null): boolean {
  return !!host && el instanceof Node && host.contains(el);
}

/**
 * The switch takes the focus with its click: a text field just tapped lost its caret and the keyboard went away. No tick
 * while something is typed; elsewhere the focus goes back to where it was.
 */
function tick(label: HTMLLabelElement): void {
  const on = document.activeElement as HTMLElement | null;
  if (isTextField(on)) return;
  label.click();
  if (!label.contains(document.activeElement)) return;
  if (on && on !== document.body && on.isConnected) on.focus({ preventScroll: true });
  else (document.activeElement as HTMLElement).blur();
}

/** One touch of vibration of [kind]; nothing where the device cannot. */
export function haptic(kind: HapticKind = "tap"): void {
  if (!enabled || typeof navigator === "undefined") return;
  const now = Date.now();
  if (now - lastAt < MIN_GAP_MS) return;
  lastAt = now;
  const nav = navigator as Navigator & { vibrate?: (p: number | number[]) => boolean };
  if (typeof nav.vibrate === "function") {
    try { nav.vibrate(HAPTIC_PATTERN[kind]); } catch { /* blocked: stays still */ }
    return;
  }
  if (!isIos()) return;
  const label = iosHost();
  if (!label) return;
  tick(label);
  for (let i = 1; i < IOS_TICKS[kind]; i++) setTimeout(() => tick(label), IOS_GAP_MS * i);
}

const TAPPABLE = 'button, a[href], [role="tab"], [role="button"], [role="switch"], input[type="checkbox"], select, [data-focus]';

/**
 * Every tap of a finger on something that answers (a button, a tab, a row) ticks once; a switch or a tab a little
 * firmer. Only fingers: the pointer type of the last press decides. Returns the function that stops it.
 */
export function installHaptics(doc: Document = document): () => void {
  let finger = false;
  const down = (e: Event) => { finger = (e as PointerEvent).pointerType === "touch"; };
  const touch = () => { finger = true; };
  const click = (e: Event) => {
    if (!finger || isHapticHost(e.target)) return;
    const el = e.target instanceof Element ? e.target.closest(TAPPABLE) : null;
    if (!el || (el as HTMLButtonElement).disabled) return;
    const firm = el.matches('[role="tab"], [role="switch"], input[type="checkbox"], [aria-pressed], [aria-selected]');
    haptic(firm ? "select" : "tap");
  };
  doc.addEventListener("pointerdown", down, true);
  doc.addEventListener("touchstart", touch, { capture: true, passive: true });
  doc.addEventListener("click", click, true);
  return () => {
    doc.removeEventListener("pointerdown", down, true);
    doc.removeEventListener("touchstart", touch, true);
    doc.removeEventListener("click", click, true);
  };
}
