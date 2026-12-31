import { isAdultCategory, isAdultChannel, type Channel } from "@skmate/core";
import { GuideData, normalizeForEpg, type Programme } from "@skmate/epg";
import { isLogoRef } from "./logoPictures";
import { scoped } from "./scope";

/*
 * What the viewer changed on one channel from its menu (Android: the channel menu's Channel and Guide data groups):
 * another name, its own logo, hidden, the guide of another channel, the guide moved by some minutes. Kept per
 * profile, keyed by the stream address (a name can be changed, and the provider's tvg-id is shared by copies).
 */
const KEY = "skmate.channelEdits.v1";

export interface ChannelEdit {
  name?: string;
  /** An address, "guide" (the logo of the guide's channel) or a kept picture "pic:<id>" (logoPictures.ts). */
  logo?: string;
  hidden?: boolean;
  /** The stream address of the channel whose guide this one shows. */
  epgFrom?: string;
  /** That channel's name in the playlist: found again by it when its address changes. */
  epgWas?: string;
  /** Minutes this channel's guide is moved by, on top of the general shift. */
  shiftMin?: number;
  /** 18+ set by hand from the channel menu: "yes" always adult, "no" never (a name the words took wrongly). */
  adult?: "yes" | "no";
  /** The channel's own name in the playlist when the edit was made: the edit finds it again when its address changes. */
  was?: string;
}
export type ChannelEdits = Record<string, ChannelEdit>;

export const editKey = (c: Pick<Channel, "url" | "id">): string => c.url || c.id;

