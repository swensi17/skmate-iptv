import { bigDropAll } from "./fetchPlaylist";
import { note } from "./journal";
import { dropOldBuilds } from "./otaStore";
import { dropGuideStore } from "./updateRoom";

/*
 * Room for what must be kept (an update, a backup) once the app's share of the TV is full. All its databases lie in one
 * store of the engine, and what is deleted there gives its room back only after the last connection to any of them has
 * been closed for two seconds. The package's shell keeps one open for as long as the app runs, and the new files were
 * written at once: on Chrome 120 (webOS 25) none of them fitted, with 74 of 82 MB just let go (#5560).
 */

/** Longer than the engine's two seconds, with the time it takes to tidy up on a slow set. */
export const SETTLE_MS = 4_000;

export const isFull = (e: unknown): boolean => /quota/i.test(`${(e as Error | null)?.name ?? ""} ${(e as Error | null)?.message ?? ""}`);

/** The shell's connection, seen when it uses it: its code is in the installed package, no update reaches it. */
const shells = new Set<IDBDatabase>();

/** Notes the connections to the shell's store as they are used; once, at the start. */
export function watchShellStore(name = "skmate-ota"): void {
  if (typeof IDBDatabase === "undefined") return;
  const was = IDBDatabase.prototype.transaction;
  IDBDatabase.prototype.transaction = function (this: IDBDatabase, ...a: Parameters<IDBDatabase["transaction"]>) {
    if (this.name === name) shells.add(this);
    return was.apply(this, a);
  } as IDBDatabase["transaction"];
}

/** Closes what holds the store and waits until the engine has given the room back. */
export function settle(ms = SETTLE_MS): Promise<void> {
  shells.forEach((d) => { try { d.close(); } catch { /* closed */ } });
  shells.clear();
  return new Promise((ok) => { setTimeout(ok, ms); });
}

/**
 * The steps, the least missed first: builds nobody runs, the guide, the kept copies of playlists. Settings, favourites
 * and backups stay. Then two that only wait longer: Chrome 120 took its time once in two.
 */
export const ROOM_STEPS = 5;
/** How long to wait after [step]. */
export const settleMs = (step: number): number => (step < 3 ? SETTLE_MS : 3 * SETTLE_MS);
export async function letGo(step: number, builds: () => Promise<unknown> = () => dropOldBuilds(true)): Promise<void> {
  note("room", ["older builds let go", "the kept guide let go", "kept playlists let go"][step] ?? "waiting for it");
  try {
    if (step === 0) await builds();
    else if (step === 1) await dropGuideStore();
    else if (step === 2) await bigDropAll();
  } catch { /* the next step may still help */ }
}

/** [write] again while it finds the store full, with one more step of room before each. [done]: the steps taken, for a job of several writes. */
export async function withRoom<T>(write: () => Promise<T>, free: (step: number) => Promise<void> = async (n) => { await letGo(n); await settle(settleMs(n)); }, done = { steps: 0 }): Promise<T> {
  for (;;) {
    try { return await write(); } catch (e) {
      if (!isFull(e) || done.steps >= ROOM_STEPS) throw e;
      await free(done.steps++);
    }
  }
}
