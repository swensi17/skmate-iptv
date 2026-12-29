import { distinctGuides, guideKey } from "@skmate/core";
import { guidesForPlaylist, SHARED_GUIDES } from "@skmate/epg";
import { OLD_TV } from "../platform/oldTv";
import { lightSources, type Settings } from "./settings";

/*
 * Which guides are read, each with a switch of its own (#5979, #6019). A playlist names several in its first line (All
 * playlists: those of every one of them), and they could be neither turned off nor taken away. A guide turned off or
 * deleted is remembered by its address, not by its place in a playlist: the playlist read again does not bring it back.
 */

type Choice = Pick<Settings, "epgAuto" | "epgShared" | "epgSources"> & Partial<Pick<Settings, "epgOff" | "epgGone">>;
type Of = { name: string; url: string } | null;
export interface ListedGuide { id: string; name: string; url: string; own: boolean; on: boolean; fill?: boolean }

const offOf = (s: Choice): readonly string[] => s.epgOff ?? [];
const goneOf = (s: Choice): readonly string[] => s.epgGone ?? [];

function named(s: Choice, of: Of, header: readonly string[]): ListedGuide[] {
  const auto = s.epgAuto && of ? guidesForPlaylist(of.name, of.url, header, s.epgShared).map((g) => ({ id: `auto:${g.url}`, name: g.name, url: g.url, own: false, on: true, ...(g.fill ? { fill: true } : {}) })) : [];
  return distinctGuides([...auto, ...s.epgSources.map((g) => ({ ...g, own: true, on: true }))], (g) => g.url);
}

/** Every guide there is for the playlist, in the order they are read; those deleted are left out. [failed]: an old TV goes on to the next one. */
export function listedGuides(s: Choice, of: Of, header: readonly string[], old = OLD_TV, failed: readonly string[] = []): ListedGuide[] {
  const off = offOf(s), gone = goneOf(s);
  const all = named(s, of, header).filter((g) => g.own || !gone.includes(guideKey(g.url))).map((g) => ({ ...g, on: !off.includes(guideKey(g.url)) }));
  if (!old) return all;
  const light = lightSources(all.filter((g) => !g.own && g.on && !failed.includes(g.url)));
  return all.filter((g) => g.own || !g.on || light.includes(g));
}

/** The deleted ones the playlist names still: what "bring back" would bring. */
export const deletedGuides = (s: Choice, of: Of, header: readonly string[]): string[] =>
  named(s, of, header).filter((g) => !g.own).map((g) => guideKey(g.url)).filter((k) => goneOf(s).includes(k));

const without = (list: readonly string[], keys: readonly string[]): string[] => list.filter((k) => !keys.includes(k));

export function turnGuide(s: Settings, url: string, on: boolean): Settings {
  const key = guideKey(url);
  return { ...s, epgOff: on ? without(offOf(s), [key]) : without(offOf(s), [key]).concat(key) };
}

/** Taken away for good: the viewer's own leaves their list, a playlist's is not shown any more. */
export function deleteGuide(s: Settings, url: string): Settings {
  const key = guideKey(url);
  return { ...s, epgSources: s.epgSources.filter((g) => guideKey(g.url) !== key), epgOff: without(offOf(s), [key]), epgGone: without(goneOf(s), [key]).concat(key) };
}

export function bringBack(s: Settings, keys: readonly string[]): Settings {
  return { ...s, epgOff: without(offOf(s), keys), epgGone: without(goneOf(s), keys) };
}

const isShared = (url: string): boolean => SHARED_GUIDES.some((g) => guideKey(g.url) === guideKey(url));
export const guideOn = (s: Choice, of: Of, header: readonly string[], url: string): boolean =>
  listedGuides(s, of, header).some((g) => g.on && guideKey(g.url) === guideKey(url));

/** A ready guide's switch in the catalogue. It says the truth for one the playlist names too: "off" stood there while it was read. */
export function turnReady(s: Settings, of: Of, header: readonly string[], ready: { name: string; url: string }): Settings {
  const key = guideKey(ready.url), shared = isShared(ready.url);
  if (guideOn(s, of, header, ready.url)) {
    const next = { ...s, epgSources: s.epgSources.filter((g) => guideKey(g.url) !== key), ...(shared ? { epgShared: false } : {}) };
    return guideOn(next, of, header, ready.url) ? turnGuide(next, ready.url, false) : next;
  }
  const next = { ...bringBack(s, [key]), ...(shared ? { epgShared: true } : {}) };
  return guideOn(next, of, header, ready.url) ? next : { ...next, epgSources: [...next.epgSources, { id: `own:${ready.url}`, name: ready.name, url: ready.url }] };
}
