import type { Channel, Movie, Show } from "@skmate/core";
import { t, type Key } from "../i18n";
import type { ProgrammeHit } from "../state/programmeSearch";

export type Kind = "live" | "tv" | "movies" | "series";
export const KIND_LABEL: Record<Kind, Key> = { live: "gssLiveTv", tv: "gssOnTv", movies: "gssMovies", series: "gssSeries" };
/** Channels shown under "Live TV" while every kind is on; the rest are one tap away. */
export const GROUP_CAP = 6;

export type Entry =
  | { k: "head"; key: string; text: string }
  | { k: "ch"; key: string; channel: Channel }
  | { k: "pr"; key: string; hit: ProgrammeHit }
  | { k: "mv"; key: string; movie: Movie }
  | { k: "se"; key: string; show: Show }
  | { k: "all"; key: string; kind: Kind; count: number };

/** What each kind found for [q]; null = not known yet. */
export interface Found { q: string; live: Channel[] | null; tv: ProgrammeHit[] | null; movies: Movie[] | null; series: Show[] | null }
/** The rows of the list for what was found: headers, and with every kind on at most [GROUP_CAP] channels and a button for the rest. */
export function entriesOf(found: Found, kinds: ReadonlySet<Kind>): Entry[] {
  const on = (k: Kind) => kinds.size === 0 || kinds.has(k);
  const grouped = kinds.size !== 1;
  const out: Entry[] = [];
  const head = (k: Kind, n: number) => { if (grouped) out.push({ k: "head", key: `h-${k}`, text: `${t(KIND_LABEL[k]).toLocaleUpperCase()} · ${n}` }); };
  const live = on("live") ? found.live ?? [] : [];
  if (live.length > 0) {
    head("live", live.length);
    const cap = grouped && live.length > GROUP_CAP;
    (cap ? live.slice(0, GROUP_CAP) : live).forEach((c) => out.push({ k: "ch", key: `c${c.id}`, channel: c }));
    if (cap) out.push({ k: "all", key: "all-live", kind: "live", count: live.length });
  }
  const tv = on("tv") ? found.tv ?? [] : [];
  if (tv.length > 0) { head("tv", tv.length); tv.forEach((h) => out.push({ k: "pr", key: `p${h.channel.id}-${h.programme.start}`, hit: h })); }
  const movies = on("movies") ? found.movies ?? [] : [];
  if (movies.length > 0) { head("movies", movies.length); movies.forEach((m) => out.push({ k: "mv", key: `m${m.id}`, movie: m })); }
  const series = on("series") ? found.series ?? [] : [];
  if (series.length > 0) { head("series", series.length); series.forEach((s) => out.push({ k: "se", key: `s${s.id}`, show: s })); }
  return out;
}

