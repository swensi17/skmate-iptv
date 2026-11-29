/** A compact window at least 900 CSS px wide and wider than tall: Settings shows the sections on the left and the open page on the right. */
export function isTwoPane(compact: boolean, w: number, h: number): boolean {
  return compact && w >= 900 && w > h;
}
