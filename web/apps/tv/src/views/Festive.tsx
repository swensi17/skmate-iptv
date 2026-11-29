import "./festive.css";

/**
 * The New Year look on the channels screen (25 November – 14 January, Settings › Внешний вид › Новогоднее оформление):
 * a frosted edge with icicles along the top and real six-armed snowflakes falling, turning slowly. Only transform moves
 * (no blur, no shadow), so a TV box keeps up; the oldest TVs and "animations off" get the icicles without the snow.
 */

/** Whether [d] falls in the season: from 25 November to 14 January. */
export function festiveSeason(d: Date = new Date()): boolean {
  const m = d.getMonth(), day = d.getDate();
  return (m === 10 && day >= 25) || m === 11 || (m === 0 && day <= 14);
}

const FLAKES = 22;
const ICICLES = 34;

/** A small fixed pseudo-random sequence: the same flakes every time, no Math.random flicker between renders. */
function seq(i: number, k: number): number {
  const x = Math.sin(i * 12.9898 + k * 78.233) * 43758.5453;
  return x - Math.floor(x);
}

/** One arm of the crystal: a stem with two pairs of branches and a small tip; six of them turned 60° apart. */
const ARM = "M0 0V-44M0-16l-9-8M0-16l9-8M0-30l-7-6M0-30l7-6M0-44l-3-3M0-44l3-3";

export function Festive(p: { snow: boolean }) {
  return (
    <div class="festive" aria-hidden="true">
      {/* The crystal drawn once; every flake shows it through <use>. */}
      <svg class="festive-defs" width="0" height="0">
        <defs>
          <symbol id="festive-flake" viewBox="-50 -50 100 100">
            <g fill="none" stroke="currentColor" stroke-width="5" stroke-linecap="round" stroke-linejoin="round">
              {[0, 60, 120, 180, 240, 300].map((a) => <path key={a} d={ARM} transform={`rotate(${a})`} />)}
            </g>
            <circle r="6" fill="currentColor" />
          </symbol>
        </defs>
      </svg>
      {/* The frosted top edge and the icicles hanging from it. */}
      <div class="festive-frost">
        {Array.from({ length: ICICLES }, (_, i) => (
          <i key={i} class="festive-icicle" style={{
            left: `${((i + 0.3 + seq(i, 8) * 0.4) / ICICLES) * 100}%`,
            borderTopWidth: `${Math.round(10 + seq(i, 9) * (i % 3 === 0 ? 34 : 18))}px`,
          }} />
        ))}
      </div>
      {p.snow ? (
        <div class="festive-snow">
          {Array.from({ length: FLAKES }, (_, i) => {
            const size = Math.round(14 + seq(i, 1) * 20);
            return (
              <i key={i} class="festive-fall" style={{
                left: `${(seq(i, 2) * 100).toFixed(2)}%`,
                animationDuration: `${(11 + seq(i, 4) * 10).toFixed(1)}s`,
                animationDelay: `${(-seq(i, 6) * 21).toFixed(1)}s`,
              }}>
                <svg class="festive-flake" width={size} height={size} style={{
                  opacity: (0.45 + seq(i, 3) * 0.45).toFixed(2),
                  animationDuration: `${(5 + seq(i, 5) * 5).toFixed(1)}s`, animationDelay: `${(-seq(i, 7) * 10).toFixed(1)}s`,
                }}><use href="#festive-flake" xlinkHref="#festive-flake" /></svg>
              </i>
            );
          })}
        </div>
      ) : null}
    </div>
  );
}
