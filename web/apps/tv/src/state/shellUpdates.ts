import { NOTES_MAX, type Release } from "./updates";

/** A release on the shell's site, with the names of its files (to follow the shell fetching them). */
export interface ShellRelease extends Release { files?: string[] }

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

/** The builds that are not to come back by themselves: the viewer went back from them (rollback.ts), or they crash this TV. */
export const LEFT = "skmate.ota.left";

/** A shell that loses no build to a slow start or an early closing (package 2.9.20 and later). */
export const shellKeeps = (): boolean => typeof window !== "undefined" && !!(window as unknown as { __skmateShell?: { KEEPS?: number } }).__skmateShell?.KEEPS;

/** The TV package's shell is of those that lose builds: an update does not reach it, only a newer package does. */
export const shellOutdated = (): boolean => typeof window !== "undefined" && !!(window as unknown as { __skmateShell?: unknown }).__skmateShell && !shellKeeps();

/** The release a signed update.json offers to this line, or null. The signature is the shell's to check: here it only says what there is. */
export function parseShellManifest(text: string, old: boolean): ShellRelease | null {
  try {
    const signed = JSON.parse(text) as { payload?: unknown };
    if (typeof signed.payload !== "string") return null;
    const m = JSON.parse(signed.payload) as { version?: unknown; build?: unknown; line?: unknown; files?: unknown; notes?: unknown };
    if (typeof m.version !== "string" || typeof m.build !== "number" || !isFinite(m.build)) return null;
    if ((m.line === "old") !== old) return null;
    const rel: ShellRelease = { version: m.version, build: m.build };
    if (typeof m.notes === "string" && m.notes) rel.notes = m.notes.slice(0, NOTES_MAX);
    if (m.files && typeof m.files === "object") rel.files = Object.keys(m.files);
    return rel;
  } catch {
    return null;
  }
}

/** The build the shell has fetched and will start next time (its candidate, else the one in use), or 0. */
export function shellKept(store: Pick<Storage, "getItem"> | null, old: boolean): number {
  try {
    const s = JSON.parse(store?.getItem(shellStateKey(old)) ?? "null") as ShellState | null;
    const whole = (b: { build?: number } | null | undefined) => (b?.build && b.build !== s?.broken?.build ? b.build : 0);
    return Math.max(whole(s?.candidate), whole(s?.current));
  } catch {
    return 0;
  }
}

interface ShellState { candidate?: { build?: number } | null; current?: { build?: number } | null; tries?: number; bad?: number[]; broken?: { build?: number } }

/** The shell will not start [build] by itself any more: it failed once, or was closed twice before it held. */
export function shellBlocked(build: number, store: Pick<Storage, "getItem"> | null, old: boolean, keeps = shellKeeps()): boolean {
  try {
    const s = JSON.parse(store?.getItem(shellStateKey(old)) ?? "null") as ShellState | null;
    return !!s && ((s.bad ?? []).includes(build) || (!keeps && s.candidate?.build === build && (s.tries ?? 0) >= 2));
  } catch { return false; }
}

/** "Try again" by the viewer: the shell may fetch and start [build] once more (without this every retry ended the same). */
export function shellUnblock(build: number, store: Pick<Storage, "getItem" | "setItem"> | null, old: boolean): void {
  if (!shellBlocked(build, store, old)) return;
  try {
    const left = JSON.parse(store?.getItem(LEFT) ?? "[]") as number[];
    if (Array.isArray(left) && left.indexOf(build) >= 0) store?.setItem(LEFT, JSON.stringify(left.filter((b) => b !== build)));
    const s = JSON.parse(store?.getItem(shellStateKey(old)) ?? "null") as ShellState;
    store?.setItem(shellStateKey(old), JSON.stringify({ ...s, bad: (s.bad ?? []).filter((b) => b !== build), tries: 0, candidate: s.candidate?.build === build ? null : s.candidate ?? null }));
  } catch { /* storage off */ }
}

