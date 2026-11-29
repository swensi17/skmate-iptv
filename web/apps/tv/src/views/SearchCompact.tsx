import { useContext, useEffect, useMemo, useRef, useState } from "preact/hooks";
import type { Channel, Movie, Show } from "@skmate/core";
import { Icon, isBack } from "@skmate/ui";
import { t, type Key } from "../i18n";
import { GuideContext } from "../state/GuideContext";
import type { VodSource } from "../state/library";
import { programmeAt } from "../state/guideGrid";
import type { ProgrammeHit } from "../state/programmeSearch";
import { loadQueries, pushQuery, saveQueries } from "../state/recentQueries";
import { capitalize } from "../text";
import { clock } from "../time";
import { channelIndexOf, namedIndexOf, playableOf, programmeIndexOf, rankProgrammes, searchSharded, warm } from "./searchEngine";
import type { SearchProps } from "./SearchView";
import { entriesOf, KIND_LABEL, type Entry, type Found, type Kind } from "./searchEntries";
import "./search.css";

/*
 * Search on a tablet or a phone (compact layout): one full-screen page. A real text field on top (the soft keyboard opens at once),
 * the kinds (Live TV, TV shows, Movies, Series) as chips under it, then the found channels, programmes, films and series as
 * grouped rows; a tap on a row plays or opens it. Before anything is typed: the recent searches as chips. What is typed is searched
 * 220 ms after the last key, in slices (searchEngine.ts), and only a page of rows is drawn at a time, more as the list is scrolled.
 */

const KINDS: Kind[] = ["live", "tv", "movies", "series"];

export const DEBOUNCE_MS = 220;
export const MIN_CHARS = 2;
/** Rows drawn at first and added each time the list nears its end. */
export const PAGE = 30;
const RECENT_SHOWN = 8;

interface Searched { q: string; live: Channel[] | null; tv: ProgrammeHit[] | null }
interface VodSearched { q: string; movies: Movie[] | null; series: Show[] | null }
const NOTHING: Searched = { q: "", live: null, tv: null };
const NO_VOD: VodSearched = { q: "", movies: null, series: null };

// The search outlives the screen while the app runs: back from a channel, the query, the kinds and the place in the list are as they were.
let saved = { query: "", kinds: [] as Kind[], top: 0 };
const vodCache = new WeakMap<VodSource, Promise<{ movies: Movie[]; shows: Show[] }>>();

