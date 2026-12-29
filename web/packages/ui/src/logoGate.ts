import { runGate } from "./runGate";

/**
 * Keeps channel logos from competing with the D-pad on a weak TV: while the list is being moved (held ▲/▼, paging,
 * wheel, fling) no logo starts loading; once it has been still for [QUIET_MS] the pending logos load, at most
 * [MAX_LOADS] at a time. Logos already loaded once come straight from the cache and are never held back.
 *
 * A logo host that neither answers nor fails (blocked where the viewer is) must not stop the rest: a load silent for
 * [STALL_MS] is given up (its owner is told and cancels the picture), and that host's next logos get [DEAD_MS] only.
 * Cancelled, never left hanging: there are never more than [MAX_LOADS] logo connections, so a host that serves both
 * logos and streams keeps connections free for the channel.
 */

export const QUIET_MS = 220;
export const MAX_LOADS = 4;
export const STALL_MS = 6000;
export const DEAD_MS = 2500;

const hostOf = (src: string): string => /^[a-z]+:\/\/([^/?#]+)/i.exec(src)?.[1] ?? "";

export interface LogoGate {
  /** The list moved: hold new logo loads until it has been still for QUIET_MS. */
  busy(): void;
  /**
   * Ask to load [src]; [go] runs when allowed, [stall] when the load stayed silent and must be cancelled. Returns the
   * cancel function (call it when the row goes away).
   */
  request(src: string, go: () => void, stall?: () => void): () => void;
  /** The load of [src] finished (loaded or failed): frees its slot. */
  done(src: string, ok?: boolean): void;
  /** Loaded before in this session (the browser has it: showing it is cheap). */
  isSeen(src: string): boolean;
}

export function createLogoGate(
  timer: { set: (cb: () => void, ms: number) => unknown; clear: (h: unknown) => void } = {
    set: (cb, ms) => setTimeout(cb, ms),
    clear: (h) => clearTimeout(h as number),
  },
  quietMs = QUIET_MS,
  maxLoads = MAX_LOADS,
  /** An arrow is held: no logo starts, however far apart the steps come. */
  held: () => boolean = () => false,
): LogoGate {
  const seen = new Set<string>();
  const waiting: Array<{ src: string; go: () => void; stall?: (() => void) | undefined }> = [];
  /** Loading now: the timer that gives a silent one up, and who to tell. */
  const active = new Map<string, { timer: unknown; stalls: Array<() => void> }>();
  /** Hosts a load has already timed out on. */
  const silent = new Set<string>();
  let isBusy = false;
  let handle: unknown = null;

  const pump = () => {
    while (!isBusy && active.size < maxLoads && waiting.length) {
      const next = waiting.shift()!;
      const src = next.src;
      const had = active.get(src);
      if (had) timer.clear(had.timer);
      const entry = { timer: null as unknown, stalls: had ? had.stalls : [] };
      if (next.stall) entry.stalls.push(next.stall);
      active.set(src, entry);
      entry.timer = timer.set(() => {
        active.delete(src);
        silent.add(hostOf(src));
        entry.stalls.forEach((f) => f());
        pump();
      }, silent.has(hostOf(src)) ? DEAD_MS : STALL_MS);
      next.go();
    }
  };

  return {
    busy() {
      isBusy = true;
      if (handle !== null) timer.clear(handle);
      const still = () => {
        if (held()) { handle = timer.set(still, quietMs); return; }
        handle = null; isBusy = false; pump();
      };
      handle = timer.set(still, quietMs);
    },
    request(src, go, stall) {
      if (seen.has(src)) { go(); return () => {}; }
      const entry = { src, go, stall };
      waiting.push(entry);
      pump();
      return () => {
        const i = waiting.indexOf(entry);
        if (i >= 0) waiting.splice(i, 1);
      };
    },
    done(src, ok = true) {
      if (ok) { seen.add(src); silent.delete(hostOf(src)); }
      const entry = active.get(src);
      if (entry) { timer.clear(entry.timer); active.delete(src); }
      pump();
    },
    isSeen: (src) => seen.has(src),
  };
}

export const logoGate: LogoGate = createLogoGate(undefined, undefined, typeof window !== "undefined" && "skmateDesktop" in window ? 12 : undefined, runGate.isRunning);
