import { useEffect, useMemo, useState } from "preact/hooks";
import type { Movie, Show, VodCategory } from "@skmate/core";
import { focusFirst, Icon, useLayout, VirtualList } from "@skmate/ui";
import { t } from "../i18n";
import type { VodKind, VodSource } from "../state/library";
import type { Progress } from "../state/progress";
import { hueOf, monogram } from "../text";
import { CompactFind } from "./CompactFind";
import { LoadingState } from "./Spinner";
import { SearchEntry } from "./EntryRow";
import "./screens.css";

const PER_ROW = 5;
/** One row of posters (the card's size is in screens.css): two whole rows fit under the toolbar, one under "Continue watching". */
const ROW_H = 428;
const TYPING_PAUSE_MS = 180;
/** Compact: posters are drawn a page at a time as the grid is scrolled (a tablet has 1.3 GB). */
const PAGE = 48;

type Sort = "provider" | "az" | "added" | "rating";
const SORTS: Array<[Sort, "vodSortProvider" | "vodSortAz" | "vodSortAdded" | "vodSortRating"]> = [
  ["provider", "vodSortProvider"], ["az", "vodSortAz"], ["added", "vodSortAdded"], ["rating", "vodSortRating"],
];
type Item = Movie | Show;

/** A poster, else a coloured card with the title's letters (as a channel without a logo). */
export function Poster({ src, name }: { src?: string; name: string }) {
  const [broken, setBroken] = useState<string | null>(null);
  if (src && broken !== src) return <img class="poster-img" src={src} alt="" loading="lazy" decoding="async" onError={() => setBroken(src)} />;
  return <span class="poster-img badge" style={{ "--h": String(hueOf(name)) }} aria-hidden="true">{monogram(name)}</span>;
}

function sorted(items: Item[], sort: Sort): Item[] {
  if (sort === "provider") return items;
  const list = [...items];
  if (sort === "az") list.sort((a, b) => a.name.localeCompare(b.name));
  if (sort === "added") list.sort((a, b) => (b.addedAt ?? 0) - (a.addedAt ?? 0));
  if (sort === "rating") list.sort((a, b) => (b.rating ?? 0) - (a.rating ?? 0));
  return list;
}

/**
 * Films or series, as the Android app lays them out: the categories on the left, the posters on the right, a search
 * and the sort above them, "Continue watching" first. OK on a poster opens its card ([onOpen]).
 */