export function SearchCompact({ channels, onOpen, vod, onOpenVod }: SearchProps) {
  const { data, now } = useContext(GuideContext);
  const [query, setQuery] = useState(saved.query);
  const [settled, setSettled] = useState(saved.query);
  const [kinds, setKinds] = useState<ReadonlySet<Kind>>(new Set(saved.kinds));
  const [recent, setRecent] = useState<string[]>(loadQueries);
  const [found, setFound] = useState<Searched>(NOTHING);
  const [vodFound, setVodFound] = useState<VodSearched>(NO_VOD);
  const [limit, setLimit] = useState(PAGE);
  const [library, setLibrary] = useState<{ movies: Movie[]; shows: Show[] } | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const body = useRef<HTMLDivElement>(null);
  const lastTop = useRef(0);
  const fullH = useRef(typeof window === "undefined" ? 0 : window.innerHeight);

  const q = settled.trim();
  const searching = q.length >= MIN_CHARS;
  // The latest figures for the callbacks that live longer than a render.
  const live = useRef({ now, query });
  live.current = { now, query };

  // Typing: the page answers 220 ms after the last key; emptying the field answers at once.
  useEffect(() => {
    if (query.trim() === "") { setSettled(""); return; }
    const id = setTimeout(() => setSettled(query), DEBOUNCE_MS);
    return () => clearTimeout(id);
  }, [query]);
  useEffect(() => { saved = { ...saved, query: settled, kinds: Array.from(kinds) }; }, [settled, kinds]);

  // The soft keyboard opens with the page (not when coming back to a search that has results to browse).
  useEffect(() => {
    if (saved.query) { if (saved.top > 0) requestAnimationFrame(() => { if (body.current) body.current.scrollTop = saved.top; }); return; }
    const id = setTimeout(() => input.current?.focus(), 60);
    return () => clearTimeout(id);
  }, []);
  useEffect(() => () => { saved.top = body.current?.scrollTop ?? 0; }, []);

  // Back, one step: close the keyboard, then clear the search, then leave (the app's own Back).
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!isBack(e) || document.querySelector("[data-modal]")) return;
      const typing = document.activeElement === input.current;
      if (typing && e.key === "Backspace") return;
      fullH.current = Math.max(fullH.current, window.innerHeight);
      const keyboardUp = window.innerHeight < fullH.current * 0.85;
      if (typing && keyboardUp) { e.preventDefault(); e.stopImmediatePropagation(); input.current?.blur(); return; }
      if (live.current.query.trim() !== "") {
        e.preventDefault(); e.stopImmediatePropagation();
        input.current?.blur();
        setQuery(""); setSettled(""); setKinds(new Set());
      }
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, []);

  // Films and series are fetched once, the first time something is searched.
  useEffect(() => {
    if (!searching || !vod || library) return;
    let alive = true;
    let job = vodCache.get(vod);
    if (!job) {
      job = Promise.all([vod.movies(null).catch(() => [] as Movie[]), vod.shows(null).catch(() => [] as Show[])]).then(([movies, shows]) => ({ movies, shows }));
      vodCache.set(vod, job);
    }
    void job.then((lib) => { if (alive) setLibrary(lib); }, () => undefined);
    return () => { alive = false; };
  }, [searching, vod]);

  // The channel names are indexed in the background soon after the page opens, so the first query does not wait for it.
  useEffect(() => {
    let stale = false;
    const id = setTimeout(() => { void warm(channelIndexOf(channels), () => stale); }, 250);
    return () => { stale = true; clearTimeout(id); };
  }, [channels]);

  // The search itself: channels first, then the guide, each as soon as it is ready; a newer query cancels it.
  useEffect(() => {
    if (!searching) { setFound(NOTHING); return; }
    let stale = false;
    const isStale = () => stale;
    void (async () => {
      const liveHits = await searchSharded(channelIndexOf(channels), q, isStale);
      if (liveHits === null) return;
      setFound({ q, live: liveHits.map((h) => h.item), tv: null });
      const tvHits = await searchSharded(programmeIndexOf(data, channels, live.current.now), q, isStale);
      if (tvHits === null) return;
      setFound((f) => (f.q === q ? { ...f, tv: rankProgrammes(tvHits, live.current.now) } : f));
    })();
    return () => { stale = true; };
  }, [q, searching, channels, data]);
  // Films and series, once they are fetched.
  useEffect(() => {
    if (!searching) { setVodFound(NO_VOD); return; }
    if (!vod) { setVodFound({ q, movies: [], series: [] }); return; }
    if (!library) return;
    let stale = false;
    const isStale = () => stale;
    void (async () => {
      const movieHits = await searchSharded(namedIndexOf(library.movies), q, isStale);
      if (movieHits === null) return;
      setVodFound({ q, movies: movieHits.slice(0, 200).map((h) => h.item), series: null });
      const showHits = await searchSharded(namedIndexOf(library.shows), q, isStale);
      if (showHits === null) return;
      setVodFound((f) => (f.q === q ? { ...f, series: showHits.slice(0, 200).map((h) => h.item) } : f));
    })();
    return () => { stale = true; };
  }, [q, searching, library, vod]);

  // One picture of what is known for the query now: a kind that has not answered yet is null.
  const merged: Found = useMemo(() => ({
    q,
    live: found.q === q ? found.live : null,
    tv: found.q === q ? found.tv : null,
    movies: vodFound.q === q ? vodFound.movies : null,
    series: vodFound.q === q ? vodFound.series : null,
  }), [found, vodFound, q]);

  // While a newer query is being answered the last answer stays on the page (no blank flash on every pause in typing).
  const good = useRef<Found>(merged);
  if (!searching) good.current = merged; else if (merged.live !== null) good.current = merged;
  const view = merged.live !== null || !searching ? merged : good.current;
  const entries = useMemo(() => (searching ? entriesOf(view, kinds) : []), [view, kinds, searching]);
  useEffect(() => { setLimit(PAGE); if (body.current) body.current.scrollTop = 0; }, [q, kinds]);

  const countOf = (k: Kind): string => {
    const list = k === "live" ? view.live : k === "tv" ? view.tv : k === "movies" ? view.movies : view.series;
    return list ? String(list.length) : "…";
  };
  const pending = merged.live === null || merged.tv === null || merged.movies === null || merged.series === null;
  const total = entries.filter((e) => e.k !== "head" && e.k !== "all").length;

  const remember = () => {
    const word = live.current.query.trim();
    if (word.length < MIN_CHARS) return;
    const next = pushQuery(recent, word);
    setRecent(next);
    saveQueries(next);
  };
  const goTo = (e: Entry) => {
    remember();
    input.current?.blur();
    saved.top = body.current?.scrollTop ?? 0;
    if (e.k === "ch" || e.k === "pr") onOpen(e.k === "ch" ? e.channel : e.hit.channel, playableOf(view.live ?? [], view.tv ?? []));
    else if (e.k === "mv") onOpenVod?.(e.movie, "movie");
    else if (e.k === "se") onOpenVod?.(e.show, "series");
  };
  const toggleKind = (k: Kind) => {
    const next = new Set(kinds);
    if (next.has(k)) next.delete(k); else next.add(k);
    setKinds(next);
  };
  const clearField = () => {
    setQuery(""); setSettled(""); setKinds(new Set());
    input.current?.focus();
  };

  // A finger on the list closes the keyboard; near the end of the list another page of rows is drawn.
  const onScroll = () => {
    const box = body.current;
    if (!box) return;
    const moved = Math.abs(box.scrollTop - lastTop.current);
    lastTop.current = box.scrollTop;
    if (moved > 6 && document.activeElement === input.current && document.documentElement.dataset.input === "touch") input.current?.blur();
    if (limit < entries.length && box.scrollHeight - box.scrollTop - box.clientHeight < 600) setLimit((n) => n + PAGE);
  };

  const shown = entries.slice(0, limit);
  return (
    <div class={`scs${searching ? " results" : ""}`}>
      <div class="scs-bar">
        <label class="scs-field">
          <Icon name="search" size={22} />
          <input
            ref={input} class="scs-input" type="text" inputMode="text" enterKeyHint="search" autocomplete="off" autocorrect="off"
            autocapitalize="off" spellcheck={false} placeholder={t("gssFieldHint")} aria-label={t("gssSearchTitle")} value={query} data-focus="sr-field"
            onInput={(e) => setQuery((e.currentTarget as HTMLInputElement).value)}
            onKeyDown={(e) => {
              if (e.key === "Enter" || e.keyCode === 13) {
                e.preventDefault();
                setSettled(query);
                remember();
                input.current?.blur();
              }
            }}
          />
        </label>
        {query ? (
          <button class="st-focusable scs-clear" data-focus="sr-reset" aria-label={t("searchReset")} onClick={clearField}><Icon name="close" size={24} /></button>
        ) : null}
      </div>

      {searching ? (
        <div class="scs-kinds" role="group">
          {KINDS.map((k) => (
            <button key={k} class={`st-focusable scs-kind${kinds.has(k) ? " on" : ""}`} data-focus={`sr-k-${k}`} aria-pressed={kinds.has(k)} onClick={() => toggleKind(k)}>
              <span class="scs-kind-l">{t(KIND_LABEL[k])}</span><span class="scs-kind-n">{countOf(k)}</span>
            </button>
          ))}
        </div>
      ) : null}

      <div class="scs-body" ref={body} onScroll={onScroll}>
        {!searching ? (
          recent.length > 0 ? (
            <div class="scs-recent">
              <div class="scs-group">{t("gssRecent").toLocaleUpperCase()}</div>
              <div class="scs-chips">
                {recent.slice(0, RECENT_SHOWN).map((term, i) => (
                  <button key={term} class="st-focusable scs-chip" data-focus={`sr-recent-${i}`} onClick={() => { setQuery(term); setSettled(term); input.current?.blur(); }}>
                    <Icon name="history" size={20} /><span>{term}</span>
                  </button>
                ))}
              </div>
              <button class="st-focusable scs-wipe" data-focus="sr-clear" onClick={() => { setRecent([]); saveQueries([]); }}>
                <Icon name="trash" size={20} /><span>{t("gssClearRecent")}</span>
              </button>
            </div>
          ) : (
            <div class="scs-hint"><Icon name="search" size={48} /><div>{t("gssFieldHint")}</div></div>
          )
        ) : total === 0 ? (
          pending ? (
            <div class="scs-busy"><div>{t("gssSearching")}</div><span class="scs-sweep"><i /></span></div>
          ) : (
            <div class="scs-none">
              <div class="scs-none-t">{t("gssNothingFound", { q })}</div>
              <div class="scs-none-b">{t("gssNothingFoundBody")}</div>
            </div>
          )
        ) : (
          <>
            {shown.map((e, i) => (
              <Row key={e.key} entry={e} first={i === 0} now={now} data={data} channels={channels}
                onOpen={() => goTo(e)} onAll={(k) => setKinds(new Set<Kind>([k]))} />
            ))}
            {pending ? <div class="scs-more"><span class="scs-sweep"><i /></span></div> : null}
          </>
        )}
      </div>
    </div>
  );
}

