import "./opening.css";

/**
 * Compact layout (tablet, phone): a tap on a channel changes the whole screen (the list goes, the player comes), which
 * takes a second or more of the page's thread on a 2014 tablet. This puts a black cover with a ring on the page at once,
 * one cheap element, so the first frame after the finger is already the answer; the player takes it away when it has
 * drawn itself. A plain DOM element on purpose: it must not wait for the render that is about to start.
 */
let shield: HTMLElement | null = null;
let guard: ReturnType<typeof setTimeout> | undefined;

/** The cover stays at most this long: whatever happens to the opening, the screen is never left black. */
const MAX_MS = 6000;

export function showOpening(): void {
  if (shield || typeof document === "undefined") return;
  const el = document.createElement("div");
  el.className = "opening-shield";
  el.setAttribute("aria-hidden", "true");
  const ring = document.createElement("div");
  ring.className = "opening-ring";
  el.appendChild(ring);
  document.body.appendChild(el);
  shield = el;
  guard = setTimeout(hideOpening, MAX_MS);
}

export function hideOpening(): void {
  clearTimeout(guard);
  guard = undefined;
  if (shield) { shield.remove(); shield = null; }
}

export const isOpening = (): boolean => shield !== null;
