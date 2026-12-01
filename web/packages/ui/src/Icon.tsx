import { ICONS, type IconName } from "./icons";

/** One shape of a mark on a 24 grid: an outline [line] wide, or filled when [full] (Solar, settingsIcons.ts). */
export interface MarkShape { d?: string; cx?: number; cy?: number; r?: number; line?: number; full?: number; opacity?: number; evenOdd?: number }

/**
 * Where the marks come from: the app gives its Solar set once at start (the same file the Android app's marks are
 * generated from), so every icon, the side menu's and the screens', is drawn alike on both. A name without a mark
 * there keeps its older glyph.
 */
let marksOf: ((name: string) => MarkShape[] | undefined) | null = null;
export function setIconMarks(fn: (name: string) => MarkShape[] | undefined): void {
  marksOf = fn;
}

/** A Solar mark, [size] px square, in the current text colour; [solid] fills its outlines (a chosen heart, pause). */
export function Mark({ shapes, size, solid }: { shapes: MarkShape[]; size: number; solid?: boolean }) {
  return (
    <svg class="st-icon" viewBox="0 0 24 24" width={size} height={size} aria-hidden="true">
      {shapes.map((s, i) => {
        const fill = s.full || solid;
        const look = {
          fill: fill ? "currentColor" : "none", stroke: s.line && !fill ? "currentColor" : undefined, "stroke-width": fill ? undefined : s.line,
          "stroke-linecap": s.line ? "round" as const : undefined, "stroke-linejoin": s.line ? "round" as const : undefined,
          opacity: s.opacity, "fill-rule": s.evenOdd ? "evenodd" as const : undefined,
        };
        return s.d ? <path key={i} d={s.d} {...look} /> : <circle key={i} cx={s.cx} cy={s.cy} r={s.r} {...look} />;
      })}
    </svg>
  );
}

export function Icon({ name, size = 40 }: { name: IconName; size?: number }) {
  const shapes = marksOf?.(name);
  if (shapes) return <Mark shapes={shapes} size={size} />;
  return (
    <svg viewBox="0 0 256 256" width={size} height={size} fill="currentColor" aria-hidden="true">
      <path d={ICONS[name]} />
    </svg>
  );
}
