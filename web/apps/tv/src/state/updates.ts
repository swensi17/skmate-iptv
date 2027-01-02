/** What `version.json` next to the deployed app says. */
export interface Release { version: string; build: number; notes?: string }

/** More than any release ever said; the window scrolls them. */
export const NOTES_MAX = 20_000;

export interface Running { version: string; build: number }

/** The release in a file's text, or null when the text is not one (a host that answers every address with a page). */
export function parseRelease(text: string): Release | null {
  try {
    const o = JSON.parse(text) as Partial<Release>;
    if (typeof o.version !== "string" || !/^\d+(\.\d+){0,3}/.test(o.version) || typeof o.build !== "number" || !isFinite(o.build)) return null;
    return { version: o.version, build: o.build, notes: typeof o.notes === "string" ? o.notes.slice(0, NOTES_MAX) : undefined };
  } catch {
    return null;
  }
}

const parts = (v: string) => v.split(/[.+-]/).slice(0, 4).map((n) => parseInt(n, 10) || 0);

/** -1, 0 or 1: how version [a] stands to [b], number by number ("2.10" is later than "2.9"). */
export function compareVersions(a: string, b: string): number {
  const x = parts(a);
  const y = parts(b);
  for (let i = 0; i < 4; i++) {
    const d = (x[i] ?? 0) - (y[i] ?? 0);
    if (d !== 0) return d < 0 ? -1 : 1;
  }
  return 0;
}

/**
 * Only a higher version is offered. The same version rebuilt later is never put to the viewer ("2.9.5 is out, you have
 * 2.9.5", again and again, #3125): the TV package's shell still takes it quietly for the next start.
 */
export function isUpdate(remote: Release, running: Pick<Running, "version">): boolean {
  return compareVersions(remote.version, running.version) > 0;
}

/** Looks for a newer release. Null on any failure: no update check may ever break the app. */
export async function fetchRelease(url: string, open: typeof fetch = fetch, timeoutMs = 8000): Promise<Release | null> {
  const ctl = typeof AbortController === "function" ? new AbortController() : null;
  const timer = ctl ? setTimeout(() => ctl.abort(), timeoutMs) : undefined;
  try {
    const res = await open(url, { cache: "no-store", signal: ctl?.signal });
    return res.ok ? parseRelease(await res.text()) : null;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

const TRIED = "skmate.update.tried";
const INSTALLED_AT = "skmate.update.at";
/** After an install the page does not install again for this long, whatever the files say: a cache that keeps the old page must never make a reload loop. */
export const INSTALL_COOLDOWN_MS = 30 * 60_000;

/** True when this page installed a release a moment ago (kept in localStorage: a frame whose sessionStorage is blocked cannot be trusted to remember). */
export function installedRecently(now = Date.now(), store: Pick<Storage, "getItem"> = localStorage): boolean {
  try { const at = Number(store.getItem(INSTALLED_AT)); return at > 0 && now - at < INSTALL_COOLDOWN_MS; } catch { return false; }
}

/** The address of this app's own version file, with a changing query so no cache answers for it. */
export function releaseUrl(base: string, now = Date.now()): string {
  return new URL(`version.json?t=${now}`, base).toString();
}

/** What a failed install may not repeat: the build it already tried to load, kept for the session. */
export function alreadyTried(build: number, store: Pick<Storage, "getItem">): boolean {
  try { return store.getItem(TRIED) === String(build); } catch { return false; }
}

/**
 * Installs the release: drops the browser's cached copies of the app, remembers the build so a stubborn cache
 * cannot loop the reload, and loads the page again under a new address. The viewer's data is untouched: it lives in
 * localStorage under its own keys, and an old setting file simply gains the defaults of the new fields.
 */
export async function install(
  release: Release,
  env: { caches?: CacheStorage; workers?: ServiceWorkerContainer; session: Pick<Storage, "setItem">; go: (url: string) => void; here: string },
): Promise<void> {
  try { env.session.setItem(TRIED, String(release.build)); } catch { /* the loop guard is best effort */ }
  try { localStorage.setItem(INSTALLED_AT, String(Date.now())); } catch { /* storage blocked */ }
  try {
    if (env.caches) for (const k of await env.caches.keys()) await env.caches.delete(k);
  } catch { /* nothing cached */ }
  try {
    if (env.workers) for (const r of await env.workers.getRegistrations()) await r.unregister();
  } catch { /* no workers */ }
  const u = new URL(env.here);
  u.searchParams.set("v", String(release.build));
  env.go(u.toString());
}

/** How often to look again while the app is open (Android UpdatePrefs.Every: START = only at start, 6 h, a day); 0 = never again. */
export function updateEveryMs(every: "start" | "6h" | "day"): number {
  return every === "6h" ? 6 * 3_600_000 : every === "day" ? 24 * 3_600_000 : 0;
}

/** Android UpdatePrefs.mayInstallNow: an automatic install may go ahead any time, or only between 02:00 and 06:00. */
export function mayInstallNow(window: "any" | "night", now: Date = new Date()): boolean {
  if (window === "any") return true;
  const h = now.getHours();
  return h >= 2 && h < 6;
}
