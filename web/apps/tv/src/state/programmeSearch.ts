import { hasArchive, SearchIndex, type Channel } from "@skmate/core";
import type { GuideData, Programme } from "@skmate/epg";

export interface ProgrammeHit { channel: Channel; programme: Programme; rank: number; live: boolean }

interface Entry { channel: Channel; programme: Programme }

/**
 * Search through the programme guide: every programme that has not ended yet, and the ended ones the channel keeps a
 * recording of, of every channel that has a guide,
 * found by title in any layout and with typos (the same index as for channel names). A guide channel shared by
 * several playlist channels (HD and SD of one channel) is reported once, under the first of them.
 */
export class ProgrammeSearch {
  private index: SearchIndex<Entry> | null = null;

  /**
   * Nothing is worked out here: the index (every programme's title normalised) is made at the first search, and once
   * for the guide in memory. Made when the screen opened and again each minute, it cost a pause on an old TV even
   * when nobody searched a programme. What has ended is left out at search time, by the clock of that search.
   */
  constructor(private readonly data: GuideData, private readonly channels: readonly Channel[]) {}

  private list(): Entry[] {
    const firstOf = new Map<string, Channel>();
    for (const c of this.channels) {
      const epg = this.data.links.get(c.id);
      if (epg !== undefined && !firstOf.has(epg)) firstOf.set(epg, c);
    }
    const entries: Entry[] = [];
    // Through [of]: a channel whose guide the viewer moved is found at its own times.
    firstOf.forEach((channel) => {
      for (const programme of this.data.of(channel.id)) entries.push({ channel, programme });
    });
    return entries;
  }

  private entries(): SearchIndex<Entry> {
    return this.index ?? (this.index = new SearchIndex(this.list(), titleOf));
  }

  /**
   * The same answer as [search], worked out in slices with [pause] between them (the index made the first time too):
   * a TV keeps drawing and answering the remote while a week of titles is read. Null when [cancelled].
   */
  async searchSliced(query: string, now: number, pause: () => Promise<void>, cancelled: () => boolean, limit = 200): Promise<ProgrammeHit[] | null> {
    if (!this.index) {
      const built = await SearchIndex.build(this.list(), titleOf, pause, { cancelled });
      if (!built) return null;
      this.index = built;
    }
    const found = await this.index.searchSliced(query, pause, { cancelled });
    return found ? this.rank(found, now, limit) : null;
  }

  /**
   * Programmes that have not ended yet, and the ended ones the channel keeps a recording of. Best title matches first;
   * among equals, what is on now, then what comes soonest, then the recordings, latest first.
   */
  search(query: string, now: number, limit = 200): ProgrammeHit[] {
    return this.rank(this.entries().search(query), now, limit);
  }

  private rank(found: ReadonlyArray<{ item: Entry; rank: number }>, now: number, limit: number): ProgrammeHit[] {
    return found
      .filter((r) => r.item.programme.stop > now || hasArchive(r.item.channel, r.item.programme.start, r.item.programme.stop, now))
      .map((r) => ({ channel: r.item.channel, programme: r.item.programme, rank: r.rank, live: r.item.programme.start <= now && now < r.item.programme.stop }))
      .sort((a, b) => a.rank - b.rank || Number(b.live) - Number(a.live) || order(a.programme, now) - order(b.programme, now))
      .slice(0, limit);
  }
}

const titleOf = (e: Entry): string => e.programme.title;

/** Upcoming soonest first, then the ended ones (recordings), the latest first. */
function order(p: Programme, now: number): number {
  return p.stop > now ? p.start - now : Number.MAX_SAFE_INTEGER / 2 + (now - p.start);
}
