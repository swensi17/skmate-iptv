import "./festive.css";

/**
 * The New Year look on the channels screen (25 November – 14 January, Settings › Внешний вид › Новогоднее оформление):
 * a light snowfall and a string of lights along the top. Only transform and opacity move, the flakes are plain dots
 * (no blur, no shadow), so a TV box keeps up; the oldest TVs and "animations off" get the lights without the snow.
 */

/** Whether [d] falls in the season: from 25 November to 14 January. */
export function festiveSeason(d: Date = new Date()): boolean {
  const m = d.getMonth(), day = d.getDate();
  return (m === 10 && day >= 25) || m === 11 || (m === 0 && day <= 14);
}

const FLAKES = 28;
const SWAGS = 16;
const COLORS = ["#ff4d5a", "#ffc93c", "#2ee59d", "#46b3ff", "#ff6bd6"];

/** A small fixed pseudo-random sequence: the same flakes every time, no Math.random flicker between renders. */
function seq(i: number, k: number): number {
  const x = Math.sin(i * 12.9898 + k * 78.233) * 43758.5453;
  return x - Math.floor(x);
}

export function Festive(p: { snow: boolean }) {
  return (
    <div class="festive" aria-hidden="true">
      {/* The wire sags between hooks; a bulb hangs from the lowest point of each sag. */}
      <div class="festive-lights">
        {Array.from({ length: SWAGS }, (_, i) => (
          <span key={i} class="festive-swag">
            <i class="festive-bulb" style={{ color: COLORS[i % COLORS.length], animationDelay: `${-(i % 4) * 0.45}s` }} />
          </span>
        ))}
      </div>
      {p.snow ? (
        <div class="festive-snow">
          {Array.from({ length: FLAKES }, (_, i) => {
            const size = 3 + Math.round(seq(i, 1) * 4);
            return (
              <i key={i} class="festive-flake" style={{
                left: `${(seq(i, 2) * 100).toFixed(2)}%`,
                animationDuration: `${(9 + seq(i, 4) * 9).toFixed(1)}s`,
                animationDelay: `${(-seq(i, 6) * 18).toFixed(1)}s`,
              }}>
                <b style={{
                  width: `${size}px`, height: `${size}px`, opacity: (0.35 + seq(i, 3) * 0.45).toFixed(2),
                  animationDuration: `${(3 + seq(i, 5) * 3).toFixed(1)}s`, animationDelay: `${(-seq(i, 7) * 6).toFixed(1)}s`,
                }} />
              </i>
            );
          })}
        </div>
      ) : null}
    </div>
  );
}
