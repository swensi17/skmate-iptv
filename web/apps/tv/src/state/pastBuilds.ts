import { note } from "./journal";
import { compareVersions } from "./updates";

/*
 * The releases before the one running, to go back to (#5011). The shell keeps one at most, and those of 2.9.17-2.9.19
 * none, so only the package's own version was offered. Every release stays in the history of the site's repository,
 * signed as it was: the list is its commits, the files are read from the commit, and the shell's own check of the
 * signature and of every file stands as for an update.
 */
const REPO = "swensi17/skmate-tv";
/** So many are offered. */
export const PAST_MAX = 8;

export interface PastBuild { version: string; /** The folder of its update.json, each address it is at. */ bases: string[] }

/** The releases in [commits] (GitHub's answer, newest first) older than [running] and newer than the package's [own]. */
export function pastOf(commits: unknown, running: string, own: string): PastBuild[] {
  const out: PastBuild[] = [];
  if (!Array.isArray(commits)) return out;
  for (const c of commits as Array<{ sha?: unknown; commit?: { message?: unknown } }>) {
    const version = /\d+\.\d+\.\d+/.exec(String(c?.commit?.message ?? ""))?.[0];
    if (!version || typeof c.sha !== "string" || !/^[0-9a-f]{40}$/.test(c.sha)) continue;
    if (compareVersions(version, running) >= 0 || compareVersions(version, own) <= 0 || out.some((p) => p.version === version)) continue;
    out.push({ version, bases: [`https://raw.githubusercontent.com/${REPO}/${c.sha}/`, `https://cdn.jsdelivr.net/gh/${REPO}@${c.sha}/`] });
    if (out.length === PAST_MAX) break;
  }
  return out;
}

/** Null when nobody answered. */
export async function fetchPast(running: string, own: string, old: boolean, open: typeof fetch = fetch, timeoutMs = 12_000): Promise<PastBuild[] | null> {
  const ctl = typeof AbortController === "function" ? new AbortController() : null;
  const timer = ctl ? setTimeout(() => ctl.abort(), timeoutMs) : undefined;
  try {
    const res = await open(`https://api.github.com/repos/${REPO}/commits?sha=gh-pages&path=update${old ? "-old" : ""}.json&per_page=30`, { signal: ctl?.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return pastOf(await res.json(), running, own);
  } catch (e) {
    note("update", `past versions: ${(e as Error | null)?.message ?? e}`);
    return null;
  } finally { clearTimeout(timer); }
}
