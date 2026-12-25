import { archiveUrl, type Channel } from "@skmate/core";
import type { Programme } from "@skmate/epg";

/*
 * What the channel's programme lists for a span of days. A provider keeps its archive for a week while the guide often
 * has two or three days of it (#4469): the hours nobody described are listed as well, an hour each, so the archive can
 * still be watched and the list has no hole the cursor stops at.
 */

const HOUR = 3_600_000;
const DAY = 24 * HOUR;
/** A piece shorter than this goes with the one beside it. */
const CRUMB = 15 * 60_000;

/** The next full hour after [ms] by the TV's clock (a zone may be half an hour off UTC). */
function nextHour(ms: number): number { const d = new Date(ms); d.setMinutes(60, 0, 0); return d.getTime(); }

/**
 * The programmes of [items] that reach into [from]..[to], one per start: a guide that lists a channel twice gives each
 * start two programmes, and the cursor, kept by the start, could not step over the pair.
 */
export function windowOf(items: readonly Programme[], from: number, to: number): Programme[] {
  const out: Programme[] = [];
  for (const p of items) {
    if (p.stop <= from || p.start >= to || p.stop <= p.start) continue;
    if (out.length > 0 && (out[out.length - 1] as Programme).start === p.start) continue;
    out.push(p);
  }
  return out;
}

/**
 * [list] (in time order) with every stretch of [from]..[to] of an hour and more it says nothing about cut into hours
 * named [title]; an hour [read] does not vouch for is left out.
 */
export function withHours(list: readonly Programme[], from: number, to: number, title: string, read: (from: number, to: number) => boolean = () => true): Programme[] {
  const out: Programme[] = [];
  let at = from;
  const fill = (until: number) => {
    if (until - at < HOUR) return;
    for (let s = at; s < until;) {
      let e = nextHour(s);
      if (e - s < CRUMB) e = nextHour(e);
      if (until - e < CRUMB) e = until;
      if (read(s, e)) out.push({ start: s, stop: e, title });
      s = e;
    }
  };
  for (const p of list) {
    fill(Math.min(p.start, to));
    out.push(p);
    at = Math.max(at, p.stop);
  }
  fill(to);
  return out;
}

/** The days back [c]'s archive reaches, a week at most. */
export const archiveDays = (c: Channel): number => Math.max(0, Math.min(7, c.catchupDays ?? 0));

/**
 * What [c]'s list shows for [from]..[to]: its programmes, and for the hours its archive has and the guide does not,
 * an hour each named [title]. [read]: the guide has been read for these hours; those still on their way are no holes,
 * and the others stay meanwhile (all of them gone for a moment, a held ▲ lost its place).
 */
export function archiveLines(c: Channel, items: readonly Programme[], from: number, to: number, now: number, read: (from: number, to: number) => boolean, title: string): Programme[] {
  const kept = windowOf(items, from, to);
  if (archiveDays(c) === 0 || archiveUrl(c, now - 2 * HOUR, now - HOUR) === null) return kept;
  // The oldest hour the archive has is about to go: the list starts at the next full one.
  const oldest = nextHour(now - archiveDays(c) * DAY);
  return withHours(kept, Math.max(from, oldest), Math.min(to, now), title, read);
}

/** Whether [c] has a programme column to walk into: its guide, or the hours of its archive when the guide has nothing (#4747). */
export const hasLines = (c: Channel, items: readonly Programme[]): boolean =>
  items.length > 0 || (archiveDays(c) > 0 && archiveUrl(c, Date.now() - 2 * HOUR, Date.now() - HOUR) !== null);
