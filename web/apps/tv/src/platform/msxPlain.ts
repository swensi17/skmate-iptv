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
/** A channel was refused on the secure page here once: from then on this browser opens the http one. */
const REFUSED = "skmate.plain";
type Page = Pick<Window, "location" | "localStorage" | "history"> & { top: unknown; self: unknown };

const fromMsx = (w: Page): boolean => /[?&]msx(=|&|$)/.test(w.location.search);

/** The http address of this page with the viewer's data, or null where it has none to go to. */
function httpAddress(w: Page): string | null {
  const l = w.location;
  if (l.protocol !== "https:" || !/^(www\.)?skmate\.uz$/.test(l.hostname)) return null;
  if (/[?&]plain=1/.test(l.search)) return null; // it was there and was sent back: no circle
  let carried = "";
  try {
    if (w.localStorage.getItem(PLAYLISTS)) carried = CARRY + encodeURIComponent(JSON.stringify(buildBackup(w.localStorage)));
  } catch { /* storage off */ }
  return `http://skmate.uz${l.pathname}?${fromMsx(w) ? "msx=1&" : ""}plain=1${carried.length > MOST ? "" : carried}`;
}

/** MSX on LG and Samsung keeps the page in a frame. A frame of a secure page may not show an http one: it would stay empty. */
function underSecure(w: Page): boolean {
  if (w.top === w.self) return false;
  const above = w.location.ancestorOrigins as DOMStringList | undefined;
  if (!above) return true; // not known: stay
  for (let i = 0; i < above.length; i++) if (/^https:/i.test(above[i] as string)) return true;
  return false;
}

/** At start: the http address to go to, or null where the page stays. */
export function plainAddress(w: Page): string | null {
  if (underSecure(w)) return null;
  if (!fromMsx(w)) {
    try {
      if (w.localStorage.getItem(REFUSED) !== "1") return null;
      // Sent back here by a browser that opens only https: it is not asked again.
      if (w.location.protocol === "https:" && /[?&]plain=1/.test(w.location.search)) { w.localStorage.setItem(REFUSED, "0"); return null; }
    } catch { return null; }
  }
  return httpAddress(w);
}

/**
 * A channel the secure page refused: a browser goes to the http page; from a frame of a secure MSX the whole window goes to the http address (the viewer
 * has pressed a key by now, so the browser lets it). False where it does not; the error screen says why then.
 */
export function leaveSecure(w: Page): boolean {
  if (!fromMsx(w)) {
    // An ordinary browser: the page itself goes, once.
    if (w.top !== w.self) return false;
    const plain = httpAddress(w);
    try {
      if (!plain || w.localStorage.getItem(REFUSED) === "0") return false;
      w.localStorage.setItem(REFUSED, "1");
      w.location.href = plain;
      return true;
    } catch { return false; }
  }
  if (!underSecure(w)) return false;
  const to = httpAddress(w);
  if (!to) return false;
  try { (w.top as Window).location.href = to; return true; } catch { return false; }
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
