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
const BULBS = 26;
const COLORS = ["#ff5a5f", "#ffd166", "#06d6a0", "#4cc9f0", "#f72585"];

/** A small fixed pseudo-random sequence: the same flakes every time, no Math.random flicker between renders. */
function seq(i: number, k: number): number {
  const x = Math.sin(i * 12.9898 + k * 78.233) * 43758.5453;
  return x - Math.floor(x);
}

export function Festive(p: { snow: boolean }) {
  return (
    <div class="festive" aria-hidden="true">
      <div class="festive-lights">
        <svg class="festive-wire" viewBox="0 0 100 10" preserveAspectRatio="none"><path d="M0 2 Q 5 8 10 2 T 20 2 T 30 2 T 40 2 T 50 2 T 60 2 T 70 2 T 80 2 T 90 2 T 100 2" /></svg>
        {Array.from({ length: BULBS }, (_, i) => (
          <i key={i} class="festive-bulb" style={{
            left: `${((i + 0.5) / BULBS) * 100}%`,
            top: `${i % 2 === 0 ? 10 : 4}px`,
            background: COLORS[i % COLORS.length],
            animationDelay: `${-(i % 5) * 0.37}s`,
          }} />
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
