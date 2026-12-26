import { useEffect, useMemo, useRef, useState } from "preact/hooks";
import type { Channel, Movie, Show } from "@skmate/core";
import type { VodSource } from "./library";
import {
  answerKey, cinemaCard, cinemaCategories, cinemaItems, loadAnswers, lookupTitle, saveAnswers,
  type CinemaCard, type CinemaItem, type ShowAnswer,
} from "./cinema";
import { lookupCinema, type ArtSettings } from "./tmdb";

/** The first question waits for the start to settle; then one every few seconds, never a burst. */
const START_MS = 8_000;
/** 40 a minute at most: within the shared key's allowance (tmdb.ts spend). */
const GAP_MS = 1_500;
/** The allowance spent or the network down: tried again this much later. */
const RETRY_MS = 10 * 60_000;
/** The screens are drawn anew after this many answers (and at the end), not after each. */
const BATCH = 12;

const store = (): Storage | null => (typeof localStorage !== "undefined" ? localStorage : null);

/**
 * The cinema channels of a playlist without films or series of its own, as the Films and Series screens (cinema.ts).
 * TMDB is asked in the background, one title at a time; what it says is kept for a month. While [hold] (the viewer is
 * on Films or Series) the cards stay as they are, the new answers waiting, so a list never changes under the remote.
 */
export function useCinema(channels: readonly Channel[], s: Pick<ArtSettings, "metadataOn" | "tmdbKey" | "tmdbLanguage">, on: boolean, hold: boolean):
  { source: VodSource | null; has: { movies: boolean; series: boolean }; channelOf: (card: unknown) => { channel: Channel; list: Channel[] } | null } {
  const answers = useRef<Map<string, ShowAnswer> | null>(null);
  answers.current ??= loadAnswers(store());
  const [version, setVersion] = useState(0);
  const waiting = useRef(false);
  const holdRef = useRef(hold);
  holdRef.current = hold;
  const bump = () => { if (holdRef.current) waiting.current = true; else setVersion((v) => v + 1); };
  useEffect(() => { if (!hold && waiting.current) { waiting.current = false; setVersion((v) => v + 1); } }, [hold]);

  const known = (title: string) => answers.current?.get(answerKey(title));
  const items = useMemo(() => (on ? cinemaItems(channels, known) : []), [channels, on, version]);

  // The titles TMDB has not answered yet, asked one after another.
  const asking = useMemo(() => {
    const seen = new Set<string>();
    const out: Array<{ title: string; year: number | null }> = [];
    for (const i of items) {
      const t = lookupTitle(i);
      if (!t) continue;
      const k = `${answerKey(t)}|${i.year ?? ""}`;
      if (seen.has(k) || answers.current?.has(answerKey(t))) continue;
      seen.add(k);
      out.push({ title: t, year: i.year });
    }
    return out;
  }, [items]);

  useEffect(() => {
    if (!on || !s.metadataOn || asking.length === 0) return;
    let live = true;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let at = 0, fresh = 0;
    const finish = () => { if (fresh > 0) { saveAnswers(store(), answers.current as Map<string, ShowAnswer>); bump(); fresh = 0; } };
    const next = async () => {
      if (!live) return;
      const q = asking[at];
      if (!q) { finish(); return; }
      const r = await lookupCinema(q.title, q.year, s);
      if (!live) return;
      if (r === undefined) { finish(); timer = setTimeout(() => void next(), RETRY_MS); return; }
      answers.current?.set(answerKey(q.title), { at: Date.now(), type: r?.type ?? (q.year !== null ? "movie" : "tv"), poster: r?.poster ?? null, year: r?.year ?? null, plot: r?.plot ?? null, name: r?.name ?? null, animation: r?.animation ?? false });
      at++; fresh++;
      if (fresh >= BATCH) finish();
      timer = setTimeout(() => void next(), GAP_MS);
    };
    timer = setTimeout(() => void next(), START_MS);
    return () => { live = false; clearTimeout(timer); finish(); };
  }, [asking, on, s.metadataOn, s.tmdbKey, s.tmdbLanguage]);

  return useMemo(() => {
    // Only the films and shows TMDB found, each with its poster: a channel without one is not a film to pick here.
    const answerOf = (i: CinemaItem) => { const q = lookupTitle(i); return q ? known(q) : undefined; };
    const shown = items.filter((i) => !!answerOf(i)?.poster);
    if (!on || shown.length === 0) return { source: null, has: { movies: false, series: false }, channelOf: () => null };
    const cards = new Map<string, { card: CinemaCard; item: CinemaItem }>();
    const of = (kind: "movie" | "series") => shown.filter((i) => i.kind === kind).map((i) => {
      const card = cinemaCard(i, answerOf(i));
      cards.set(card.id, { card, item: i });
      return card;
    });
    const movies = of("movie");
    const shows = of("series");
    const inCat = <T extends { category: string }>(list: T[], cat: string | null) => (cat === null ? list : list.filter((x) => x.category === cat));
    const source: VodSource = {
      categories: async (kind) => cinemaCategories(shown, kind === "movie" ? "movie" : "series"),
      movies: async (cat) => inCat(movies, cat) as Movie[],
      shows: async (cat) => inCat(shows, cat) as Show[],
      episodes: async () => [],
    };
    const channelOf = (card: unknown) => {
      const id = (card as { id?: string } | null)?.id;
      const hit = id ? cards.get(id) : undefined;
      if (!hit) return null;
      // Zapping goes through the cards of the same section, in their order.
      const list = shown.filter((i) => i.kind === hit.item.kind).map((i) => i.channel);
      return { channel: hit.item.channel, list };
    };
    return { source, has: { movies: movies.length > 0, series: shows.length > 0 }, channelOf };
  }, [items, on]);
}