/** The newest release on the shell's sites, each in turn; null when none answers. */
export async function fetchShellRelease(old: boolean, open: typeof fetch = fetch, timeoutMs = 8000): Promise<ShellRelease | null> {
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

/*
 * The shell fetches a build's files one by one and says nothing until all are in (a slow line to the site: minutes).
 * The app sees each file arrive in the page's resource timing and so knows the shell is at work and how far it got:
 * it waits while the files keep coming, instead of giving up after a fixed time, and never reloads in the middle of
 * it (a reload starts the shell's fetch again from the first file: "Try again" went round in a circle on Tizen 9).
 */
const fetched = new Set<string>();
let watching = false;
const SHELL_HOSTS = /^https?:\/\/(skmate\.uz|swensi17\.github\.io)\//;

/** The file name of a resource the shell fetched from its sites, or null for anything else. */
export function shellFileOf(url: string): string | null {
  if (!SHELL_HOSTS.test(url)) return null;
  const name = (url.split("?")[0] ?? "").split("/").pop() ?? "";
  return name && !/^update(-old)?\.json$/.test(name) ? name : null;
}

/** Starts noting the files the shell fetches (once); false where the engine cannot tell (no PerformanceObserver). */
export function watchShellFetches(): boolean {
  if (watching) return true;
  const PO = typeof PerformanceObserver === "function" ? PerformanceObserver : null;
  if (!PO) return false;
  const note = (list: PerformanceObserverEntryList) => { for (const e of list.getEntries()) { const n = shellFileOf(e.name); if (n) fetched.add(n); } };
  try { new PO(note).observe({ type: "resource", buffered: true }); watching = true; } catch {
    try { new PO(note).observe({ entryTypes: ["resource"] }); watching = true; } catch { /* none */ }
  }
  return watching;
}

/** The share of [files] the shell has fetched in this page, 0–1 ([seen]: for tests). */
export function fetchedShare(files: readonly string[] | undefined, seen: ReadonlySet<string> = fetched): number {
  if (!files || files.length === 0) return 0;
  let n = 0;
  for (const f of files) if (seen.has(f)) n++;
  return n / files.length;
}

export interface WaitOptions {
  /** Given up when no new file came for this long (the shell looks 8 s after a start, then fetches). */
  stallMs?: number;
  /** Given up after this long in any case, and the only limit where the files cannot be followed. */
  maxMs?: number;
  everyMs?: number;
  /** The build's files, to follow the shell fetching them. */
  files?: readonly string[];
  /** How far the fetch is, 0–1, each time it moves. */
  progress?: (share: number) => void;
  /** The share fetched so far (tests give their own). */
  share?: (files: readonly string[] | undefined) => number;
  /** Whether the fetch can be followed at all (tests give their own). */
  followed?: boolean;
}

/** Resolves true once the shell keeps [build] (or a newer one); false when its fetch stopped moving or took too long. */
export function waitForKept(build: number, store: Pick<Storage, "getItem"> | null, old: boolean, o: WaitOptions = {}): Promise<boolean> {
  const followed = o.followed ?? (!!o.files?.length && watchShellFetches());
  const stallMs = o.stallMs ?? 75_000;
  const maxMs = o.maxMs ?? (followed ? 15 * 60_000 : 5 * 60_000);
  const everyMs = o.everyMs ?? 1000;
  const share = o.share ?? ((f) => fetchedShare(f));
  return new Promise((done) => {
    const started = Date.now();
    let moved = started;
    let last = share(o.files);
    const look = () => {
      if (shellKept(store, old) >= build) { done(true); return; }
      const now = Date.now();
      const s = share(o.files);
      if (s > last) { last = s; moved = now; o.progress?.(s); }
      if (now - started >= maxMs || (followed && now - moved >= stallMs)) { done(false); return; }
      setTimeout(look, everyMs);
    };
    look();
  });
}
