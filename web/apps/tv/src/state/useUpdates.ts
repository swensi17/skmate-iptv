import { useCallback, useEffect, useRef, useState } from "preact/hooks";
import { note } from "./journal";
import { canInstall, installBuild, InstallError, shellFault, type InstallFault } from "./ownInstall";
import { alreadyTried, fetchRelease, install, installedRecently, isUpdate, mayInstallNow, releaseUrl, updateEveryMs, type Release } from "./updates";
import { fetchedShare, fetchShellRelease, SHELL_WAIT, shellBlocked, shellKept, shellUnblock, waitForKept, watchShellFetches, type ShellRelease } from "./shellUpdates";

const OLD_LINE = typeof __OLD_TV__ !== "undefined" && __OLD_TV__;
const local = (): Storage | null => { try { return localStorage; } catch { return null; } };
const session = (): Storage | null => { try { return sessionStorage; } catch { return null; } };

/** Android OwnTVShell: the look at start waits 5 s. */
const FIRST = 5000;
/** No site answered the quiet look (a TV just switched on has no network yet): again after these. */
export const AGAIN = [20_000, 60_000, 180_000];
/** Back on the screen after the last answered look got this old: looked again (a hidden page's timers stand still). */
const BACK_MS = 30 * 60_000;
/** The shell looks for a build 8 s after a start, and sweeps its store at 20: before this the build is its to fetch. */
const SHELL_TURN_MS = 30_000;
/** Its files stopped coming for this long: the app fetches them itself. */
const SHELL_STALL_MS = 40_000;
/** With a picture on since the start nothing is asked or shown: a build the shell has not got by then is fetched behind it. */
const BEHIND_MS = 3 * 60_000;
/** With installs only at night, how often to see whether the night has come. */
const WINDOW_TICK = 10 * 60_000;

/** Settings › Общие настройки › the four update rows (Android UpdatePrefs + updateCheckOnStart). */
export interface UpdatePolicy {
  /** Install by itself (when the window allows); off = ask. */
  auto: boolean;
  /** Look once, 5 s after the app opens. */
  onStart: boolean;
  /** Look again while the app is open: never ("start"), every 6 hours, once a day. */
  every: "start" | "6h" | "day";
  /** An automatic install: any time, or only 02:00–06:00 (otherwise it asks, as on Android). */
  window: "any" | "night";
}

export type UpdateState =
  | { kind: "idle" }
  | { kind: "checking" }
  | { kind: "current" }
  | { kind: "unreachable" }
  | { kind: "found"; release: Release }
  | { kind: "installing"; release: Release; progress?: number }
  /** [fault]: why, when it is known; [detail]: the same for us, as the report says it. */
  | { kind: "failed"; release: Release; fault?: InstallFault; detail?: string };

/** The TV package's update shell runs this app (it alone updates it). */
function underShell(): boolean {
  return typeof window !== "undefined" && !!(window as unknown as { __skmateShell?: unknown }).__skmateShell;
}

/**
 * Looks for a newer build 5 s after the start (when [UpdatePolicy.onStart]) and then as often as [UpdatePolicy.every]
 * says. With [UpdatePolicy.auto] on it installs by itself when the install window allows, but never in the middle of a
 * picture ([busy]); otherwise it asks: [asking] is the update to put in the dialog ([later] puts it off until the next
 * look finds it again).
 */
