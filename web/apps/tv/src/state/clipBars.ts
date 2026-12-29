/** Frames YouTube itself cut out of a clip: 480×360, the 16:9 picture in the middle. */
const FRAMES = ["hq1", "hq2", "hq3"];
const W = 480, H = 360, TOP = 45, WAIT_MS = 4_000;
/** Darker than this over the whole line is a band, not a picture. */
const DARK = 34;
/** The widest film there is (2.76:1) in a 16:9 clip. */
const MOST = 1.56;

/** The share of the 16:9 picture that is black on each side: [x] left and right, [y] above and below. Null: all black. */
export function bandsOf(px: ArrayLike<number>): { x: number; y: number } | null {
  const lit = (x: number, y: number) => { const i = (y * W + x) * 4; return Math.max(px[i] ?? 0, px[i + 1] ?? 0, px[i + 2] ?? 0) > DARK; };
  const row = (y: number) => { let n = 0; for (let x = 0; x < W; x += 4) if (lit(x, y) && ++n > 3) return true; return false; };
  const col = (x: number) => { let n = 0; for (let y = TOP; y < H - TOP; y += 4) if (lit(x, y) && ++n > 3) return true; return false; };
  const tall = H - 2 * TOP;
  let top = 0, bottom = 0, left = 0, right = 0;
  while (top < tall && !row(TOP + top)) top++;
  if (top === tall) return null;
  while (!row(H - TOP - 1 - bottom)) bottom++;
  while (left < W && !col(left)) left++;
  while (right < W && !col(W - 1 - right)) right++;
  return { x: Math.min(left, right) / W, y: Math.min(top, bottom) / tall };
}

/** How much a clip grows for its black bands to go past the edges: the brightest frame decides, a dark scene is no band. */
export function growOf(bands: ReadonlyArray<{ x: number; y: number } | null>): number {
  const seen = bands.filter((b): b is { x: number; y: number } => b !== null);
  if (seen.length === 0) return 1;
  const x = Math.min(...seen.map((b) => b.x)), y = Math.min(...seen.map((b) => b.y));
  const k = Math.max(1 / (1 - 2 * Math.min(x, 0.4)), 1 / (1 - 2 * Math.min(y, 0.4)));
  // A pixel or two more: the edge of a band is soft.
  return k < 1.01 ? 1 : Math.min(MOST, k * 1.015);
}

const known = new Map<string, number>();

/** How much the clip [key] is to grow (1: it has no bands, or its frames did not come). */
export async function clipGrow(key: string): Promise<number> {
  const kept = known.get(key);
  if (kept) return kept;
  const frame = (name: string) => new Promise<{ x: number; y: number } | null>((done) => {
    const img = new Image();
    const late = setTimeout(() => { img.onload = img.onerror = null; done(null); }, WAIT_MS);
    img.crossOrigin = "anonymous";
    img.onerror = () => { clearTimeout(late); done(null); };
    img.onload = () => {
      clearTimeout(late);
      try {
        const c = document.createElement("canvas");
        c.width = W; c.height = H;
        const g = c.getContext("2d", { willReadFrequently: true }) as CanvasRenderingContext2D;
        g.drawImage(img, 0, 0, W, H);
        done(bandsOf(g.getImageData(0, 0, W, H).data));
      } catch { done(null); }
    };
    img.src = `https://i.ytimg.com/vi/${key}/${name}.jpg`;
  });
  const bands = await Promise.all(FRAMES.map(frame));
  const grow = growOf(bands);
  if (bands.some((b) => b !== null)) known.set(key, grow);
  return grow;
}