function Plate({ src, icon }: { src?: string | undefined; icon: "live_tv" | "movies" | "series" }) {
  const [broken, setBroken] = useState(false);
  return src && !broken ? <img src={src} alt="" loading="lazy" decoding="async" onError={() => setBroken(true)} /> : <Icon name={icon} size={icon === "live_tv" ? 32 : 22} />;
}

/** A result row (a head, a channel, a programme, a film or a series): 64 high, the plate or poster, the title and a line under it. */
function Row(p: { entry: Entry; first: boolean; now: number; data: import("@skmate/epg").GuideData; channels: readonly Channel[]; onOpen: () => void; onAll: (k: Kind) => void }) {
  const e = p.entry;
  if (e.k === "head") return <div class={`scs-group${p.first ? " first" : ""}`}>{e.text}</div>;
  if (e.k === "all") {
    return (
      <button class="st-focusable scs-all" data-focus={`sr-${e.key}`} onClick={() => p.onAll(e.kind)}>
        <Icon name="list" size={20} /><span>{t("gssAllChannels", { n: e.count })}</span>
      </button>
    );
  }
  let title = "";
  let line = "";
  let lead = null;
  if (e.k === "ch") {
    const c = e.channel;
    const nowOn = programmeAt(p.data.of(c.id), p.now);
    title = c.name;
    line = [c.group ? capitalize(c.group) : null, nowOn && p.now < nowOn.stop ? nowOn.title : null].filter((x) => !!x).join(" · ");
    lead = <span class="scs-plate"><Plate src={c.logo ?? p.data.logoOf(c.id)} icon="live_tv" /></span>;
  } else if (e.k === "pr") {
    const { channel: c, programme: pr } = e.hit;
    title = pr.title;
    line = `${c.name} · ${t("gssTimeRange", { a: clock(pr.start), b: clock(pr.stop) })}`;
    lead = <span class="scs-plate"><Plate src={c.logo ?? p.data.logoOf(c.id)} icon="live_tv" /></span>;
  } else {
    const item = e.k === "mv" ? e.movie : e.show;
    title = item.name;
    line = [item.year ? String(item.year) : null, item.rating && item.rating > 0 ? `★ ${item.rating.toFixed(1)}` : null].filter((x) => !!x).join(" · ");
    lead = <span class="scs-poster"><Plate src={item.poster} icon={e.k === "mv" ? "movies" : "series"} /></span>;
  }
  return (
    <button class="st-focusable scs-row" data-focus={`sr-${e.key}`} onClick={p.onOpen}>
      {lead}
      <span class="scs-row-b"><span class="scs-row-t">{title}</span>{line ? <span class="scs-row-l">{line}</span> : null}</span>
    </button>
  );
}

