import type { Shape } from "./settingsIcons";

/** The shapes of one mark (settingsIcons.ts) inside a 24 × 24 svg, in the current text colour. */
export function MarkShapes({ shapes }: { shapes: Shape[] }) {
  return (
    <>
      {shapes.map((s, i) => {
        const look = {
          fill: s.full ? "currentColor" : "none", stroke: s.line ? "currentColor" : undefined, "stroke-width": s.line,
          "stroke-linecap": s.line ? "round" as const : undefined, "stroke-linejoin": s.line ? "round" as const : undefined,
          opacity: s.opacity, "fill-rule": s.evenOdd ? "evenodd" as const : undefined,
        };
        return s.d ? <path key={i} d={s.d} {...look} /> : <circle key={i} cx={s.cx} cy={s.cy} r={s.r} {...look} />;
      })}
    </>
  );
}
