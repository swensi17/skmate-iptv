import type { ComponentChildren } from "preact";
import qrcode from "qrcode-generator";

/**
 * A QR code as one SVG: the address of a link, for a phone to open it (a TV has no browser). With [logo] the brand
 * mark sits alone in the middle: the code is made at the highest correction (H, a third of it may be lost) and the
 * modules in a square with softly rounded corners there are left out whole (nothing is drawn over the code, so no
 * cut module shows at its edge); the space is well under a tenth of the code and every phone still reads it at once.
 */
export function Qr({ text, size = 360, logo, fallback }: { text: string; size?: number; logo?: string; /** Shown where the code cannot be drawn. */ fallback?: ComponentChildren }) {
  let qr: ReturnType<typeof qrcode>;
  try {
    qr = qrcode(0, logo ? "H" : "M");
    qr.addData(text);
    qr.make();
  } catch {
    return <>{fallback ?? null}</>; // the window around it (and the digits) must still show
  }
  const n = qr.getModuleCount();
  // The cleared middle: odd in modules so it is centred on one, its corners rounded by a third of its half.
  let side = logo ? Math.round(n * 0.26) : 0;
  if (side > 0 && side % 2 !== n % 2) side += 1;
  const c = n / 2;
  const half = side / 2;
  const round = half * 0.66;
  const cleared = (x: number, y: number) => {
    if (side === 0) return false;
    const dx = Math.max(Math.abs(x + 0.5 - c) - (half - round), 0);
    const dy = Math.max(Math.abs(y + 0.5 - c) - (half - round), 0);
    return Math.abs(x + 0.5 - c) < half && Math.abs(y + 0.5 - c) < half && dx * dx + dy * dy < round * round;
  };
  let d = "";
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (qr.isDark(y, x) && !cleared(x, y)) d += `M${x} ${y}h1v1h-1z`;
  const mark = side * 0.78;
  return (
    <svg viewBox={`-2 -2 ${n + 4} ${n + 4}`} width={size} height={size} role="img" aria-label={text} shape-rendering="crispEdges">
      <rect x="-2" y="-2" width={n + 4} height={n + 4} fill="#fff" />
      <path d={d} fill="#000" />
      {logo ? (
        // xlink:href too: an old TV engine (Chromium 38, webOS 3) knows only that one.
        <image href={logo} xlinkHref={logo} x={c - mark / 2} y={c - mark / 2} width={mark} height={mark} preserveAspectRatio="xMidYMid meet" />
      ) : null}
    </svg>
  );
}
