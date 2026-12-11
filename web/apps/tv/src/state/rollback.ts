/*
 * Back to the version before, on a TV (#3466): the shell (platform/shell) keeps the build it ran before the last
 * update, and the package holds its own. Going back is a note in the shell's state: the build now running is marked
 * as not to be started or downloaded again, so the next release still comes. Playlists and settings are not touched.
 */
interface Kept { build: number; version: string }
interface ShellState { current: Kept | null; previous: Kept | null; candidate: Kept | null; tries: number; bad: number[] }
interface ShellWindow { __skmateShell?: { OLD?: boolean }; __SKMATE_EMBEDDED__?: Kept; __SKMATE_EMBEDDED_OLD__?: Kept }

export interface Rollback { version: string; apply: () => void }

/** What can be gone back to from the build [running]; null in a browser, or with nothing older on the TV. */
export function rollbackTarget(
  running: number, win: ShellWindow = window as unknown as ShellWindow,
  store: Pick<Storage, "getItem" | "setItem"> = localStorage, reload: () => void = () => location.reload(),
): Rollback | null {
  const shell = win.__skmateShell;
  const own = shell?.OLD ? win.__SKMATE_EMBEDDED_OLD__ : win.__SKMATE_EMBEDDED__;
  if (!shell || !own) return null;
  const key = shell.OLD ? "skmate.ota.old.v1" : "skmate.ota.v1";
  let s: ShellState;
  try { s = JSON.parse(store.getItem(key) ?? "null") as ShellState; } catch { return null; }
  if (!s || !Array.isArray(s.bad) || running <= own.build) return null;
  const p = s.previous;
  const before = p && p.build > own.build && p.build < running && s.bad.indexOf(p.build) < 0 ? p : null;
  return {
    version: (before ?? own).version,
    apply: () => {
      const bad = s.bad.slice(-8).concat(running);
      if (s.candidate && s.candidate.build !== running) bad.push(s.candidate.build);
      try { store.setItem(key, JSON.stringify({ current: before, previous: null, candidate: null, tries: 0, bad })); } catch { return; }
      reload();
    },
  };
}
