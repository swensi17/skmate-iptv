/**
 * The rows of films are drawn once they come near the window, told by an IntersectionObserver. Chromium has it from 51
 * and `isIntersecting` from 58, ResizeObserver from 64: on an older engine (webOS 3-4, Tizen 3-5, an old box under Media
 * Station X) the library stood with its first two rows only. Here is as much of the two as this app uses.
 */
type Seen = { target: Element; isIntersecting: boolean };
type Rect = { top: number; bottom: number; left: number; right: number; height: number; width: number };

/** Whether [el] stands in [root] made taller by [spare] px above and below. A box that is not laid out never does. */
export function nearBy(el: Rect, root: Pick<Rect, "top" | "bottom">, spare: number): boolean {
  return (el.height > 0 || el.width > 0) && el.bottom >= root.top - spare && el.top <= root.bottom + spare;
}

const LOOK_MS = 100;

export function installObservers(w: Window = window): void {
  const g = w as unknown as Record<string, unknown> & { IntersectionObserverEntry?: { prototype: object } };
  const has = typeof g.IntersectionObserver === "function" && !!g.IntersectionObserverEntry && "isIntersecting" in g.IntersectionObserverEntry.prototype;
  if (!has) {
    g.IntersectionObserver = class {
      private seen: Seen[] = [];
      private timer = 0;
      private spare: number;
      private root: Element | null;
      constructor(private tell: (e: Seen[]) => void, o: { root?: Element | null; rootMargin?: string } = {}) {
        this.root = o.root ?? null;
        this.spare = parseInt(o.rootMargin ?? "0", 10) || 0;
        // Captured: whatever scrolls around the row, the page itself or a box in it.
        w.document.addEventListener("scroll", this.later, true);
        w.addEventListener("resize", this.later);
      }
      private later = () => { if (!this.timer) this.timer = w.setTimeout(this.look, LOOK_MS); };
      private look = () => {
        this.timer = 0;
        const box = this.root ? this.root.getBoundingClientRect() : { top: 0, bottom: w.innerHeight }, changed: Seen[] = [];
        for (const x of this.seen) {
          const now = nearBy(x.target.getBoundingClientRect(), box, this.spare);
          if (now !== x.isIntersecting) { x.isIntersecting = now; changed.push({ target: x.target, isIntersecting: now }); }
        }
        if (changed.length > 0) this.tell(changed);
        // A row drawn above moves those under it without a scroll.
        if (changed.length > 0 && this.seen.length > 0) this.later();
      };
      observe(target: Element) { this.seen.push({ target, isIntersecting: false }); this.later(); }
      unobserve(target: Element) { this.seen = this.seen.filter((x) => x.target !== target); }
      disconnect() {
        this.seen = [];
        w.clearTimeout(this.timer);
        w.document.removeEventListener("scroll", this.later, true);
        w.removeEventListener("resize", this.later);
      }
    };
  }
  if (typeof g.ResizeObserver !== "function") {
    // The boxes watched here change with the window alone.
    g.ResizeObserver = class {
      private timer = 0;
      private on = () => { w.clearTimeout(this.timer); this.timer = w.setTimeout(() => this.tell(), 0); };
      constructor(private tell: () => void) { w.addEventListener("resize", this.on); }
      observe() { this.on(); }
      unobserve() { /* the window is what is listened to */ }
      disconnect() { w.clearTimeout(this.timer); w.removeEventListener("resize", this.on); }
    };
  }
}