export function VodView(p: {
  kind: VodKind;
  source: VodSource | null;
  continueRow: Progress[];
  onOpen: (item: Item) => void;
  onContinue: (p: Progress) => void;
  /** Compact only: the Films / Series switch under the heading (the menu has one tab for both). */
  onKind?: ((k: VodKind) => void) | undefined;
}) {
  const [cats, setCats] = useState<VodCategory[]>([]);
  const [cat, setCat] = useState<string | null>(null);
  const [items, setItems] = useState<Item[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [sort, setSort] = useState<Sort>("provider");
  const [query, setQuery] = useState("");
  const [settled, setSettled] = useState("");
  const { compact } = useLayout();
  const [limit, setLimit] = useState(PAGE);
  const [reload, setReload] = useState(0);
  useEffect(() => { const id = setTimeout(() => setSettled(query), TYPING_PAUSE_MS); return () => clearTimeout(id); }, [query]);

  useEffect(() => {
    setCat(null); setCats([]);
    p.source?.categories(p.kind).then(setCats, () => setCats([]));
  }, [p.source, p.kind]);
  useEffect(() => {
    if (!p.source) { setItems([]); return; }
    let live = true;
    setItems(null); setError(null);
    (p.kind === "movie" ? p.source.movies(cat) : p.source.shows(cat)).then(
      (list) => { if (live) setItems(list); },
      (e: unknown) => { if (live) { setItems([]); setError(String(e instanceof Error ? e.message : e)); } },
    );
    return () => { live = false; };
  }, [p.source, p.kind, cat, reload]);
  useEffect(() => { if (!compact) focusFirst(document, "vod-cat-all"); }, [p.kind]);

  const shown = useMemo(() => {
    const q = settled.trim().toLowerCase();
    const list = q ? (items ?? []).filter((i) => i.name.toLowerCase().includes(q)) : items ?? [];
    return sorted(list, sort);
  }, [items, settled, sort]);
  useEffect(() => { setLimit(PAGE); }, [shown]);
  const rows = useMemo(() => {
    const out: Item[][] = [];
    for (let i = 0; i < shown.length; i += PER_ROW) out.push(shown.slice(i, i + PER_ROW));
    return out;
  }, [shown]);
  const resume = cat === null && settled.trim() === "" ? p.continueRow : [];
  const empty = p.kind === "movie"
    ? (settled.trim() ? t("vodNoMoviesFound", { q: settled.trim() }) : t("vodNoMovies"))
    : (settled.trim() ? t("vodNoSeriesFound", { q: settled.trim() }) : t("vodNoSeries"));

  if (compact) {
    const title = t(p.kind === "movie" ? "navMovies" : "navSeries");
    const sortLabel = t((SORTS.find(([k]) => k === sort) ?? SORTS[0] as (typeof SORTS)[number])[1]);
    const nextSort = () => setSort((cur) => (SORTS[(SORTS.findIndex(([k]) => k === cur) + 1) % SORTS.length] as (typeof SORTS)[number])[0]);
    return (
      <div class="screen vod vc">
        <h2 class="vc-title">{title}</h2>
        {p.onKind ? (
          <div class="vc-chips vc-kinds" role="tablist">
            {(["movie", "series"] as const).map((k) => (
              <button type="button" class="vc-chip" key={k} data-focus={`vod-kind-${k}`} role="tab" aria-selected={p.kind === k} aria-pressed={p.kind === k}
                onClick={() => { if (p.kind !== k) p.onKind?.(k); }}>{t(k === "movie" ? "navMovies" : "navSeries")}</button>
            ))}
          </div>
        ) : null}
        <div class="vc-top">
          <div class="vc-find">
            <CompactFind id="vod-search" value={query} placeholder={t("searchTitlesHint")} label={`${t("filterSearch")}: ${title}`} onChange={setQuery} />
            <button type="button" class="vc-sort" data-focus="vod-sort" aria-label={sortLabel} onClick={nextSort}><Icon name="sort" size={22} /><span>{sortLabel}</span></button>
          </div>
          <div class="vc-chips" role="tablist">
            <button type="button" class="vc-chip" data-focus="vod-cat-all" role="tab" aria-selected={cat === null} aria-pressed={cat === null} onClick={() => setCat(null)}>{t(p.kind === "movie" ? "vodAllMovies" : "vodAllSeries")}</button>
            {cats.map((c) => (
              <button type="button" class="vc-chip" key={c.id} data-focus={`vod-cat-${c.id}`} role="tab" aria-selected={cat === c.id} aria-pressed={cat === c.id} onClick={() => setCat(c.id)}>{c.name}</button>
            ))}
          </div>
        </div>
        <div
          class="vc-scroll"
          onScroll={(e) => { const el = e.currentTarget as HTMLElement; if (limit < shown.length && el.scrollHeight - el.scrollTop - el.clientHeight < 900) setLimit((n) => n + PAGE); }}
        >
          {resume.length > 0 ? (
            <div class="vc-cont">
              <div class="vc-sub">{t("vodContinue")}</div>
              <div class="vc-strip">
                {resume.map((r) => (
                  <button type="button" class="vc-card wide" key={`${r.itemId}|${r.episodeId ?? ""}`} data-focus={`vod-cont-${r.itemId}`} onClick={() => p.onContinue(r)}>
                    <span class="vc-img"><Poster src={r.poster} name={r.name} /></span>
                    <span class="vc-name">{r.name}{r.episodeLabel ? ` · ${r.episodeLabel}` : ""}</span>
                    <span class="poster-bar"><span style={{ width: `${Math.round((r.positionMs / Math.max(1, r.durationMs)) * 100)}%` }} /></span>
                  </button>
                ))}
              </div>
            </div>
          ) : null}
          {items === null ? (
            <div class="vc-grid" role="status" aria-label={t("playlistLoading")}>
              {Array.from({ length: 8 }, (_, k) => <div class="vc-sk" key={k} style={{ animationDelay: `${k * 90}ms` }}><i /><b /><b class="s" /></div>)}
            </div>
          ) : shown.length === 0 ? (
            <div class="vc-state">
              <div class="vc-state-t">{error ? t("playlistErrNetwork") : empty}</div>
              {error ? <div class="vc-state-b">{error}</div> : null}
              {error ? <button type="button" class="vc-retry" data-focus="vod-retry" onClick={() => setReload((n) => n + 1)}><Icon name="refresh" size={22} /><span>{t("guideRefresh")}</span></button> : null}
            </div>
          ) : (
            <div class="vc-grid">
              {shown.slice(0, limit).map((it) => (
                <button type="button" class="vc-card" key={it.id} data-focus={`vod-${it.id}`} onClick={() => p.onOpen(it)}>
                  <span class="vc-img"><Poster src={it.poster} name={it.name} /></span>
                  <span class="vc-name">{it.name}</span>
                  <span class="vc-meta">{[it.year, it.rating ? t("vodRating", { r: it.rating.toFixed(1) }) : null].filter(Boolean).join(" · ")}</span>
                </button>
              ))}
            </div>
          )}
        </div>
      </div>
    );
  }

  return (
    <div class="screen vod">
      <h2>{t(p.kind === "movie" ? "navMovies" : "navSeries")}</h2>
      <div class="vod-columns">
        <div class="vod-cats" role="list">
          <button class="row vod-cat" data-focus="vod-cat-all" aria-pressed={cat === null} onClick={() => setCat(null)}>
            <span class="grow">{t(p.kind === "movie" ? "vodAllMovies" : "vodAllSeries")}</span>
          </button>
          {cats.map((c) => (
            <button class="row vod-cat" key={c.id} data-focus={`vod-cat-${c.id}`} aria-pressed={cat === c.id} onClick={() => setCat(c.id)}><span class="grow">{c.name}</span></button>
          ))}
        </div>
        <div class="vod-main">
          <div class="toolbar">
            <SearchEntry id="vod-search" value={query} entryTitle={`${t("filterSearch")}: ${t(p.kind === "movie" ? "navMovies" : "navSeries")}`}
              entryHint={t("searchTitlesHint")} results=".screen.vod .vod-main .vlist"
              count={(q) => (items ?? []).filter((i) => i.name.toLowerCase().includes(q.toLowerCase())).length} onDone={(v) => { setQuery(v); setSettled(v); }} />
            {SORTS.map(([s, label]) => (
              <button class="filter" key={s} data-focus={`vod-sort-${s}`} aria-pressed={sort === s} onClick={() => setSort(s)}>{t(label)}</button>
            ))}
          </div>
          {resume.length > 0 ? (
            <div class="vod-continue">
              <div class="setting-title">{t("vodContinue")}</div>
              <div class="vod-strip">
                {resume.map((r) => (
                  <button class="poster wide" key={`${r.itemId}|${r.episodeId ?? ""}`} data-focus={`vod-cont-${r.itemId}`} onClick={() => p.onContinue(r)}>
                    <Poster src={r.poster} name={r.name} />
                    <span class="poster-name">{r.name}{r.episodeLabel ? ` · ${r.episodeLabel}` : ""}</span>
                    <span class="poster-bar"><span style={{ width: `${Math.round((r.positionMs / r.durationMs) * 100)}%` }} /></span>
                  </button>
                ))}
              </div>
            </div>
          ) : null}
          {items === null ? (
            <LoadingState class="vod-state" title={t("playlistLoading")} />
          ) : rows.length === 0 ? (
            <div class="empty-idle state vod-state">
              <div class="empty-title">{error ? t("playlistErrNetwork") : empty}</div>
              {error ? <div class="empty-hint">{error}</div> : null}
            </div>
          ) : (
            <VirtualList
              key={`${p.kind}|${cat}|${settled}|${sort}`} items={rows} rowHeight={ROW_H} height={resume.length > 0 ? ROW_H : 2 * ROW_H} pageSize={2}
              idOf={(r) => `vod-row-${r[0]?.id ?? ""}`}
              renderRow={(r) => (
                <div class="poster-row">
                  {r.map((it) => (
                    <button class="poster" key={it.id} data-focus={`vod-${it.id}`} onClick={() => p.onOpen(it)}>
                      <Poster src={it.poster} name={it.name} />
                      <span class="poster-name">{it.name}</span>
                      <span class="poster-meta">{[it.year, it.rating ? t("vodRating", { r: it.rating.toFixed(1) }) : null].filter(Boolean).join(" · ")}</span>
                    </button>
                  ))}
                </div>
              )}
            />
          )}
        </div>
      </div>
    </div>
  );
}
