import qrcode from "qrcode-generator";

/**
 * A QR code as one SVG: the address of a link, for a phone to open it (a TV has no browser). With [logo] the brand
 * mark sits in the middle on a dark rounded tile with a white edge: the code is then made at the highest correction
 * (H, a third of it may be lost) and the modules under the tile are left out whole, so the tile covers well under a
 * tenth of the code and every phone still reads it at once.
 */
export function Qr({ text, size = 360, logo }: { text: string; size?: number; logo?: string }) {
  const qr = qrcode(0, logo ? "H" : "M");
  qr.addData(text);
  qr.make();
  const n = qr.getModuleCount();
  // The cleared square: about a quarter of the side, odd so it is centred on a module, never past the finder marks.
  let hole = logo ? Math.round(n * 0.26) : 0;
  if (hole % 2 !== n % 2) hole += 1;
  const from = (n - hole) / 2;
  const inHole = (r: number, c: number) => hole > 0 && r >= from && r < from + hole && c >= from && c < from + hole;
  let d = "";
  for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) if (qr.isDark(r, c) && !inHole(r, c)) d += `M${c} ${r}h1v1h-1z`;
  const tile = hole - 1; // half a module of white all round
  return (
    <svg viewBox={`-2 -2 ${n + 4} ${n + 4}`} width={size} height={size} role="img" aria-label={text} shape-rendering="crispEdges">
      <rect x="-2" y="-2" width={n + 4} height={n + 4} fill="#fff" />
      <path d={d} fill="#000" />
      {logo ? (
        <g shape-rendering="geometricPrecision">
          <rect x={from + 0.5} y={from + 0.5} width={tile} height={tile} rx={tile * 0.24} fill="#16181D" />
          {/* xlink:href too: an old TV engine (Chromium 38, webOS 3) knows only that one. */}
          <image href={logo} xlinkHref={logo} x={from + 0.5 + tile * 0.16} y={from + 0.5 + tile * 0.16} width={tile * 0.68} height={tile * 0.68} preserveAspectRatio="xMidYMid meet" />
        </g>
      ) : null}
    </svg>
  );
}
