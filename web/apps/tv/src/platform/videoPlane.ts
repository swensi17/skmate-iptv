import { OLD_TV } from "./oldTv";
import { inDesktop, onPictureMoved, PLANE_ATTR } from "@skmate/player";
import { repaintVideo } from "./repaint";
import { detectPlatform } from "./index";

/**
 * A Samsung Tizen TV draws the picture on its own plane under the page: the page must be see-through where the video is,
 * or the TV shows a flat lilac screen with the sound still playing (found on a UE75RU7100). But the plane is lilac (or
 * black) wherever nothing is drawn, so the page may be see-through ONLY over the picture: elsewhere the glass panels would
 * show the lilac through. While a video plays, the root gets the class `video-on` (ui.css makes the page itself transparent
 * and paints the page colour on a layer behind it, with a hole cut exactly where each playing <video> is: `--video-hole`).
 * While nothing plays (opening, a switch, an error) the page keeps its own opaque background, so no lilac or black flashes.
 * Short stalls ("waiting") do not end it, they would make the picture flicker.
 * A TV says it has data for a second or two before it draws anything, and the window stood see-through meanwhile (#5543):
 * the page opens once the picture has begun ("playing", or its clock moved), and stays open until the element is emptied.
 * Samsung's own player (AVPlay) draws on the same plane while the page's <video> stays empty and hidden, marked with
 * PLANE_ATTR. Unseen here, the page stayed opaque over it: sound and a black screen.
 * The window a picture stands in (the preview, the guide, the search) has a black ground and the channel's logo of its
 * own: it carries SEE_ATTR while the picture is there, and the styles take them away (#5053, #5160).
 */
export const SEE_ATTR = "data-see";

/** True when the element can really be seen: no ancestor is hidden, transparent or off the screen (a screen left behind keeps its <video> playing for a moment). */
function shown(v: HTMLElement, r: DOMRect): boolean {
  if (r.right <= 0 || r.bottom <= 0 || r.left >= window.innerWidth || r.top >= window.innerHeight) return false;
  // Samsung's own player hides the video it draws for: what is around it tells.
  for (let el: HTMLElement | null = v.getAttribute(PLANE_ATTR) ? v.parentElement : v, depth = 0; el && depth < 12; el = el.parentElement, depth++) {
    const cs = window.getComputedStyle(el);
    if (cs.display === "none" || cs.visibility === "hidden" || Number(cs.opacity) < 0.05) return false;
  }
  return true;
}

/**
 * The oldest TVs (the light build: no CSS variables, no clip-path) cannot cut the hole: there four plain strips in the
 * page's colour stand around the first playing picture instead, so the page stays its grey and only the video shows
 * through. [color] is the page's own background, read while it was still opaque.
 * Every Samsung gets them too: a cut hole left the pieces the TV draws the page in (256 dots wide) as they were, and
 * the guide's picture stood behind a plate from dot 256 to dot 768 (#5437). Nothing lies over the picture this way.
 */
function frameAround(strips: HTMLDivElement[], r: { x1: number; y1: number; x2: number; y2: number } | null, color: string): HTMLDivElement[] {
  if (!r) { strips.forEach((d) => d.parentNode && d.parentNode.removeChild(d)); return []; }
  const out = strips.length === 4 ? strips : [0, 1, 2, 3].map(() => {
    const d = document.createElement("div");
    d.setAttribute("aria-hidden", "true");
    d.style.cssText = "position:fixed;z-index:-1;pointer-events:none;";
    document.body.insertBefore(d, document.body.firstChild);
    return d;
  });
  const w = window.innerWidth, h = window.innerHeight;
  const boxes = [[0, 0, w, r.y1], [0, r.y2, w, h - r.y2], [0, r.y1, r.x1, r.y2 - r.y1], [r.x2, r.y1, w - r.x2, r.y2 - r.y1]];
  boxes.forEach((b, i) => {
    const st = (out[i] as HTMLDivElement).style;
    st.left = `${b[0]}px`; st.top = `${b[1]}px`; st.width = `${Math.max(0, b[2] as number)}px`; st.height = `${Math.max(0, b[3] as number)}px`; st.background = color;
  });
  return out;
}

/**
 * The Windows and Linux app cuts each picture as a figure of its own, with the round corners of the window it stands in:
 * one broken line around all of them left a dash at the corner it came from. [v] fills its parent.
 */
function roundHole(v: HTMLElement, x1: number, y1: number, x2: number, y2: number): string {
  const box = v.parentElement;
  const scale = box && box.offsetWidth ? (x2 - x1) / box.offsetWidth : 1; // the page is drawn for 1920 and scaled
  const round = box ? parseFloat(window.getComputedStyle(box).borderTopLeftRadius) : 0;
  const r = Math.min((round || 0) * scale, (x2 - x1) / 2, (y2 - y1) / 2);
  const turn = (x: number, y: number) => `A${r} ${r} 0 0 1 ${x} ${y}`;
  return `M${x1 + r} ${y1}H${x2 - r}${turn(x2, y1 + r)}V${y2 - r}${turn(x2 - r, y2)}H${x1 + r}${turn(x1, y2 - r)}V${y1 + r}${turn(x1 + r, y1)}Z`;
}

