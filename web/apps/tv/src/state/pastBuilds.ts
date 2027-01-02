import { note } from "./journal";
import { compareVersions } from "./updates";

/*
 * The releases before the one running, to go back to (#5011). The shell keeps one at most, and those of 2.9.17-2.9.19
 * none, so only the package's own version was offered. Every release stays in the history of the site's repository,
 * signed as it was: the files are read from its commit, and the shell's own check of the signature and of every file
 * stands as for an update. All the releases there are on GitHub are listed; one that this TV cannot take says why.
 */
const REPO = "swensi17/skmate-tv";
const API = `https://api.github.com/repos/${REPO}`;
/** The site's history is read so far at most; about three pages hold all of it. */
const PAGES_MAX = 10;
const PAGE = 100;

/** Why a version cannot be taken: nothing signed was ever put out for this kind of TV, or the package here is newer than it. */
export type PastBar = "file" | "package";
export interface PastBuild { version: string; /** The folder of its update.json, each address it is at; none when it is barred. */ bases: string[]; bar?: PastBar }

const versionIn = (s: unknown): string | null => /\d+\.\d+\.\d+/.exec(String(s ?? ""))?.[0] ?? null;

/**
 * The versions older than [running], the newest first: those of [commits] (GitHub's answer, newest first) and those that
 * have only a release, [tags]. The shell starts nothing older than the package's [own] build, so those need their package.
 */
export function pastOf(commits: unknown, running: string, own: string, tags: unknown = []): PastBuild[] {
  const signed: Record<string, { sha: string; aside: boolean }> = {};
  for (const c of Array.isArray(commits) ? commits as Array<{ sha?: unknown; commit?: { message?: unknown } } | null> : []) {
    const text = String(c?.commit?.message ?? ""), version = versionIn(text);
    if (!version || typeof c?.sha !== "string" || !/^[0-9a-f]{40}$/.test(c.sha)) continue;
    // "сайт 2.8.2: ..." is an edit of the site between releases and was written with the number before, too.
    const aside = text.indexOf(":") > 0, had = signed[version];
    if (!had || (had.aside && !aside)) signed[version] = { sha: c.sha, aside };
  }
  const all = Object.keys(signed);
  for (const x of Array.isArray(tags) ? tags as Array<{ ref?: unknown } | null> : []) {
    const v = versionIn(x?.ref);
    if (v && !signed[v] && all.indexOf(v) < 0) all.push(v);
  }
  return all.filter((v) => compareVersions(v, running) < 0 && compareVersions(v, own) !== 0).sort((a, b) => compareVersions(b, a)).map((version) => {
    const at = signed[version];
    if (!at) return { version, bases: [], bar: "file" as const };
    if (compareVersions(version, own) < 0) return { version, bases: [], bar: "package" as const };
    return { version, bases: [`https://raw.githubusercontent.com/${REPO}/${at.sha}/`, `https://cdn.jsdelivr.net/gh/${REPO}@${at.sha}/`] };
  });
}

/** Null when nobody answered. */
export async function fetchPast(running: string, own: string, old: boolean, open: typeof fetch = fetch, timeoutMs = 12_000): Promise<PastBuild[] | null> {
  const ask = async (url: string): Promise<unknown> => {
    const ctl = typeof AbortController === "function" ? new AbortController() : null;
    const timer = ctl ? setTimeout(() => ctl.abort(), timeoutMs) : undefined;
    try {
      const res = await open(url, { signal: ctl?.signal });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      return await res.json();
    } finally { clearTimeout(timer); }
  };
  const failed = (e: unknown) => { note("update", `past versions: ${(e as Error | null)?.message ?? e}`); return null; };
  const tags = ask(`${API}/git/matching-refs/tags/v`).catch(failed);
  const commits: unknown[] = [];
  try {
    for (let page = 1; page <= PAGES_MAX; page++) {
      const part = await ask(`${API}/commits?sha=gh-pages&path=update${old ? "-old" : ""}.json&per_page=${PAGE}&page=${page}`);
      if (!Array.isArray(part)) break;
      commits.push(...part);
      if (part.length < PAGE) break;
    }
  } catch (e) {
    failed(e);
    if (commits.length === 0) return null; // the pages that came are shown
  }
  return pastOf(commits, running, own, await tags);
}
