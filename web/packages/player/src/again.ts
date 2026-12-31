/** Between the two attempts: a line that dropped for a moment is back by then. */
const AGAIN_MS = 1_200;

declare const System: object | undefined;
interface SystemLoad { er?: unknown; e?: unknown; L?: unknown }

/**
 * SystemJS keeps a script that failed to load and answers with the same failure for ever: such entries are taken out, so
 * the next import fetches anew. Its light build has no delete(); the registry is the one object the loader holds itself.
 * A screen whose part failed is marked by an empty execute and a link that never ended.
 */
export function forgetFailed(system: object | undefined = typeof System === "undefined" ? undefined : System): number {
  if (!system) return 0;
  const own = system as Record<PropertyKey, unknown>;
  const keys: PropertyKey[] = [...Object.getOwnPropertyNames(system), ...(Object.getOwnPropertySymbols ? Object.getOwnPropertySymbols(system) : [])];
  let gone = 0;
  keys.forEach((k) => {
    const all = own[k];
    if (!all || typeof all !== "object") return;
    const loads = all as Record<string, SystemLoad | undefined>;
    Object.keys(loads).forEach((id) => {
      const l = loads[id];
      if (l && typeof l === "object" && "n" in l && (l.er || (l.e === null && l.L))) { delete loads[id]; gone++; }
    });
  });
  return gone;
}

/** The stylesheets that did not come: their importer asks for each only once, and the screen would open bare. */
const lost = new Set<HTMLLinkElement>();
if (typeof document !== "undefined" && document.addEventListener) document.addEventListener("error", (e) => {
  const l = e.target as HTMLLinkElement | null;
  if (l && l.tagName === "LINK" && l.rel === "stylesheet") lost.add(l);
}, true);

/** They are linked anew, each in its place; one that fails again is a failure. */
function relinkStyles(): Promise<unknown> {
  const links: HTMLLinkElement[] = [];
  lost.forEach((l) => links.push(l));
  lost.clear();
  return Promise.all(links.filter((l) => l.parentNode).map((l) => new Promise<void>((done, fail) => {
    const again = l.cloneNode() as HTMLLinkElement;
    again.addEventListener("load", () => done());
    again.addEventListener("error", () => fail(new Error(`stylesheet not loaded: ${l.href}`)));
    l.parentNode?.replaceChild(again, l);
  })));
}

/** A part of the app fetched when it is wanted: one more attempt after a failure, then the failure is the caller's to show. */
export async function loadTwice<T>(load: () => Promise<T>, wait = AGAIN_MS): Promise<T> {
  // What failed ahead of time (a preload) is cleared first, so that both attempts here are real ones.
  forgetFailed();
  try {
    await relinkStyles();
    return await load();
  } catch {
    await new Promise<void>((r) => setTimeout(r, wait));
    forgetFailed();
    await relinkStyles();
    return load();
  }
}
