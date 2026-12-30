/**
 * Tells once [el] is within [margin] px of the window of [root]. The TVs of 2016 (Tizen 2.4, webOS 3) have no
 * IntersectionObserver: there its place is looked at as the page scrolls. Without that the library's rows stayed empty.
 */
export function whenNear(el: Element, root: Element | null, margin: number, near: () => void): () => void { return tell(el, root, margin, true, near); }
/** Tells once [el] is further than [margin] px from that window: what stands in it may go. */
export function whenFar(el: Element, root: Element | null, margin: number, far: () => void): () => void { return tell(el, root, margin, false, far); }

function tell(el: Element, root: Element | null, margin: number, want: boolean, say: () => void): () => void {
  if (typeof IntersectionObserver === "function") {
    // The last word counts: an element that passed by between two looks is where it is now.
    const seen = new IntersectionObserver((e) => { const x = e[e.length - 1]; if (x && x.isIntersecting === want) say(); }, { root, rootMargin: `${margin}px 0px` });
    seen.observe(el);
    return () => seen.disconnect();
  }
  let timer: ReturnType<typeof setTimeout> | undefined;
  const look = () => {
    timer = undefined;
    const at = el.getBoundingClientRect(), page = root?.getBoundingClientRect();
    const out = at.bottom < (page ? page.top : 0) - margin || at.top > (page ? page.bottom : window.innerHeight) + margin;
    if (out === want) return;
    stop();
    say();
  };
  const soon = () => { if (timer === undefined) timer = setTimeout(look, 100); };
  const on: EventTarget = root ?? window;
  const stop = () => { clearTimeout(timer); on.removeEventListener("scroll", soon); };
  on.addEventListener("scroll", soon);
  timer = setTimeout(look, 0);
  return stop;
}
