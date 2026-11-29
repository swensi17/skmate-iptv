import "./festive.css";

/**
 * The New Year look on the channels screen (25 November – 14 January, Settings › Внешний вид › Новогоднее оформление):
 * real six-armed snowflakes falling, turning slowly. Only transform moves (no blur, no shadow), so a TV box keeps up;
 * the oldest TVs and "animations off" show nothing.
 */

/** Whether [d] falls in the season: from 25 November to 14 January. */
export function festiveSeason(d: Date = new Date()): boolean {
  const m = d.getMonth(), day = d.getDate();
  return (m === 10 && day >= 25) || m === 11 || (m === 0 && day <= 14);
}

const FLAKES = 22;

/** A small fixed pseudo-random sequence: the same flakes every time, no Math.random flicker between renders. */
function seq(i: number, k: number): number {
  const x = Math.sin(i * 12.9898 + k * 78.233) * 43758.5453;
  return x - Math.floor(x);
}

/** One arm of the crystal: a stem with two pairs of branches and a small tip; six of them turned 60° apart. */
const ARM = "M0 0V-44M0-16l-9-8M0-16l9-8M0-30l-7-6M0-30l7-6M0-44l-3-3M0-44l3-3";

/** The crystal as a picture, drawn once by the browser and then only moved: [color] white, or blue on the light theme. */
function flakeUrl(color: string): string {
  const arms = [0, 60, 120, 180, 240, 300].map((a) => `<path d='${ARM}' transform='rotate(${a})'/>`).join("");
  const svg = `<svg xmlns='http://www.w3.org/2000/svg' viewBox='-50 -50 100 100'><g fill='none' stroke='${color}' stroke-width='5' ` +
    `stroke-linecap='round' stroke-linejoin='round'>${arms}</g><circle r='6' fill='${color}'/></svg>`;
  return `url("data:image/svg+xml,${encodeURIComponent(svg)}")`;
}
const FLAKE_DARK = flakeUrl("#ffffff");
const FLAKE_LIGHT = flakeUrl("#8fb3d6");

/**
 * Each flake is one small picture with one animation (falls, sways and turns in the same transform), so the TV only
 * moves ready layers: nothing is redrawn while it snows.
 */
export function Festive(p: { snow: boolean }) {
  if (!p.snow) return null;
  const light = typeof document !== "undefined" && document.documentElement.getAttribute("data-theme") === "light";
  const img = light ? FLAKE_LIGHT : FLAKE_DARK;
  return (
    <div class="festive" aria-hidden="true">
      {Array.from({ length: FLAKES }, (_, i) => {
        const size = Math.round(14 + seq(i, 1) * 20);
        return (
          <i key={i} class={`festive-fall${seq(i, 8) < 0.5 ? " ccw" : ""}`} style={{
            left: `${(seq(i, 2) * 100).toFixed(2)}%`,
            width: `${size}px`, height: `${size}px`, backgroundImage: img,
            opacity: (0.45 + seq(i, 3) * 0.45).toFixed(2),
            animationDuration: `${(11 + seq(i, 4) * 10).toFixed(1)}s`,
            animationDelay: `${(-seq(i, 6) * 21).toFixed(1)}s`,
          }} />
        );
      })}
    </div>
  );
}
