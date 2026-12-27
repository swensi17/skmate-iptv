/**
 * Media Station X opened with the lock beside its address (or an engine that turns http links into https) shows the
 * site over https, where a browser refuses every channel with a plain http address, and most providers have only
 * those. The page goes to its own http address then, once, and takes what the viewer set up with it: the two
 * addresses do not share their storage.
 */
import { buildBackup, parseBackup, restoreBackup } from "../state/backup";

const PLAYLISTS = "skmate.playlists.v1";
const CARRY = "#sk=";
/** An address longer than this may be cut by an old engine: the page goes without its data then, and keeps both. */
const MOST = 200_000;
type Page = Pick<Window, "location" | "localStorage" | "history"> & { top: unknown; self: unknown };

/** The http address to go to, or null where the page stays. */
export function plainAddress(w: Page): string | null {
  const l = w.location;
  if (l.protocol !== "https:" || !/^(www\.)?skmate\.uz$/.test(l.hostname) || !/[?&]msx(=|&|$)/.test(l.search)) return null;
  if (w.top !== w.self) return null; // a page in a frame of a secure one: the browser would leave it empty
  if (/[?&]plain=1/.test(l.search)) return null; // it was there and was sent back: no circle
  let carried = "";
  try {
    if (w.localStorage.getItem(PLAYLISTS)) carried = CARRY + encodeURIComponent(JSON.stringify(buildBackup(w.localStorage)));
  } catch { /* storage off */ }
  return `http://skmate.uz${l.pathname}?msx=1&plain=1${carried.length > MOST ? "" : carried}`;
}

/** On the http side: what came along is taken where nothing is set up yet, so a link can never replace a viewer's own. */
export function takeCarried(w: Page): boolean {
  const l = w.location;
  if (l.hash.slice(0, CARRY.length) !== CARRY) return false;
  const text = l.hash.slice(CARRY.length);
  try { w.history.replaceState(null, "", l.pathname + l.search); } catch { /* the address stays */ }
  try {
    if (w.localStorage.getItem(PLAYLISTS)) return false;
    const b = parseBackup(decodeURIComponent(text));
    return b !== null && restoreBackup(b, w.localStorage) > 0;
  } catch { return false; }
}