export function useUpdates(policy: UpdatePolicy, busy: boolean) {
  const { auto, onStart, every, window: win } = policy;
  const [state, setState] = useState<UpdateState>({ kind: "idle" });
  const [dismissed, setDismissed] = useState(false);
  const running = useRef(false);
  const hidden = useRef(false);
  /** "Update now" was pressed in the dialog, not in Settings (it has a window of its own). */
  const pressed = useRef(false);
  const busyNow = useRef(busy);
  busyNow.current = busy;
  useEffect(() => { if (underShell()) watchShellFetches(); }, []);

  /**
   * The shell is fetching [release]: wait while its files keep coming (each one moves the percent), then reload into
   * it. Hidden by Back, or with a picture on by then, the wait goes on and the build starts at the next start instead of cutting into the picture.
   */
  const follow = useCallback((release: ShellRelease, own = false) => {
    setState({ kind: "installing", release });
    const progress = (share: number) => setState((s) => (s.kind === "installing" && s.release.build === release.build ? { ...s, progress: share } : s));
    let why: InstallError | null = null;
    const byApp = () => installBuild(release.build, progress).then(() => true, (e: InstallError) => { why = e; return false; });
    const mine = canInstall();
    void (own ? byApp() : waitForKept(release.build, local(), OLD_LINE, { files: release.files, progress, ...(mine ? { stallMs: SHELL_STALL_MS } : {}) })
      .then((kept) => (kept || !mine ? kept : byApp()))).then((kept) => {
      try { session()?.removeItem(SHELL_WAIT); } catch { /* storage off */ }
      if (kept) { if (!hidden.current && !busyNow.current) { try { localStorage.setItem("skmate.update.at", String(Date.now())); } catch { /* storage off */ } location.reload(); } else setState({ kind: "idle" }); } else {
        const f = why ? { fault: why.fault, detail: why.message } : shellFault(local());
        note("update", `${release.version} not installed: ${f ? `${f.fault}, ${f.detail}` : "the shell fetched nothing"}`);
        try { if (why) localStorage.setItem("skmate.ota.error", `${why.fault} ${why.message}`.slice(0, 120)); } catch { /* full */ }
        setState({ kind: "failed", release, ...(f ?? {}) });
      }
    });
  }, []);

  const run = useCallback((release: Release) => {
    hidden.current = false;
    setState({ kind: "installing", release });
    // On a TV the shell installs: a build it keeps already starts with a reload; else the reload makes it fetch the
    // build, and the app, started again, waits for it and reloads into it (the effect below). When the shell is
    // fetching it already, no reload: that would cut its fetch off and start it again from the first file.
    if (underShell()) {
      shellUnblock(release.build, local(), OLD_LINE);
      const files = (release as ShellRelease).files;
      // Also right after a start: the shell looks for a build 8 s after it, by itself, so no reload is needed either.
      const early = typeof performance !== "undefined" && performance.now() < 7000;
      const turn = typeof performance === "undefined" || performance.now() < SHELL_TURN_MS;
      if (shellKept(local(), OLD_LINE) < release.build && (fetchedShare(files) > 0 || early || (turn && canInstall()))) { follow(release); return; }
      if (shellKept(local(), OLD_LINE) < release.build && canInstall()) { follow(release, true); return; }
      if (shellKept(local(), OLD_LINE) < release.build) { try { session()?.setItem(SHELL_WAIT, JSON.stringify(release)); } catch { /* storage off */ } }
      try { localStorage.setItem("skmate.update.at", String(Date.now())); } catch { /* storage off */ }
      location.reload();
      return;
    }
    void install(release, {
      caches: typeof caches !== "undefined" ? caches : undefined,
      workers: typeof navigator !== "undefined" ? navigator.serviceWorker : undefined,
      session: sessionStorage,
      go: (url) => location.replace(url),
      here: location.href,
    }).catch(() => setState({ kind: "failed", release }));
  }, []);

  /** The viewer asked while a quiet look was under way: that one answers them. */
  const loud = useRef(false);
  const answeredAt = useRef(0);
  const check = useCallback(async (quiet = true) => {
    if (!quiet) loud.current = true;
    if (running.current) { if (!quiet) setState((prev) => (prev.kind === "installing" ? prev : { kind: "checking" })); return; }
    running.current = true;
    // A look that ends while an install is under way leaves it alone: the start's own look (5 s after it) used to come
    // back during the TV's download and take the "Installing" dialog away.
    const settle = (next: UpdateState) => setState((prev) => (prev.kind === "installing" ? prev : next));
    if (!quiet) settle({ kind: "checking" });
    try {
      // Inside the TV package the shell updates the app (platform/shell): asked is the shell's own update.json (of this
      // build's line), not the package's version.json, whose number is not the running build's.
      const rel = underShell() ? await fetchShellRelease(OLD_LINE) : await fetchRelease(releaseUrl(location.href));
      if (rel === null) { if (loud.current) settle({ kind: "unreachable" }); return; }
      answeredAt.current = Date.now();
      if (!isUpdate(rel, { version: __APP_VERSION__ })) { settle(loud.current ? { kind: "current" } : { kind: "idle" }); return; }
      // The same build already tried and still here: a cache holds the old page; do not reload in a loop.
      let tried = false;
      try { tried = alreadyTried(rel.build, sessionStorage); } catch { /* storage blocked */ }
      // One install per half hour at most, so nothing can loop. On a TV only a build the shell gave up, or one it keeps and
      // still did not start, has failed: an app closed in the middle of the fetch just goes on fetching (it used to say
      // "not installed" at every start for half an hour, LG G4).
      if (underShell()) tried = shellBlocked(rel.build, local(), OLD_LINE) || (shellKept(local(), OLD_LINE) >= rel.build && installedRecently());
      else if (installedRecently()) tried = true;
      settle(tried ? { kind: "failed", release: rel, ...(underShell() ? { fault: shellFault(local())?.fault === "slow" ? "slow" as const : "start" as const, detail: shellFault(local())?.detail ?? "" } : {}) } : { kind: "found", release: rel });
    } finally {
      running.current = false;
      loud.current = false;
    }
  }, []);

  // Started again by "Update now" on a TV: the shell is fetching the build; once it keeps it, one more reload starts it.
  useEffect(() => {
    if (!underShell()) return;
    let want: ShellRelease | null = null;
    try { want = JSON.parse(session()?.getItem(SHELL_WAIT) ?? "null") as ShellRelease | null; } catch { /* none */ }
    if (!want || typeof want.build !== "number") return;
    follow(want);
  }, []);

  // Once per start, and only when the viewer wants it (Android: startupUpdateCheckDone).
  const started = useRef(false);
  useEffect(() => {
    if (!onStart || started.current) return;
    started.current = true;
    let timer = 0;
    const look = (n: number) => {
      void check(true).then(() => { if (answeredAt.current === 0 && n < AGAIN.length) timer = window.setTimeout(() => look(n + 1), AGAIN[n]); });
    };
    timer = window.setTimeout(() => look(0), FIRST);
    return () => clearTimeout(timer);
  }, [onStart, check]);
  // LG keeps the app behind the screen: opened again within minutes it only becomes visible, with no start of its own.
  useEffect(() => {
    if (!onStart) return;
    const back = () => {
      if (document.hidden || answeredAt.current === 0 || Date.now() - answeredAt.current < BACK_MS) return;
      setDismissed(false);
      void check(true);
    };
    document.addEventListener("visibilitychange", back);
    return () => document.removeEventListener("visibilitychange", back);
  }, [onStart, check]);
  // Again every few hours while the app is open; a look that finds the update shows it again after "Later".
  useEffect(() => {
    const ms = updateEveryMs(every);
    if (ms <= 0) return;
    const id = setInterval(() => { setDismissed(false); void check(true); }, ms);
    return () => clearInterval(id);
  }, [every, check]);

  // Installs only at night: look at the clock now and then, so a found update goes in once the night comes.
  const [, setTick] = useState(0);
  useEffect(() => {
    if (!auto || win !== "night" || state.kind !== "found") return;
    const id = setInterval(() => setTick((n) => n + 1), WINDOW_TICK);
    return () => clearInterval(id);
  }, [auto, win, state.kind]);
  const allowed = mayInstallNow(win);

  // Automatic: as soon as nothing is playing and the window allows.
  useEffect(() => {
    if (auto && allowed && !busy && state.kind === "found") run(state.release);
  }, [auto, allowed, busy, state, run]);

  // Automatic, but a picture has been on since the start: the shell alone fetches then, and one that cannot never did.
  const found = state.kind === "found" ? state.release : null;
  useEffect(() => {
    if (!auto || !allowed || !busy || !found || !underShell() || !canInstall()) return;
    const id = setTimeout(() => {
      if (shellKept(local(), OLD_LINE) >= found.build) return;
      void installBuild(found.build).then(() => note("update", `${found.version} fetched, starts next time`), (e: InstallError) => note("update", `${found.version} not fetched: ${e.fault}, ${e.message}`));
    }, BEHIND_MS);
    return () => clearTimeout(id);
  }, [auto, allowed, busy, found?.build]);

  // Asked when automatic is off, or it is on but this is not the hour to install (Android shows Install / Later then).
  const asking = (!auto || !allowed) && !busy && !dismissed && state.kind === "found" ? state.release : null;
  // "Update now" in the dialog failed: said there, with one more try; an install by itself fails without a word.
  const failed = state.kind === "failed" && pressed.current && !hidden.current && !busy ? state : null;
  const dialog = state.kind === "installing" && !hidden.current ? state.release : failed ? failed.release : asking;
  return {
    state, asking, dialog, failed,
    press: () => { pressed.current = true; if (state.kind === "found" || state.kind === "failed") run(state.release); },
    check: () => check(false),
    install: () => { if (state.kind === "found" || state.kind === "failed") run(state.release); },
    later: () => { pressed.current = false; if (state.kind === "installing") hidden.current = true; setDismissed(true); },
  };
}
