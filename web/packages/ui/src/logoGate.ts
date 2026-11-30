/**
 * Keeps channel logos from competing with the D-pad on a weak TV: while the list is being moved (held ▲/▼, paging,
 * wheel, fling) no logo starts loading; once it has been still for [QUIET_MS] the pending logos load, at most
 * [MAX_LOADS] at a time. Logos already loaded once come straight from the cache and are never held back.
 *
 * A logo host that neither answers nor fails (blocked where the viewer is) must not stop the rest: a load silent for
 * [STALL_MS] gives its slot away (the picture itself goes on loading), and that host's next logos get [DEAD_MS] only.
 */
export const QUIET_MS = 160;
export const MAX_LOADS = 4;
export const STALL_MS = 6000;
export const DEAD_MS = 400;

const hostOf = (src: string): string => /^[a-z]+:\/\/([^/?#]+)/i.exec(src)?.[1] ?? "";

export interface LogoGate {
  /** The list moved: hold new logo loads until it has been still for QUIET_MS. */
  busy(): void;
  /** Ask to load [src]; [go] runs when allowed. Returns the cancel function (call it when the row goes away). */
  request(src: string, go: () => void): () => void;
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
): LogoGate {
  const seen = new Set<string>();
  const waiting: Array<{ src: string; go: () => void }> = [];
  /** Loading now, and the timer that frees the slot of a silent one. */
  const active = new Map<string, unknown>();
  /** Hosts a load has already timed out on. */
  const silent = new Set<string>();
  let isBusy = false;
  let handle: unknown = null;

  const pump = () => {
    while (!isBusy && active.size < maxLoads && waiting.length) {
      const next = waiting.shift()!;
      const src = next.src;
      if (active.has(src)) timer.clear(active.get(src));
      active.set(src, timer.set(() => {
        active.delete(src);
        silent.add(hostOf(src));
        pump();
      }, silent.has(hostOf(src)) ? DEAD_MS : STALL_MS));
      next.go();
    }
  };

  return {
    busy() {
      isBusy = true;
      if (handle !== null) timer.clear(handle);
      handle = timer.set(() => { handle = null; isBusy = false; pump(); }, quietMs);
    },
    request(src, go) {
      if (seen.has(src)) { go(); return () => {}; }
      const entry = { src, go };
      waiting.push(entry);
      pump();
      return () => {
        const i = waiting.indexOf(entry);
        if (i >= 0) waiting.splice(i, 1);
      };
    },
    done(src, ok = true) {
      if (ok) { seen.add(src); silent.delete(hostOf(src)); }
      if (active.has(src)) { timer.clear(active.get(src)); active.delete(src); }
      pump();
    },
    isSeen: (src) => seen.has(src),
  };
}

export const logoGate: LogoGate = createLogoGate();
