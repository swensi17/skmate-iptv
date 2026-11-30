import { DUO } from "./duoIcons";

/** A two-tone mark (duoIcons.ts): the patch in the marks' colour, the outline in the row's text colour. Null: no such mark. */
export function DuoMark({ name, size }: { name: string; size: number }) {
  const g = DUO[name];
  if (!g) return null;
  return (
    <svg class="duo" viewBox={g.viewBox} width={size} height={size} fill="currentColor" aria-hidden="true">
      {g.paths.map(([accent, d, evenOdd, transform], i) => (
        <path key={i} d={d} class={accent ? "duo-patch" : undefined} fill={accent ? "#0086fc" : undefined}
          fill-rule={evenOdd ? "evenodd" : undefined} transform={transform || undefined} />
      ))}
    </svg>
  );
}
