import { groupsOf, type Channel } from "@skmate/core";
import type { DrmCategory, DrmChannel, DrmData } from "@skmate/drm";
import type { GuideData } from "@skmate/epg";
import { loadCategories } from "../state/categories";
import type { Settings } from "../state/settings";
import { withoutHidden } from "../state/categories";
import { categoryList, channelsOf } from "../views/LiveView";
import { logoOf } from "../views/logoPick";

/** What the app has at hand for the design: its own lists, never copies kept elsewhere. */
export interface WebState {
  channels: readonly Channel[];
  favorites: ReadonlySet<string>;
  recents: readonly Channel[];
  playlists: ReadonlyArray<{ id: string; name: string }>;
  activeId: string | null;
  loading: boolean;
  error?: string;
  guide: GuideData;
  settings: Settings;
}

/** A channel for the design. The logo is looked up only for the rows on the screen. */
class Item implements DrmChannel {
  readonly id: string;
  readonly name: string;
  readonly days: number;
  constructor(private readonly c: Channel, private readonly state: () => WebState) {
    this.id = c.id; this.name = c.name; this.days = c.catchupDays ?? 0;
  }
  get logo(): string | undefined { const s = this.state(); return logoOf(this.c, s.guide, s.settings.logoSource); }
}

/** The channels and the categories as the design reads them; each part is made again only when its own source changed. */
export function dataMaker(state: () => WebState): () => DrmData {
  let of: readonly Channel[] | null = null;
  let items: Item[] = [];
  let at = new Map<Channel, number>();
  let last: { s: WebState; data: DrmData } | null = null;
  const places = (list: readonly Channel[]): number[] => {
    const out: number[] = [];
    for (let i = 0; i < list.length; i++) { const n = at.get(list[i] as Channel); if (n !== undefined) out.push(n); }
    return out;
  };
  return () => {
    const s = state();
    if (last) {
      const o = last.s;
      if (o.channels === s.channels && o.favorites === s.favorites && o.recents === s.recents && o.playlists === s.playlists && o.activeId === s.activeId && o.loading === s.loading && o.error === s.error && o.settings === s.settings) return last.data;
    }
    if (of !== s.channels) {
      of = s.channels;
      items = s.channels.map((c) => new Item(c, state));
      at = new Map();
      s.channels.forEach((c, i) => { at.set(c, i); });
    }
    const groups = groupsOf(s.channels as Channel[]);
    const cats = loadCategories(s.activeId);
    const shown = withoutHidden(s.channels, groups, cats);
    const archived = shown.filter((c) => (c.catchupDays ?? 0) > 0).length;
    const categories: DrmCategory[] = categoryList(shown, 0, s.recents.length, s.settings.interests, cats, { groups, archived }, s.settings).map((g) => ({
      key: g.key, label: g.label,
      items: g.key === "~all" ? (shown.length === s.channels.length ? null : places(shown)) : places(channelsOf(g.key, g.key === "~archive" ? shown : s.channels, s.favorites, s.recents) ?? []),
    }));
    const data: DrmData = {
      channels: items, categories, all: shown.length === s.channels.length ? null : places(shown), loading: s.loading, error: s.error,
      playlists: s.playlists.map((p) => ({ id: p.id, name: p.name, active: p.id === s.activeId })),
    };
    last = { s, data };
    return data;
  };
}
