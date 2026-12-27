export const STAGE_W = 1728;
export const STAGE_H = 972;

/**
 * A window of a computer is seldom 16:9. Taller than that, the stage grows down with it (up to half as tall again) in
 * place of empty bands above and below: the lists show more rows. Wider, it stays 972 with bands at the sides.
 */
export function heightFor(width: number, height: number): number {
  if (width <= 0 || height <= 0) return STAGE_H;
  return Math.max(STAGE_H, Math.min(STAGE_H * 1.5, Math.round((STAGE_W * height) / width)));
}
let stretches = false;
let tall = STAGE_H;
const watchers = new Set<(h: number) => void>();
/** Call before `fitStage`: the stage follows the height of the window. A TV's stage never does. */
export function stretchStage(top?: () => number): void { stretches = true; if (top) barAbove = top; }
/** What the window keeps at its top for its own bar (views/WindowBar.tsx). */
let barAbove: () => number = () => 0;
/** The height of the stage now, in its own pixels. */
export const stageHeight = (): number => tall;
export function watchStageHeight(f: (h: number) => void): () => void {
  watchers.add(f);
  return () => { watchers.delete(f); };
}

/** The largest scale at which the whole design (1728×972 = Android mpx at its default 100% UI zoom: 1920 px / 1.111) fits the window, never beyond what the screen can show crisply. */
export function fitScale(width: number, height: number, tall = STAGE_H): number {
  if (width <= 0 || height <= 0) return 1;
  const scale = Math.min(width / STAGE_W, height / tall);
  // A window a pixel or two off 1920×1080 (the Windows app's zoom rounds to whole pixels) is drawn unscaled: a
  // scale of 0.999 already blurs every letter, a lost pixel at the edge does not show.
  return Math.abs(scale - 1) < 0.005 ? 1 : scale;
}

/**
 * Where the 1920×1080 box sits so that it is centred, in whole pixels: a centre at half a pixel (an odd window size)
 * smears every letter even when the box is not scaled at all.
 */
export function stageOffset(width: number, height: number, tall = STAGE_H): { left: number; top: number } {
  return { left: Math.round((width - STAGE_W) / 2), top: Math.round((height - tall) / 2) };
}

/**
 * The size the stage is fitted to. An LG app is always full screen and appinfo.json asks for a 1920×1080 picture, yet
 * some webOS 3 sets (HD Ready ones, LJ480U) report the old 1280×720 window, and a screen of the same size, while the
 * picture is 1920×1080: the stage then filled two thirds of the screen. A 16:9 window smaller than that, on webOS, is
 * the full picture: 1920×1080.
 */
export function viewSize(win: Pick<Window, "innerWidth" | "innerHeight"> & { screen?: { width?: number; height?: number }; navigator?: { userAgent?: string } }): { w: number; h: number } {
  const w = win.innerWidth;
  const h = win.innerHeight;
  const ua = (win.navigator && win.navigator.userAgent) || "";
  if (/web0s|webos/i.test(ua) && w > 0 && h > 0 && w < 1920 && h < 1080 && Math.abs(w / h - 16 / 9) < 0.05) return { w: 1920, h: 1080 };
  return { w, h };
}

/** Keeps `--stage-scale` and the box position on the root in step with the window; returns the function that stops it. */
/**
 * Settings › interface scale on a browser without CSS variables (Tizen 2.4): there `--ui-zoom` is never read, the
 * stage's own transform takes it. Set by the settings; a fitted stage is redrawn at once.
 */
let plainZoom = 1;
let refit: (() => void) | null = null;
export function setStageZoom(z: number): void {
  if (!(z > 0) || z === plainZoom) return;
  plainZoom = z;
  refit?.();
}

export function fitStage(root: HTMLElement = document.documentElement, win: Window = window): () => void {
  let lastW = -1;
  let lastH = -1;
  const typing = () => {
    const el = win.document.activeElement;
    return el instanceof HTMLInputElement || el instanceof HTMLTextAreaElement;
  };
  const css = (win as unknown as { CSS?: { supports?: (a: string, b?: string) => boolean } }).CSS;
  const varsWork = !!(css && css.supports && css.supports("--a", "0"));
  const apply = () => {
    // The compact layout (tablets, phones) has no stage: #app fills the window by CSS.
    if (root.getAttribute("data-layout") === "compact") {
      root.style.removeProperty("--stage-scale");
      root.style.removeProperty("--stage-left");
      root.style.removeProperty("--stage-top");
      return;
    }
    const { w, h: whole } = viewSize(win);
    const above = barAbove(), h = whole - above;
    // A TV's on-screen keyboard makes the window shorter while a field is being typed in. Refitting then would shrink
    // the whole interface away from the viewer; the keyboard only covers the bottom, so the stage stays as it was
    // (the entry panel keeps its field near the top for this reason) and is fitted again once the keyboard is gone.
    if (typing() && w === lastW && h < lastH) return;
    lastW = w;
    lastH = h;
    // The window said to be smaller than the picture (above): the page, which clips to its window, is given the
    // picture's size too, or everything past 1280×720 is cut off, the first screen's buttons with it (webOS 3.9, #3589).
    const wider = w > win.innerWidth;
    for (const box of [root, win.document.body]) {
      if (!box || !box.style) continue;
      if (wider) { box.style.width = `${w}px`; box.style.height = `${h}px`; }
      else if (box.style.width) { box.style.width = ""; box.style.height = ""; }
    }
    if (stretches) {
      const next = heightFor(w, h);
      root.style.setProperty("--stage-h", `${next}px`);
      if (next !== tall) { tall = next; watchers.forEach((f) => f(next)); }
    }
    const { left, top } = stageOffset(w, h, tall);
    root.style.setProperty("--stage-scale", String(fitScale(w, h, tall)));
    root.style.setProperty("--stage-left", `${left}px`);
    root.style.setProperty("--stage-top", `${top + above}px`);
    // A browser without CSS variables (Tizen 2.4): the stage is placed by its own style.
    if (!varsWork) {
      const app = typeof win.document.getElementById === "function" ? win.document.getElementById("app") : null;
      const scale = `scale(${fitScale(w, h) * plainZoom})`;
      if (app) { app.style.left = `${left}px`; app.style.top = `${top}px`; app.style.transform = scale; (app.style as unknown as Record<string, string>).webkitTransform = scale; }
    }
  };
  apply();
  if (!varsWork) refit = apply;
  // An old TV may settle its window only after the page has started, without a resize event: fitted again a few times.
  const settle = [500, 1500, 4000].map((ms) => setTimeout(apply, ms));
  // Leaving a field may come with the keyboard closing and no resize at all: fit again then.
  // Only a field: every step of the remote is a focus leaving something, and fitting again lays the whole page out.
  const onBlur = (e: Event) => { const n = (e.target as HTMLElement | null)?.tagName; if (n === "INPUT" || n === "TEXTAREA") setTimeout(apply, 0); };
  win.addEventListener("resize", apply);
  win.document.addEventListener("focusout", onBlur);
  return () => {
    settle.forEach(clearTimeout);
    win.removeEventListener("resize", apply);
    win.document.removeEventListener("focusout", onBlur);
  };
}
