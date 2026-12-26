/**
 * Where "Move" carries a channel: within the favourites or the category on screen; from a list with no order of its own
 * (All channels, Recently watched, Catch-up, a search) within the channel's own category. There the menu said nothing
 * about moving, and viewers did not find it (#5211). Null: nothing to move among.
 */
export function moveIn(shown: string, group: string, searching: boolean, sizeOf: (key: string) => number): string | null {
  const own = !searching && (shown === "~fav" || (shown !== "" && shown.charAt(0) !== "~"));
  const key = own ? shown : group;
  return key !== "" && sizeOf(key) > 1 ? key : null;
}
