/**
 * The picture's place on the page has just changed (another screen took it, the channel panel docked it or let it go).
 * Who follows it asks nothing meanwhile: the TV's own player looked every 400 ms and the page's hole every 500, and for
 * that long a small picture stood on black, or a large one behind a small hole (#5696).
 */
let followers: Array<() => void> = [];
export function onPictureMoved(fn: () => void): () => void {
  followers.push(fn);
  return () => { followers = followers.filter((f) => f !== fn); };
}
export function pictureMoved(): void { followers.slice().forEach((f) => f()); }

/** Once the page as it is now has been drawn; at once where there is no page. */
export function afterPaint(fn: () => void): void {
  if (typeof requestAnimationFrame !== "function") { fn(); return; }
  requestAnimationFrame(() => requestAnimationFrame(() => fn()));
}