/** Ticks between full checks of what hides a picture (the rest reuse the last answer while it has not moved). */
const DEEP_EVERY = 4;

export function installVideoPlane(root: HTMLElement = document.documentElement, light = OLD_TV, samsung = detectPlatform() === "tizen"): void {
  let last = "";
  let strips: HTMLDivElement[] = [];
  let pageColor = "";
  let frames: HTMLElement[] = [];
  /** The pictures the page was open over last. */
  let stood: HTMLElement[] = [];
  // A weak Tizen box paid a style walk up twelve ancestors for every picture twice a second, over playing video and the
  // list scrolling: a picture that stays where it was keeps its answer, and the walk runs again on an event or every 2 s.
  // Only a picture that is seen: one still fading in was taken for hidden for those 2 s, its sound playing already.
  const seen = new WeakMap<HTMLElement, { at: string; shown: boolean }>();
  let tick = 0;
  /** The pictures that have begun; before that, the clock as it was first seen. */
  const begun = new WeakMap<HTMLElement, number | true>();
  const begins = (v: HTMLVideoElement): boolean => {
    const from = begun.get(v);
    if (from === true) return true;
    if (v.readyState < 3) return false;
    if (from === undefined || from === v.currentTime) { begun.set(v, v.currentTime); return false; }
    begun.set(v, true);
    return true;
  };
  const heard = (e: Event) => {
    const v = e.target as HTMLElement | null;
    if (v && e.type === "playing") begun.set(v, true); else if (v && e.type === "emptied") begun.delete(v);
    sync();
  };
  const sync = (fresh: unknown = true) => {
    if (document.hidden) return;
    const deep = fresh !== false || ++tick % DEEP_EVERY === 0;
    const vs: HTMLElement[] = [];
    const videos = document.getElementsByTagName("video");
    for (let i = 0; i < videos.length; i++) { const v = videos[i]; if (v && (v.getAttribute(PLANE_ATTR) || !v.paused && !v.ended && begins(v) && v.videoWidth)) vs.push(v); }
    const holes: string[] = [];
    const open: HTMLElement[] = [];
    let first: { x1: number; y1: number; x2: number; y2: number } | null = null;
    for (let i = 0; i < vs.length; i++) {
      const v = vs[i] as HTMLElement;
      const r = v.getBoundingClientRect();
      if (r.width < 2 || r.height < 2) continue;
      const x1 = Math.round(r.left), y1 = Math.round(r.top), x2 = Math.round(r.right), y2 = Math.round(r.bottom);
      const at = `${x1},${y1},${x2},${y2}`;
      const known = seen.get(v);
      const isShown = !deep && known && known.shown && known.at === at ? true : shown(v, r);
      seen.set(v, { at, shown: isShown });
      if (!isShown) continue;
      holes.push(inDesktop() ? roundHole(v, x1, y1, x2, y2) : `${x1}px ${y1}px, ${x1}px ${y2}px, ${x2}px ${y2}px, ${x2}px ${y1}px, ${x1}px ${y1}px`);
      open.push(v);
      if (!first) first = { x1, y1, x2, y2 };
    }
    const now = open.map((v) => v.parentElement).filter((x): x is HTMLElement => x !== null);
    frames.forEach((f) => { if (now.indexOf(f) < 0) f.removeAttribute(SEE_ATTR); });
    now.forEach((f) => { if (frames.indexOf(f) < 0) f.setAttribute(SEE_ATTR, "on"); });
    frames = now;
    const key = holes.join("|");
    if (key === last) return;
    last = key;
    if (light && !root.classList.contains("video-on")) {
      const bg = window.getComputedStyle(document.body).backgroundColor;
      pageColor = bg && bg !== "transparent" && bg !== "rgba(0, 0, 0, 0)" ? bg : window.getComputedStyle(root).backgroundColor || "#232629";
    }
    // Strips stand around one picture; several can only be cut.
    const framed = samsung && !light && holes.length === 1;
    if (light) strips = frameAround(strips, holes.length ? first : null, pageColor || "#232629");
    else if (samsung) { strips = frameAround(strips, framed ? first : null, "var(--page)"); root.classList[framed ? "add" : "remove"]("video-framed"); }
    const before = stood;
    stood = open;
    if (!holes.length) { root.classList.remove("video-on"); root.style.removeProperty("--video-hole"); return; }
    root.style.setProperty("--video-hole", inDesktop() ? `path(evenodd, "M0 0H32000V32000H0Z${holes.join("")}")` : `polygon(evenodd, 0 0, 100% 0, 100% 100%, 0 100%, 0 0, ${holes.join(", ")})`);
    root.classList.add("video-on");
    // A Samsung live stream may name its size only after "playing": the hole opens then, later than the redraws that
    // follow "playing", and the plane stayed blank under it until something else on the page was drawn (#4398).
    // So does a picture that moved: into the channel list's window and back (#5273).
    open.forEach((v) => repaintVideo(v, undefined, before.indexOf(v) >= 0));
  };
  for (const ev of ["playing", "pause", "ended", "emptied", "error", "abort", "loadeddata", "resize"]) document.addEventListener(ev, heard, true);
  window.addEventListener("resize", () => sync());
  onPictureMoved(() => sync());
  setInterval(() => sync(false), 500); // a moved or removed element raises no event
}
