import type { ComponentChildren } from "preact";
import { useEffect, useRef, useState } from "preact/hooks";

/** As long as the longest of the ways out that name no time of their own: the side panel's (--st-panel-ms). */
export const EXIT_MS = 240;
let slower = 1;
/** Settings › animation speed: the way out takes so many times its usual time, and what leaves is kept as long. */
export function setExitSpeed(k: number): void { slower = k; }

/**
 * Keeps what it shows on screen for a moment after [show] turns false, so it can leave smoothly instead of
 * vanishing. The content is a function of `closing`: it adds the exit animation while that is true.
 */
export function Presence(p: { show: boolean; ms?: number; children: (closing: boolean) => ComponentChildren }) {
  const [mounted, setMounted] = useState(p.show);
  const last = useRef(p.children);
  if (p.show) last.current = p.children;
  useEffect(() => {
    if (p.show) { setMounted(true); return; }
    if (!mounted) return; // never shown (every row's menu, at rest): nothing to take away, no timer
    const id = setTimeout(() => setMounted(false), (p.ms ?? EXIT_MS) * slower);
    return () => clearTimeout(id);
  }, [p.show]);
  if (!p.show && !mounted) return null;
  return <>{last.current(!p.show)}</>;
}