export function loadEdits(store: Pick<Storage, "getItem"> = localStorage): ChannelEdits {
  try {
    const raw = JSON.parse(store.getItem(scoped(KEY)) ?? "null") as unknown;
    if (!raw || typeof raw !== "object") return {};
    const out: ChannelEdits = {};
    for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
      if (!v || typeof v !== "object") continue;
      const e = v as Record<string, unknown>;
      const clean: ChannelEdit = {};
      if (typeof e.name === "string" && e.name.trim()) clean.name = e.name.trim().slice(0, 120);
      if (typeof e.logo === "string" && (/^https?:\/\//i.test(e.logo) || isLogoRef(e.logo))) clean.logo = e.logo;
      if (e.hidden === true) clean.hidden = true;
      if (typeof e.was === "string" && e.was) clean.was = e.was.slice(0, 200);
      if (typeof e.epgFrom === "string" && e.epgFrom) clean.epgFrom = e.epgFrom;
      if (clean.epgFrom && typeof e.epgWas === "string" && e.epgWas) clean.epgWas = e.epgWas.slice(0, 200);
      if (e.adult === "yes" || e.adult === "no") clean.adult = e.adult;
      if (typeof e.shiftMin === "number" && Number.isFinite(e.shiftMin)) clean.shiftMin = Math.max(-1440, Math.min(1440, Math.round(e.shiftMin)));
      if (Object.keys(clean).length > 0) out[k] = clean;
    }
    return out;
  } catch { return {}; }
}

export function saveEdits(edits: ChannelEdits, store: Pick<Storage, "setItem"> = localStorage): void {
  try { store.setItem(scoped(KEY), JSON.stringify(edits)); } catch { /* kept for this run only */ }
}

/** [edits] with [patch] laid over the channel's own; a field set to undefined (or "") goes back to the playlist's. */
export function patchEdit(edits: ChannelEdits, key: string, patch: ChannelEdit): ChannelEdits {
  const next: ChannelEdit = { ...edits[key] };
  for (const [f, v] of Object.entries(patch) as Array<[keyof ChannelEdit, unknown]>) {
    if (v === undefined || v === "" || v === false) delete next[f]; else (next as Record<string, unknown>)[f] = v;
  }
  const out = { ...edits };
  const kept = Object.keys(next).filter((f) => f !== "was" && f !== "epgWas");
  if (kept.length === 0) delete out[key]; else out[key] = next;
  return out;
}

/**
 * [edits] with every entry whose address is gone from the playlist moved to the channel of the same name, when there
 * is exactly one such channel and it has no edit of its own: a provider that changes a token in its addresses no longer
 * brings hidden channels back or renamed ones to their old names. Only at the same provider: another playlist's channel
 * of that name is another channel. The same object when nothing moved.
 */
const hostOf = (url: string): string => { try { return new URL(url).host; } catch { return ""; } };

export function followEdits(edits: ChannelEdits, channels: readonly Pick<Channel, "url" | "id" | "name">[]): ChannelEdits {
  if (channels.length === 0) return edits;
  let any = false;
  for (const k in edits) if (edits[k]?.was || edits[k]?.epgWas) { any = true; break; }
  if (!any) return edits; // nothing that could follow: a playlist of thousands is not read for it at every start
  const keys = new Set<string>();
  const byName = new Map<string, string[]>();
  for (const c of channels) {
    const k = editKey(c);
    keys.add(k);
    const l = byName.get(c.name); if (l) l.push(k); else byName.set(c.name, [k]);
  }
  /** Where the channel [name] that was at [key] is now; undefined when it is still there, or not to be told for sure. */
  const movedTo = (key: string, name: string | undefined): string | undefined => {
    if (keys.has(key) || !name) return undefined;
    const host = hostOf(key);
    const same = byName.get(name)?.filter((x) => hostOf(x) === host);
    return same && same.length === 1 ? same[0] : undefined;
  };
  let out: ChannelEdits | null = null;
  for (const [k, was] of Object.entries(edits)) {
    // The channel whose guide is shown here may have moved as well.
    const from = was.epgFrom ? movedTo(was.epgFrom, was.epgWas) : undefined;
    const e = from ? { ...was, epgFrom: from } : was;
    if (from) { if (!out) out = { ...edits }; out[k] = e; }
    const to = movedTo(k, e.was);
    if (!to || (out ?? edits)[to]) continue;
    if (!out) out = { ...edits };
    out[to] = e;
    delete out[k];
  }
  return out ?? edits;
}

/** The channels as the viewer set them: renamed, with their own logo; the hidden ones left out (and returned apart). */
export function applyEdits(channels: readonly Channel[], edits: ChannelEdits): { shown: Channel[]; hidden: Channel[] } {
  if (Object.keys(edits).length === 0) return { shown: channels as Channel[], hidden: [] };
  const shown: Channel[] = [];
  const hidden: Channel[] = [];
  for (const c of channels) {
    const e = edits[editKey(c)];
    if (!e) { shown.push(c); continue; }
    const out = e.name || e.logo ? { ...c, ...(e.name && e.name !== c.name ? { name: e.name, ownName: c.name } : {}), ...(!e.logo ? {} : isLogoRef(e.logo) ? { logoPick: e.logo } : { logo: e.logo, ownLogo: true }) } : c;
    (e.hidden ? hidden : shown).push(out);
  }
  return { shown, hidden };
}

/** "НТВ +2", "Первый канал (+4) HD": the network's name and the hours. A plus without a space before it is a name ("Канал+"). */
const COPY = /^(.*\S)\s+\(?\+\s*(\d{1,2})\)?(?=\s|$)/;
const CYRILLIC = /[а-яё]/i;

/** A number up to ten may be spelled out in a name ("One" is read as "1"): it is no word to look for. */
const DIGITS = /^(?:[1-9]|10)$/;
/**
 * Whether a channel's name can be one of the normalised [names] at all: it holds every word of one of them. Normalising a
 * name takes long on an old TV, and doing it for a whole playlist held the remote for a second or two each time the guide
 * changed. Nothing is missed: a normalised name is made only of words the name has.
 */
export function mayBeOneOf(names: ReadonlySet<string>): (name: string) => boolean {
  const words = Array.from(names).map((n) => n.split(" ").filter((w) => !DIGITS.test(w)));
  if (words.some((w) => w.length === 0)) return () => true;
  const longest = new Set(words.map((w) => w.reduce((a, b) => (b.length > a.length ? b : a))));
  const any = new RegExp(Array.from(longest).join("|")); // letters and digits alone, nothing to escape
  return (name) => {
    const low = name.normalize("NFKC").toLowerCase();
    return any.test(low) && words.some((w) => w.every((x) => low.indexOf(x) >= 0));
  };
}

/**
 * The copies of a network for other time zones that no guide has a programme for: each takes the network's own from the
 * same playlist. "+2" goes out two hours EARLIER than Moscow's (94 to 99 programmes of 100 in the guides that have both);
 * a western "+1" goes out later, so only the lists in Cyrillic are read this way.
 */
export function zoneCopies(data: GuideData, channels: readonly Channel[]): Map<string, { epg: string; min: number }> {
  const out = new Map<string, { epg: string; min: number }>();
  const asked: Array<[string, string, number]> = [];
  for (const c of channels) {
    if (c.media || c.name.indexOf("+") < 0) continue;
    const m = COPY.exec(c.name), h = m ? Number(m[2]) : 0;
    if (!m || h < 1 || h > 11 || !CYRILLIC.test(c.name + c.group) || data.stored(c.id)) continue;
    asked.push([c.id, normalizeForEpg(m[1] as string), h]);
  }
  if (asked.length === 0) return out;
  const names = new Set(asked.map((a) => a[1])), base = new Map<string, string>(), may = mayBeOneOf(names);
  for (const c of channels) {
    if (c.media || !may(c.name) || COPY.test(c.name)) continue;
    const n = normalizeForEpg(c.name), epg = names.has(n) && !base.has(n) && data.stored(c.id) ? data.links.get(c.id) : undefined;
    if (epg) base.set(n, epg);
  }
  for (const [id, n, h] of asked) { const epg = base.get(n); if (epg) out.set(id, { epg, min: -60 * h }); }
  return out;
}

/**
 * The guide as the viewer set it: a channel may show another one's guide, and be moved by some minutes. The guide
 * itself is not copied: the same object is seen through these links, so this costs nothing when nothing is set.
 * A channel the viewer moved nothing for follows the playlist's own `tvg-shift`.
 */
export function editGuide(data: GuideData, channels: readonly Channel[], edits: ChannelEdits): GuideData {
  // No edits at all (the usual case): nothing to walk but the playlist's own shifts.
  let any = channels.some((c) => c.guideShiftMin !== undefined);
  for (const _ in edits) { any = true; break; }
  const copies = zoneCopies(data, channels);
  if (!any && copies.size === 0) return data;
  const redirects = new Map<string, string>();
  const shifts = new Map<string, number>();
  const idOf = new Map<string, string>();
  for (const c of channels) idOf.set(editKey(c), c.id);
  for (const c of channels) {
    const e = edits[editKey(c)];
    const copy = e?.epgFrom ? undefined : copies.get(c.id);
    const shift = e?.shiftMin ?? c.guideShiftMin ?? copy?.min;
    if (shift) shifts.set(c.id, shift);
    if (copy) redirects.set(c.id, copy.epg);
    if (e?.epgFrom) { const from = idOf.get(e.epgFrom); const epg = from ? data.links.get(from) : undefined; if (epg) redirects.set(c.id, epg); }
  }
  if (redirects.size === 0 && shifts.size === 0) return data;
  const view = Object.create(data) as GuideData;
  const links = new Map(data.links);
  redirects.forEach((epg, id) => links.set(id, epg));
  Object.defineProperty(view, "links", { value: links });
  if (shifts.size > 0) {
    // The hours asked for are the viewer's; what is stored for them lies as far off as the channel is moved.
    let later = 0, sooner = 0;
    shifts.forEach((s) => { later = Math.max(later, s); sooner = Math.min(sooner, s); });
    Object.defineProperty(view, "need", { value(from: number, to: number) { data.need(from - later * 60_000, to - sooner * 60_000); } });
    Object.defineProperty(view, "loaded", { value: (from: number, to: number) => data.loaded(from - later * 60_000, to - sooner * 60_000) });
    Object.defineProperty(view, "findStored", {
      async value(query: string, limit?: number) {
        const found = await GuideData.prototype.findStored.call(view, query, limit);
        return found.map((f) => {
          const d = (shifts.get(f.channelId) ?? 0) * 60_000;
          return d ? { ...f, programme: { ...f.programme, start: f.programme.start + d, stop: f.programme.stop + d } } : f;
        });
      },
    });
    const moved = new Map<string, { from: Programme[]; to: Programme[] }>();
    Object.defineProperty(view, "of", {
      value(channelId: string): Programme[] {
        const list = GuideData.prototype.of.call(view, channelId);
        const s = shifts.get(channelId);
        if (!s) return list;
        const hit = moved.get(channelId);
        if (hit && hit.from === list) return hit.to;
        const d = s * 60_000;
        const to = list.map((p) => ({ ...p, start: p.start + d, stop: p.stop + d }));
        moved.set(channelId, { from: list, to });
        return to;
      },
    });
    Object.defineProperty(view, "whole", {
      async value(channelId: string): Promise<Programme[]> {
        const d = (shifts.get(channelId) ?? 0) * 60_000;
        const list = await GuideData.prototype.whole.call(view, channelId);
        return d ? list.map((p) => ({ ...p, start: p.start + d, stop: p.stop + d })) : list;
      },
    });
    Object.defineProperty(view, "describe", {
      value(channelId: string, p: Programme) {
        const d = (shifts.get(channelId) ?? 0) * 60_000;
        return GuideData.prototype.describe.call(view, channelId, d ? { ...p, start: p.start - d, stop: p.stop - d } : p);
      },
    });
  }
  return view;
}

/** The furthest a channel's guide is moved later, in minutes: what is on there now is that much further back in the guide kept. */
export function laterShift(edits: ChannelEdits, channels: readonly Channel[] = []): number {
  let most = 0;
  for (const c of channels) if (c.guideShiftMin !== undefined) most = Math.max(most, c.guideShiftMin);
  for (const k in edits) most = Math.max(most, edits[k]?.shiftMin ?? 0);
  return most;
}

/** Whether a channel is for adults: as set by hand from its menu, else by the words of its group and its name (parental.ts). */
export function isAdultFor(c: Pick<Channel, "url" | "id" | "group" | "name">, edits: ChannelEdits): boolean {
  const mark = edits[editKey(c)]?.adult;
  if (mark === "yes") return true;
  if (mark === "no") return false;
  return isAdultCategory(c.group) || isAdultChannel(c.name);
}
