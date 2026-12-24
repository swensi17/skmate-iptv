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
