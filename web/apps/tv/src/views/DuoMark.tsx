import { DUO } from "./duoIcons";

/** One of the new marks (duoIcons.ts), in the row's text colour. Null: no such mark. */
export function DuoMark({ name, size }: { name: string; size: number }) {
  const g = DUO[name];
  if (!g) return null;
  return (
    <svg class="duo" viewBox={g.viewBox} width={size} height={size} fill="currentColor" aria-hidden="true">
      {g.paths.map(([d, evenOdd, transform], i) => (
        <path key={i} d={d} fill-rule={evenOdd ? "evenodd" : undefined} transform={transform || undefined} />
      ))}
    </svg>
  );
}
