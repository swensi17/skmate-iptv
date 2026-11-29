/** The player's keys are filled glyphs (Android TvBoxTransport), not the outlines of the menus. */
const SOLID: Record<string, [string, string]> = {
  prev: ["0 0 256 256", "M48,40h24v176H48ZM208,40L80,128l128,88Z"],
  back: ["0 0 256 256", "M24,128l96-72v144ZM120,128l96-72v144Z"],
  play: ["0 0 256 256", "M76,40L220,128L76,216Z"],
  pause: ["0 0 256 256", "M56,40h48v176H56ZM152,40h48v176h-48Z"],
  fwd: ["0 0 256 256", "M232,128l-96-72v144ZM136,128L40,56v144Z"],
  next: ["0 0 256 256", "M184,40h24v176h-24ZM48,40l128,88L48,216Z"],
  restart: ["0 0 24 24", "M12 5V1L7 6l5 5V7c3.3 0 6 2.7 6 6s-2.7 6-6 6-6-2.7-6-6H4c0 4.4 3.6 8 8 8s8-3.6 8-8-3.6-8-8-8z"],
};
export function TransportIcon({ name }: { name: keyof typeof SOLID | string }) {
  const [box, d] = SOLID[name] as [string, string];
  return <svg viewBox={box} width={28} height={28} fill="currentColor" aria-hidden="true"><path d={d} /></svg>;
}
