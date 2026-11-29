import type { ZoomMode } from "@skmate/player";

/**
 * The look of a format when the picture is one box of the page, with a list under it (the portrait player): a scale above 1 would
 * spill over the list, so "crop" becomes `object-fit: cover` (cut by the box itself) and every other scale is held at 1 or less
 * (a picture smaller than the box, never a bigger one).
 */
export function boxedLook(look: { objectFit: "contain" | "fill"; transform?: string }, mode: ZoomMode): { objectFit: "contain" | "fill" | "cover"; transform?: string } {
  if (mode === "crop") return { objectFit: "cover" };
  const m = look.transform ? /^scale\(\s*([\d.]+)\s*,\s*([\d.]+)\s*\)$/.exec(look.transform) : null;
  if (!m) return look;
  const sx = Math.min(1, Number(m[1])), sy = Math.min(1, Number(m[2]));
  return sx === 1 && sy === 1 ? { objectFit: look.objectFit } : { objectFit: look.objectFit, transform: `scale(${sx}, ${sy})` };
}
