import type { Release } from "./updates";

/*
 * Updates of the TV package, as the app sees them. The package's shell (platform/shell/shell.js) keeps the newest signed
 * build in IndexedDB and starts it: it looks for one 8 s after a start and the build it fetched runs only from the next
 * start on, all without a word. So "Check for updates" said "the latest" whatever the site had (webOS 4.10: it updated
 * only from Homebrew Channel). Here the app reads the same update.json the shell does, says what is there, and for
 * "Update now" lets the shell do the work: a reload makes it fetch the build; the app waits for it to be kept and
 * reloads once more into it.
 */

/** The shell's own addresses, in its order (shell.js SOURCES): plain HTTP for the TVs without Let's Encrypt's roots. */
export function shellSources(old: boolean): string[] {
  return old
    ? ["http://skmate.uz/update-old.json", "https://skmate.uz/update-old.json", "https://swensi17.github.io/skmate-tv/update-old.json"]
    : ["https://skmate.uz/update.json", "https://swensi17.github.io/skmate-tv/update.json", "http://skmate.uz/update.json"];
}

/** The shell's record of the builds it keeps (shell.js STATE). */
export const shellStateKey = (old: boolean): string => (old ? "skmate.ota.old.v1" : "skmate.ota.v1");

/** The release a signed update.json offers to this line, or null. The signature is the shell's to check: here it only says what there is. */
export function parseShellManifest(text: string, old: boolean): Release | null {
  try {
    const signed = JSON.parse(text) as { payload?: unknown };
    if (typeof signed.payload !== "string") return null;
    const m = JSON.parse(signed.payload) as { version?: unknown; build?: unknown; line?: unknown };
    if (typeof m.version !== "string" || typeof m.build !== "number" || !isFinite(m.build)) return null;
    if ((m.line === "old") !== old) return null;
    return { version: m.version, build: m.build };
  } catch {
    return null;
  }
}

/** The build the shell has fetched and will start next time (its candidate, else the one in use), or 0. */
export function shellKept(store: Pick<Storage, "getItem"> | null, old: boolean): number {
  try {
    const s = JSON.parse(store?.getItem(shellStateKey(old)) ?? "null") as { candidate?: { build?: number } | null; current?: { build?: number } | null } | null;
    return Math.max(s?.candidate?.build ?? 0, s?.current?.build ?? 0);
  } catch {
    return 0;
  }
}

/** The newest release on the shell's sites, each in turn; null when none answers. */
export async function fetchShellRelease(old: boolean, open: typeof fetch = fetch, timeoutMs = 8000): Promise<Release | null> {
  for (const url of shellSources(old)) {
    const ctl = typeof AbortController === "function" ? new AbortController() : null;
    const timer = ctl ? setTimeout(() => ctl.abort(), timeoutMs) : undefined;
    try {
      const res = await open(`${url}?t=${Date.now()}`, { cache: "no-store", signal: ctl?.signal });
      const rel = res.ok ? parseShellManifest(await res.text(), old) : null;
      if (rel) return rel;
    } catch { /* the next site */ } finally {
      clearTimeout(timer);
    }
  }
  return null;
}

/** Set before the reload that makes the shell fetch [build]: the app, started again, waits for it. */
export const SHELL_WAIT = "skmate.ota.waitFor";

/** Resolves true once the shell keeps [build] (or a newer one), false after [timeoutMs]. */
export function waitForKept(build: number, store: Pick<Storage, "getItem"> | null, old: boolean, timeoutMs = 90_000, everyMs = 1000): Promise<boolean> {
  return new Promise((done) => {
    const started = Date.now();
    const look = () => {
      if (shellKept(store, old) >= build) { done(true); return; }
      if (Date.now() - started >= timeoutMs) { done(false); return; }
      setTimeout(look, everyMs);
    };
    look();
  });
}
