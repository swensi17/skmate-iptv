/** The rows to make when the page stands at [at]: those in the window and some on both sides, moved four at a time. */
export function seenRows(at: number, high: number, row: number, all: number): { from: number; to: number; all: number } {
  const step = 4, spare = Math.max(3, Math.ceil(high / row) + 1);
  const first = Math.min(Math.max(0, Math.floor(at / row)), Math.max(0, all - 1));
  const from = Math.max(0, Math.floor((first - spare) / step) * step);
  const to = Math.min(all, Math.ceil((first + Math.ceil(high / row) + spare) / step) * step);
  return { from, to, all };
}
