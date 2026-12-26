import { note } from "./journal";
import { OLD_LINE, readOta, type BuildRef, type OtaState } from "./otaStore";
import { LEFT, shellKeeps, shellStateKey } from "./shellUpdates";

/*
 * What the app does for the shells it cannot change. A TV keeps the shell of the package it was installed with, and those
 * before 2.9.20 throw a build away for one slow start: 2.7.1-2.9.16 gave the store 8 s and never took the build again,
 * 2.9.17-2.9.19 gave it 15 s and wiped its files; then the package's own version ran, months older (2.9.19 became 2.9.15).
 * The start itself is theirs. What the app can do, while it runs, is leave them a record that loses nothing:
 * - the build that is drawn is taken for good at once, not after 20 s;
 * - it stands in the record twice (in use and before it): thrown out of one place, it is still in the other;
 * - for 2.7.1-2.9.16 the version before it waits as a "candidate" with its tries used up: never started by itself, never
 *   swept away, and the first one taken when the shell gives the build up. The later ones would take it after any slow
 *   start, ahead of the build itself, so they keep none (going back is to the package's version there);
 * - what the shell held against a build is lifted, a few times for each, unless the viewer went back from it.
 */
const HEALS = "skmate.ota.heals";
const STARTS = "skmate.ota.starts";
/** The builds that were drawn on this TV: they work here, a mark against one is the shell's haste. */
const DRAWN = "skmate.ota.drawn";
/** Times the marks against one build are lifted. */
export const HEAL_MAX = 3;
/** Starts in a row that ended with no word from the page before the build held: it crashes the TV. */
export const CRASHES = 5;
/** The shells sweep and promote 20 s after a start: before that the record must still say what they expect. */
const SHELL_DONE_MS = 22_000;

type Heals = Record<string, number>;

/**
 * The marks against newer builds lifted; [heals] counts them. The same state when there is nothing to lift. A build never
 * drawn here may be one that cannot start, and every try of it is a start of the package's version: the shells that tell
 * a slow start from a broken one ([forgives]) are believed, the ones before them are asked once more.
 */
export function heal(s: OtaState, me: number, left: readonly number[], heals: Heals, drawn: readonly number[] = [], forgives = false): OtaState {
  const most = (b: number) => (b === me || drawn.indexOf(b) >= 0 ? HEAL_MAX : forgives ? 0 : 1);
  // Closed twice before it held, a new build was never started again.
  const shut = s.candidate && s.candidate.build > me && s.tries >= 2 && s.bad.indexOf(s.candidate.build) < 0 && (heals[s.candidate.build] ?? 0) < HEAL_MAX ? s.candidate.build : 0;
  if (shut) { heals[shut] = (heals[shut] ?? 0) + 1; s = { ...s, tries: 0 }; }
  const lift = s.bad.filter((b) => b >= me && left.indexOf(b) < 0 && (heals[b] ?? 0) < most(b));
  if (lift.length === 0) return s;
  for (const b of lift) heals[b] = (heals[b] ?? 0) + 1;
  const next: OtaState = { ...s, bad: s.bad.filter((b) => lift.indexOf(b) < 0) };
  // Given up while in use, its files are still kept: it is the next one to start, no fetch is needed.
  const again = next.current;
  if (again && again.build > me && lift.indexOf(again.build) >= 0 && !(next.candidate && next.candidate.build > again.build)) { next.candidate = again; next.tries = 0; next.current = next.previous && next.previous.build !== again.build ? next.previous : null; next.previous = null; }
  return next;
}

/** A newer build is the one in use already (it starts next time). */
const newer = (s: OtaState, me: number): boolean => !!s.current && s.current.build > me && s.bad.indexOf(s.current.build) < 0;

/** [me] is drawn: in use from now on, as the shell writes it after 20 s. */
export function taken(s: OtaState, me: BuildRef): OtaState {
  if (newer(s, me.build)) return s;
  const others = [s.current, s.previous].filter((b): b is BuildRef => !!b && b.build !== me.build && s.bad.indexOf(b.build) < 0);
  const mine = s.candidate?.build === me.build;
  return { ...s, current: me, previous: others.find((b) => b.build < me.build) ?? null, candidate: mine ? null : s.candidate, tries: mine ? 0 : s.tries };
}

