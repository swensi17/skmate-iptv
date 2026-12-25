import { archiveUrl, startOverUrl, type Channel } from "@skmate/core";
import type { Programme } from "@skmate/epg";
import { openedAt } from "../views/archiveSeek";
import { SCRUB_FROM } from "./archiveResume";

/** The programme on [list] at [at], and the one after it. */
export function programmeAt(list: readonly Programme[], at: number): { now: Programme | null; next: Programme | null } {
  const i = list.findIndex((x) => x.start <= at && at < x.stop);
  if (i >= 0) return { now: list[i] as Programme, next: list[i + 1] ?? null };
  return { now: null, next: list.find((x) => x.start > at) ?? null };
}

/**
 * What a recording shows at [at]: the guide's programme, or while the guide in memory does not reach that far back, the
 * one that was opened ([opened]). What follows is told only with every hour up to it read: the first programme that
 * happened to be in memory, hours or days later, stood there as the next one (#4747).
 */
export function recordedAt(list: readonly Programme[], at: number, opened: Programme, own: string, loaded: (from: number, to: number) => boolean): { now: Programme | null; next: Programme | null } {
  const found = programmeAt(list, at);
  const now = found.now ?? (opened.start <= at && at < opened.stop && opened.title !== own ? opened : null);
  return { now, next: found.next && loaded(at, found.next.start) ? found.next : null };
}

/** The archive address that starts at [at]: the programme on air from there (startOverUrl), or a past one. */
export function scrubUrl(channel: Channel, list: readonly Programme[], at: number, now: number): { url: string; programme: Programme } | null {
  const p = programmeAt(list, at).now ?? { start: at, stop: Math.min(now, at + 3_600_000), title: channel.name };
  const url = p.stop > now ? startOverUrl(channel, at, p.stop, now) : archiveUrl(channel, at, p.stop, now);
  return url ? { url, programme: p } : null;
}

/** A recording the viewer stepped out of (to the channel list, to another channel for a look): [at] is its moment. */
export interface LeftArchive { channel: Channel; at: number; programme: Programme; url: string }

/** The way back into [channel]'s recording at [at]; null when the provider no longer keeps that moment. */
export function leftArchive(channel: Channel, list: readonly Programme[], at: number, now: number = Date.now()): LeftArchive | null {
  const found = scrubUrl(channel, list, at, now);
  if (!found) return null;
  SCRUB_FROM.set(found.url, openedAt(found.url, at)); // the player counts its place from here
  return { channel, at, ...found };
}
