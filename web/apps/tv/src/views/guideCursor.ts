/**
 * Where the cursor of the day-by-day programme is. The list under it is a window that moves with the day and fills in
 * from the stored guide a moment later: earlier programmes come in above, so a row's number means another programme
 * then (#4337: past midnight the cursor jumped from 23:25 to 03:05 of that day). The cursor keeps to the programme.
 */
export interface GuideCursor {
  /** The row, for a list whose programme is not known yet. */
  i: number;
  /** The start of the programme the cursor is on. */
  start: number | null;
}

/** The row of [cur] in a list whose rows start at [starts] (in time order). */
export function cursorRow(starts: readonly number[], cur: GuideCursor): number {
  const last = Math.max(0, starts.length - 1);
  if (cur.start === null) return Math.min(Math.max(0, cur.i), last);
  // The same programme; gone from the list (a new guide with other times), the one on at that moment.
  let row = 0;
  for (let i = 0; i < starts.length && (starts[i] as number) <= cur.start; i++) row = i;
  return row;
}