/** The record that outlives a slow start of an old shell; [forgives]: it marks nothing bad for one (2.9.17-2.9.19); [own]: the package's own build, nothing to keep at or below it. */
export function doubled(s: OtaState, me: BuildRef, own: number, forgives = false): OtaState {
  if (newer(s, me.build)) return s;
  const next: OtaState = { ...s, current: me, previous: me };
  delete next.missed; delete next.failed; // it reads and it starts
  if (s.candidate && s.candidate.build > me.build) return next; // a new build waits there: the place is its
  const before = forgives ? null : [s.previous, s.candidate].find((b): b is BuildRef => !!b && b.build < me.build && b.build > own && s.bad.indexOf(b.build) < 0) ?? null;
  return { ...next, candidate: before, tries: before ? 2 : 0 };
}

/** [build] is not to come back by itself: the viewer went back from it, or it crashes this TV. */
export function leave(build: number, store: Pick<Storage, "getItem" | "setItem"> = localStorage): void {
  try { store.setItem(LEFT, JSON.stringify((JSON.parse(store.getItem(LEFT) ?? "[]") as number[]).slice(-8).concat(build))); } catch { /* storage off */ }
}

const json = <T,>(key: string, none: T): T => { try { return (JSON.parse(localStorage.getItem(key) ?? "null") as T | null) ?? none; } catch { return none; } };

export function installOtaCare(): void {
  const w = window as unknown as { __skmateShell?: { OLD?: boolean; miss?: unknown }; __SKMATE_EMBEDDED__?: BuildRef; __SKMATE_EMBEDDED_OLD__?: BuildRef };
  if (typeof window === "undefined" || !w.__skmateShell) return;
  const trouble = json0("skmate.ota.error");
  if (trouble) note("update", `shell: ${trouble}`);
  const own = (OLD_LINE ? w.__SKMATE_EMBEDDED_OLD__ : w.__SKMATE_EMBEDDED__)?.build ?? 0;
  if (shellKeeps() || __APP_BUILD__ <= own) return;
  const me: BuildRef = { build: __APP_BUILD__, version: __APP_VERSION__ };
  const save = (s: OtaState) => localStorage.setItem(shellStateKey(OLD_LINE), JSON.stringify(s));
  const drawn = () => !!document.getElementById("app")?.firstChild;
  const calm = () => { try { localStorage.removeItem(STARTS); } catch { /* storage off */ } };
  try {
    const n = json<number>(STARTS, 0) + 1;
    localStorage.setItem(STARTS, String(n));
    const s = readOta(localStorage);
    const before = [s.previous, s.candidate].find((b) => !!b && b.build < me.build && b.build > own);
    if (n >= CRASHES && before) {
      calm();
      note("update", `${me.version} ended early ${n} times: back to ${before.version}`);
      leave(me.build);
      save({ current: before, previous: null, candidate: null, tries: 0, bad: s.bad.concat(me.build) });
      location.reload();
      return;
    }
    const heals = json<Heals>(HEALS, {});
    const lifted = heal(s, me.build, json<number[]>(LEFT, []), heals, json<number[]>(DRAWN, []), !!w.__skmateShell.miss);
    if (lifted !== s) { localStorage.setItem(HEALS, JSON.stringify(heals)); save(lifted); note("update", `marks lifted: ${s.bad.join(",")}`); }
  } catch { /* storage off */ }
  const seen = () => { try { const d = json<number[]>(DRAWN, []); if (d.indexOf(me.build) < 0) localStorage.setItem(DRAWN, JSON.stringify(d.slice(-8).concat(me.build))); } catch { /* full */ } };
  const take = () => { try { const s = readOta(localStorage); if (s.current?.build !== me.build && drawn()) save(taken(s, me)); } catch { /* full */ } };
  let settled = false;
  const settle = () => { try { settled = true; save(doubled(taken(readOta(localStorage), me), me, own, !!w.__skmateShell?.miss)); } catch { /* full */ } };
  const quiet = json<OtaState | null>(shellStateKey(OLD_LINE), null)?.current?.build === me.build;
  const look = () => { if (!drawn()) { setTimeout(look, 100); return; } seen(); take(); if (quiet) settle(); };
  look();
  setTimeout(() => { calm(); settle(); }, SHELL_DONE_MS);
  const end = () => { if (!drawn()) return; calm(); if (settled || quiet) settle(); else take(); };
  document.addEventListener("visibilitychange", () => { if (document.hidden) end(); });
  window.addEventListener("pagehide", end);
}

function json0(key: string): string | null { try { return localStorage.getItem(key); } catch { return null; } }
