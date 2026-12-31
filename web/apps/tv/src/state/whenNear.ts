/**
 * Tells once [el] is within [margin] px of the window of [root]. The TVs of 2016 (Tizen 2.4, webOS 3) have no
 * IntersectionObserver: there its place is looked at as the page scrolls. Without that the library's rows stayed empty.
 */
export function whenNear(el: Element, root: Element | null, margin: number, near: () => void): () => void {
  let stop: (() => void) | null = null, told = false;
  const tell = (on: boolean) => { if (!on || told) return; told = true; stop?.(); near(); };
  stop = whileNear(el, root, margin, tell);
  return stop;
}
/** Tells each time [el] comes within [margin] px of that window and each time it leaves it. */
export function whileNear(el: Element, root: Element | null, margin: number, tell: (on: boolean) => void): () => void {
  if (typeof IntersectionObserver === "function") {
    // The last word counts: an element that passed by between two looks is where it is now.
    const seen = new IntersectionObserver((e) => { const x = e[e.length - 1]; if (x) tell(x.isIntersecting); }, { root, rootMargin: `${margin}px 0px` });
    seen.observe(el);
    return () => seen.disconnect();
  }
  let timer: ReturnType<typeof setTimeout> | undefined, was: boolean | null = null;
  const look = () => {
    timer = undefined;
    const at = el.getBoundingClientRect(), page = root?.getBoundingClientRect();
    const on = at.bottom >= (page ? page.top : 0) - margin && at.top <= (page ? page.bottom : window.innerHeight) + margin;
    if (on !== was) { was = on; tell(on); }
  };
  const soon = () => { if (timer === undefined) timer = setTimeout(look, 100); };
  const on: EventTarget = root ?? window;
  const stop = () => { clearTimeout(timer); on.removeEventListener("scroll", soon); };
  on.addEventListener("scroll", soon);
  timer = setTimeout(look, 0);
  return stop;
}
