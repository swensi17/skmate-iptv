import qrcode from "qrcode-generator";

/**
 * A QR code as one SVG: the address of a link, for a phone to open it (a TV has no browser). With [logo] the brand
 * mark sits alone in the middle, in a round white space: the code is then made at the highest correction (H, a third
 * of it may be lost) and the circle covers well under a tenth of it, so every phone still reads it at once.
 */
export function Qr({ text, size = 360, logo }: { text: string; size?: number; logo?: string }) {
  const qr = qrcode(0, logo ? "H" : "M");
  qr.addData(text);
  qr.make();
  const n = qr.getModuleCount();
  // The cleared middle: a circle about a quarter of the side across, on the code's own white (the modules under it are
  // covered, its edge is round, not a staircase of squares). Under a tenth of the code: H correction reads past it.
  const r = logo ? n * 0.14 : 0;
  const c = n / 2;
  let d = "";
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (qr.isDark(y, x)) d += `M${x} ${y}h1v1h-1z`;
  return (
    <svg viewBox={`-2 -2 ${n + 4} ${n + 4}`} width={size} height={size} role="img" aria-label={text} shape-rendering="crispEdges">
      <rect x="-2" y="-2" width={n + 4} height={n + 4} fill="#fff" />
      <path d={d} fill="#000" />
      {logo ? (
        <g shape-rendering="geometricPrecision">
          <circle cx={c} cy={c} r={r} fill="#fff" />
          {/* xlink:href too: an old TV engine (Chromium 38, webOS 3) knows only that one. */}
          <image href={logo} xlinkHref={logo} x={c - r * 0.78} y={c - r * 0.78} width={r * 1.56} height={r * 1.56} preserveAspectRatio="xMidYMid meet" />
        </g>
      ) : null}
    </svg>
  );
}
