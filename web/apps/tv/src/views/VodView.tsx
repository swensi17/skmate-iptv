import { lookedAt, nameAndYear } from "../state/filmFacts";
import { RunName } from "./RunName";
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { comparer } from "../state/collate";
import type { Movie, Show, VodCategory } from "@skmate/core";
import { StageIcon } from "./GroupIcon";
import { focusFirst, Icon, isBack, Menu, MenuItem, typingOwnsBack, useLayout, useOwnBack, useStageHeight, VirtualList } from "@skmate/ui";
import { t } from "../i18n";
import type { VodKind, VodSource } from "../state/library";
import { foldersOf, type Folder } from "../state/folders";
import type { Progress } from "../state/progress";
import { hueOf, monogram } from "../text";
import { LoadingState } from "./Spinner";
import { SearchEntry } from "./EntryRow";
import { desktop } from "../state/desktop";
import { picksHere } from "../state/filmExtras";
import type { Collection } from "../state/collections";
import type { Settings } from "../state/settings";
import { PosterPage } from "./PosterPage";
import { foundPoster, PickRow, TvPickRow, TvStrip, useFilmPicks } from "./FilmPicks";
import { useGatedImage } from "./gatedImage";
import { phoneRows, posterGrid } from "./posterGrid";
import "./screens.css";

/**
 * Six tall posters (2:3, as TMDB gives them) to a row, the row as wide as the toolbar: the first poster starts at the
 * search's left edge, the last ends at the category's right edge. A row and a half shows under the toolbar, the cut
 * one saying there is more below; one row under "Continue watching". The card's size is in screens.css.
 */
/** Eight to a row, so that two rows stand whole (six took a row and a half, the second cut in two). */
const PER_ROW = 8;
const ROW_H = 396;
/** The space under the toolbar (screens.css .vod-columns). */
const LIST_TOP = 972 - 792;
const TYPING_PAUSE_MS = 180;

export type Sort = "provider" | "az" | "added" | "rating" | "year";
const SORTS: Array<[Sort, "vodSortProvider" | "vodSortAz" | "vodSortAdded" | "vodSortRating" | "vodSortYear"]> = [
  ["provider", "vodSortProvider"], ["year", "vodSortYear"], ["added", "vodSortAdded"], ["rating", "vodSortRating"], ["az", "vodSortAz"],
];
type Item = Movie | Show;
/** The category of what the viewer marked on the pages of films and shows. No provider's id begins so. */
const FAVORITES = "*favorites";

/** A row of the library with collections, on a TV: a collection, "Continue watching", or eight folders or posters. */
interface TvRow { id: string; pick?: Collection; cont?: Progress[]; folders?: Folder[]; items?: Item[]; /** The first of them has their name over it. */ first?: boolean }

/** A poster, else a coloured card with the title's letters (as a channel without a logo). */
/** [logo]: a cinema channel's logo stands in for the poster (state/cinema.ts): shown whole on a plate, not cropped. */
export function Poster({ src, name, logo }: { src?: string; name: string; logo?: boolean }) {
  const pic = useGatedImage(src, true);
  if (!pic.failed && !pic.ready) return <span class="poster-img wait" aria-hidden="true" />;
  if (!pic.failed) return <img class={`poster-img${logo ? " logo" : ""}`} src={pic.from} alt="" decoding="async" onLoad={() => pic.finish(true)} onError={() => pic.finish(false)} />;
  return <span class="poster-img badge" style={{ "--h": String(hueOf(name)) }} aria-hidden="true">{monogram(name)}</span>;
}

/**
 * The channel a film or a show runs on, in the poster's bottom right corner: its logo with a shadow. Without a logo
 * (a film of the playlist that is a file, not a channel: "Блиндаж (2024)") the corner stays empty; the name would only
 * repeat the title under the poster. One mark for Films and Series.
 */
function ChannelMark({ name, logo }: { name?: string; logo?: string }) {
  const pic = useGatedImage(name ? logo : undefined);
  if (pic.failed || !pic.ready) return null;
  return (
    <span class="poster-channel">
      <img class="poster-chlogo" src={logo} alt={name} decoding="async" onLoad={() => pic.finish(true)} onError={() => pic.finish(false)} />
    </span>
  );
}

/** A title as it is searched: "елки" finds «Ёлки». */
export const plainTitle = (s: string): string => s.toLowerCase().replace(/ё/g, "е");

export function sorted(items: Item[], sort: Sort): Item[] {
  if (sort === "provider") return items;
  const list = [...items];
  if (sort === "az") { const byName = comparer(); list.sort((a, b) => byName(a.name, b.name)); }
  if (sort === "added") list.sort((a, b) => (b.addedAt ?? 0) - (a.addedAt ?? 0));
  if (sort === "rating") list.sort((a, b) => (b.rating ?? 0) - (a.rating ?? 0));
  // The newest first (2026 on top); the ones with no year last, each year keeping the provider's order.
  if (sort === "year") list.sort((a, b) => (b.year ?? 0) - (a.year ?? 0));
  return list;
}

/**
 * Films or series, as the Android app lays them out: the categories on the left, the posters on the right, a search
 * and the sort above them, "Continue watching" first. OK on a poster opens its card ([onOpen]).
 */
/**
 * Where the viewer was on Films and on Series: the category, the order and the poster last opened. OK on a cinema
 * card opens a channel over this screen; Back then lands on that same poster, not on the search.
 */
/** [inside]: a folder is open (or "all films"), where the playlist's groups are shown as folders first. */
const place: Record<VodKind, { cat: string | null; sort: Sort; focus: string | null; inside: boolean }> = {
  movie: { cat: null, sort: "provider", focus: null, inside: false },
  series: { cat: null, sort: "provider", focus: null, inside: false },
};

export function VodView(p: {
  kind: VodKind;
  /** The playlist it is of: the same one read again keeps the posters on screen until the new ones are here. */
  playlist: string;
  source: VodSource | null;
  settings: Pick<Settings, "metadataOn" | "tmdbKey" | "tmdbLanguage" | "filmPicks">;
  continueRow: Progress[];
  /** Those of a list marked as favourites, and whether there are any marks at all. */
  marked: (items: Item[]) => Item[];
  anyMarked: boolean;
  onOpen: (item: Item) => void;
  onContinue: (p: Progress) => void;
}) {
  const [cats, setCats] = useState<VodCategory[]>([]);
  const [cat, setCatNow] = useState<string | null>(place[p.kind].cat);
  const setCat = (c: string | null) => { place[p.kind].cat = c; setCatNow(c); };
  const [inside, setInsideNow] = useState(place[p.kind].inside);
  const setInside = (on: boolean) => { place[p.kind].inside = on; setInsideNow(on); };
  const [items, setItems] = useState<Item[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const shownOf = useRef("");
  const [sort, setSortNow] = useState<Sort>(place[p.kind].sort);
  const setSort = (s: Sort) => { place[p.kind].sort = s; setSortNow(s); };
  /** The poster to land on once the cards are here (the one opened before), else the search. */
  const back = useRef<string | null>(place[p.kind].focus);
  const [sorting, setSorting] = useState(false);
  const [picking, setPicking] = useState(false);
  const [query, setQuery] = useState("");
  const [settled, setSettled] = useState("");
  useEffect(() => { const id = setTimeout(() => setSettled(query), TYPING_PAUSE_MS); return () => clearTimeout(id); }, [query]);

  useEffect(() => {
    setCatNow(place[p.kind].cat); setInsideNow(place[p.kind].inside); setCats([]);
    let live = true;
    p.source?.categories(p.kind).then((list) => {
      if (!live) return;
      setCats(list);
      // Another playlist: the category chosen in the one before is not here, and its list was empty under "All films".
      const chosen = place[p.kind].cat;
      if (chosen !== null && chosen !== FAVORITES && list.length > 0 && !list.some((c) => c.id === chosen)) { place[p.kind].focus = null; setCat(null); setInside(false); }
    }, () => { if (live) setCats([]); });
    return () => { live = false; };
  }, [p.source, p.kind]);
  useEffect(() => {
    if (!p.source) { setItems([]); return; }
    let live = true;
    const now = `${p.playlist}|${p.kind}|${cat ?? ""}`;
    if (shownOf.current !== now) setItems(null);
    shownOf.current = now;
    setError(null);
    const from = cat === FAVORITES ? null : cat;
    (p.kind === "movie" ? p.source.movies(from) : p.source.shows(from)).then(
      (list) => { if (live) setItems(list); },
      (e: unknown) => { if (live) { setItems([]); setError(String(e instanceof Error ? e.message : e)); } },
    );
    return () => { live = false; };
  }, [p.source, p.kind, cat]);
  useEffect(() => { setSortNow(place[p.kind].sort); }, [p.kind]); // from Films straight to Series: its own order
  useEffect(() => { back.current = place[p.kind].focus; if (!back.current) focusFirst(document, "vod-search"); }, [p.kind]);
  const allLabel = t(p.kind === "movie" ? "vodAllMovies" : "vodAllSeries");
  const catName = cat === null ? allLabel : cat === FAVORITES ? t("favorites") : cats.find((c) => c.id === cat)?.name ?? allLabel;

  const shown = useMemo(() => {
    const q = plainTitle(settled.trim());
    const all = cat === FAVORITES ? p.marked(items ?? []) : items ?? [];
    const list = q ? all.filter((i) => plainTitle(i.name).includes(q)) : all;
    return sorted(list, sort);
  }, [items, settled, sort, cat, cat === FAVORITES ? p.marked : null]);
  // A phone or tablet: as many posters to a row as fit, the list as tall as the room it has (rotation changes both).
  const { compact, orient } = useLayout();
  const listH = useStageHeight() - LIST_TOP;
  const room = useRef<HTMLDivElement>(null);
  const [size, setSize] = useState({ w: 0, h: 0, fs: 1 });
  useLayoutEffect(() => {
    if (!compact) return;
    let late: ReturnType<typeof setTimeout> | undefined;
    const measure = () => {
      const el = room.current;
      if (!el || el.clientWidth === 0) return;
      const next = { w: el.clientWidth, h: el.clientHeight, fs: parseFloat(document.documentElement.style.getPropertyValue("--fs")) || 1 };
      setSize((s) => (s.w === next.w && s.h === next.h && s.fs === next.fs ? s : next));
    };
    const onSize = () => { measure(); clearTimeout(late); late = setTimeout(measure, 150); };
    onSize();
    window.addEventListener("resize", onSize);
    return () => { window.removeEventListener("resize", onSize); clearTimeout(late); };
  }, [compact, orient]);
  /** On a computer the page scrolls whole, by the wheel as well; a TV slides the posters alone. */
  const pc = !compact && desktop() !== null;
  const onScroll = pc ? (e: Event) => { const el = e.currentTarget as HTMLElement; document.documentElement.classList.toggle("vod-low", el.scrollTop > 40); } : undefined;
  useEffect(() => () => document.documentElement.classList.remove("vod-low"), []);
  // Back at the tools or at "Continue watching": the heading comes back with them.
  const onFocusIn = pc ? (e: FocusEvent) => { if ((e.target as HTMLElement).closest(".vod-tools, .vod-continue")) root.current?.scrollTo({ top: 0, behavior: "smooth" });
    // A row of a collection stands whole, with its name over it.
    const row = (e.target as HTMLElement).closest<HTMLElement>(".vod-pick"), page = root.current;
    if (!row || !page) return;
    const r = row.getBoundingClientRect(), b = page.getBoundingClientRect(), k = page.offsetHeight / b.height;
    const over = (r.top - b.top) * k - 48, under = (r.bottom - b.bottom) * k + 16;
    if (over < 0 || under > 0) page.scrollBy({ top: over < 0 ? over : Math.min(under, over), behavior: "smooth" });
  } : undefined;
  const grid = compact && size.w > 0 ? posterGrid(size.w, size.fs) : null;
  const perRow = grid?.perRow ?? PER_ROW;
  const rowH = grid ? phoneRows(grid.rowH, size.h) : ROW_H;
  const asFolders = !!p.source?.folders && cats.length > 1;
  const folders = useMemo(() => (asFolders && !inside && cat === null && settled.trim() === "" && items ? foldersOf(items, cats, allLabel) : null),
    [asFolders, inside, cat, settled, items, cats, allLabel]);
  const folderRows = useMemo(() => {
    const out: Folder[][] = [];
    for (let i = 0; folders && i < folders.length; i += perRow) out.push(folders.slice(i, i + perRow));
    return out;
  }, [folders, perRow]);
  /** The folder left last: the focus goes back to it. */
  const left = useRef<string | null>(null);
  const openFolder = (f: Folder) => {
    place[p.kind].focus = null; backId.current = null; left.current = `vod-folder-${f.id ?? ""}`;
    setCat(f.id); setInside(true);
    entered.current = true;
  };
  const entered = useRef(false);
  const root = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!entered.current || folders || items === null || items.length === 0) return;
    entered.current = false;
    setTimeout(() => root.current?.querySelector<HTMLElement>(".vod-main .poster-row .poster")?.focus(), 0);
  }, [items, folders, cat]);
  // Back from a folder: to the folders, not out of Films.
  const toFolders = useRef<(() => boolean) | null>(null);
  toFolders.current = () => {
    if (!asFolders || (!inside && settled.trim() === "")) return false;
    place[p.kind].focus = null; back.current = null;
    setQuery(""); setSettled(""); setCat(null); setInside(false);
    const id = left.current ?? "vod-folder-";
    setTimeout(() => focusFirst(document, id), 60);
    return true;
  };
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const box = root.current;
      if (!isBack(e) || !box || typingOwnsBack() || !box.contains(document.activeElement) || document.querySelector("[data-modal]")) return;
      if (document.activeElement instanceof HTMLInputElement && e.key === "Backspace") return;
      if (toFolders.current?.()) { e.preventDefault(); e.stopImmediatePropagation(); }
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, []);
  const rows = useMemo(() => {
    const out: Item[][] = [];
    for (let i = 0; i < shown.length; i += perRow) out.push(shown.slice(i, i + perRow));
    return out;
  }, [shown, perRow]);
  /** Over the categories, or over all the films of a playlist without them. */
  const picks = useFilmPicks(items, p.kind === "movie" ? "movie" : "tv", p.settings, picksHere() && cat === null && !(asFolders && inside) && settled.trim() === "",
    () => { const el = root.current; return !!el && (el.scrollTop > 40 || !!el.querySelector(pc ? ".poster-page" : ".vod-main")?.contains(document.activeElement)); });
  const inPicks = (id: string) => picks.rows.some((c) => c.items.some((i) => id === `vod-in-${c.id}-${i.id}`));
  const backId = useRef(back.current);
  if (back.current) backId.current = back.current;
  // The row of the poster opened before: the list starts there and the poster takes the focus.
  const backRow = back.current ? rows.findIndex((r) => r.some((i) => `vod-${i.id}` === back.current)) : -1;
  useEffect(() => {
    if (items === null || !back.current) return;
    const id = back.current;
    back.current = null;
    if (backRow >= 0 || inPicks(id)) setTimeout(() => focusFirst(document, id), 0); else focusFirst(document, "vod-search");
  }, [items, rows]);
  const resume = cat === null && settled.trim() === "" ? p.continueRow : [];
  const empty = p.kind === "movie"
    ? (settled.trim() ? t("vodNoMoviesFound", { q: settled.trim() }) : t("vodNoMovies"))
    : (settled.trim() ? t("vodNoSeriesFound", { q: settled.trim() }) : t("vodNoSeries"));

  /** A folder of films without pictures takes the first one found. */
  const folderArt = picks.art;
  const folderRow = (r: Folder[]) => (
    <div class="poster-row">
      {r.map((f) => (
        <button class="poster" key={f.id ?? ""} data-focus={`vod-folder-${f.id ?? ""}`} onClick={() => openFolder(f)}>
          <span class="poster-frame">
            <Poster src={f.poster ?? folderArt.get(f.id)} name={f.name} />
            <span class="poster-year">{f.count}</span>
          </span>
          <RunName class="poster-name" text={f.name} />
        </button>
      ))}
    </div>
  );
  const posterRow = (r: Item[]) => (
    <div class="poster-row">
      {r.map((it) => { const n = nameAndYear(it.name, it.year); return (
        <button class="poster" key={it.id} data-focus={`vod-${it.id}`} onClick={() => { place[p.kind].focus = `vod-${it.id}`; p.onOpen(it); }} onFocus={() => lookedAt(it, p.kind === "movie" ? "movie" : "tv")} onPointerEnter={() => lookedAt(it, p.kind === "movie" ? "movie" : "tv")}>
          {/* On the poster only the channel (a cinema hall) in the bottom right corner; under it the film's own name,
              then the year, said once, and the rating if the provider gives one. */}
          <span class="poster-frame">
            <Poster src={it.poster ?? foundPoster(it)} name={it.name} logo={(it as { logo?: boolean }).logo} />
            <ChannelMark name={(it as { channelName?: string }).channelName} logo={(it as { channelLogo?: string }).channelLogo} />
          </span>
          <RunName class="poster-name" text={n.name} />
          {n.year || it.rating ? <span class="poster-meta">{[n.year, it.rating ? t("vodRating", { r: it.rating.toFixed(1) }) : null].filter(Boolean).join(", ")}</span> : null}
        </button>
      ); })}
    </div>
  );
  const openPick = (it: Item, id: string) => { place[p.kind].focus = id; p.onOpen(it); };
  /** On a TV the collections and "Continue watching" are rows of the very list the posters are in: one slides, a few are drawn. */
  const tvRows = useMemo(() => {
    if (pc || picks.rows.length === 0) return null;
    const out: TvRow[] = resume.length > 0 ? [{ id: "vod-row-cont", cont: resume }] : [];
    for (const c of picks.rows) out.push({ id: `vod-row-in-${c.id}`, pick: c });
    if (folders) folderRows.forEach((r, i) => out.push({ id: `vod-folders-${r[0]?.id ?? ""}`, folders: r, first: i === 0 }));
    else rows.forEach((r, i) => out.push({ id: `vod-row-${r[0]?.id ?? ""}`, items: r, first: i === 0 }));
    return out;
  }, [pc, picks, resume.length > 0 ? p.continueRow : null, folders, folderRows, rows]);
  /** The rows past the edge of the screen come a frame after those on it: the page opens as fast as without collections. */
  const [full, setFull] = useState(false);
  const isTv = tvRows !== null;
  useEffect(() => {
    if (!isTv) { setFull(false); return; }
    let late = 0;
    const id = requestAnimationFrame(() => { late = window.setTimeout(() => setFull(true), 0); });
    return () => { cancelAnimationFrame(id); clearTimeout(late); };
  }, [isTv]);
  const tvRow = (r: TvRow, i: number) => (!full && Math.abs(i - tvFrom) > 1 ? null : r.pick ? <TvPickRow kind={p.kind} row={r.pick} known={picks.known} onOpen={openPick} />
    : r.cont ? <TvStrip id={`${p.kind}|cont`} name={t("vodContinue")} items={r.cont} draw={(x, seen, left) => continued(x, seen, left)} />
    : (
      <div class={r.first ? "tv-strip" : undefined}>
        {r.first ? <div class="setting-title">{folders ? t("picksAll") : allLabel}</div> : null}
        {r.folders ? folderRow(r.folders) : posterRow(r.items ?? [])}
      </div>
    ));
  /** The row the list starts at: that of the folder left last or of the poster opened before. */
  const tvStart = (all: readonly TvRow[]): number => Math.max(0, all.findIndex((r) => {
    if (r.folders) return left.current !== null && r.folders.some((f) => `vod-folder-${f.id ?? ""}` === left.current);
    const id = backId.current;
    return !!id && (r.pick ? id.indexOf(`vod-in-${r.pick.id}-`) === 0 : !!r.items && r.items.some((i) => `vod-${i.id}` === id));
  }));
  const tvFrom = tvRows ? tvStart(tvRows) : 0;
  const continued = (r: Progress, seen = true, at?: string) => (
    <button class="poster wide" key={`${r.itemId}|${r.episodeId ?? ""}`} data-focus={seen ? `vod-cont-${r.itemId}` : undefined} disabled={!seen} style={at ? { left: at } : undefined} onClick={() => p.onContinue(r)}>
      <Poster src={r.poster} name={r.name} />
      <span class="poster-name">{r.name}{r.episodeLabel ? `, ${r.episodeLabel}` : ""}</span>
      <span class="poster-bar"><span style={{ width: `${Math.round((r.positionMs / r.durationMs) * 100)}%` }} /></span>
    </button>
  );

  return (
    <div class={`screen vod${pc ? " whole" : ""}`} ref={root} onScroll={onScroll} onFocusIn={onFocusIn}>
      <h2>{t(p.kind === "movie" ? "navMovies" : "navSeries")}</h2>
      {/* The search first on the left, then the order: one row over the categories and the posters, all 56 high. */}
      <div class="toolbar vod-tools">
        <SearchEntry id="vod-search" value={query} entryTitle={`${t("filterSearch")}: ${t(p.kind === "movie" ? "navMovies" : "navSeries")}`}
          entryHint={t("searchTitlesHint")} results=".screen.vod .vod-main .poster-row"
          onDone={(v) => { setQuery(v); setSettled(v); }} />
        {/* One button that says the order in use; OK opens a small window with the four orders. */}
        <button class="st-focusable vod-sort" data-focus="vod-sort" onClick={() => setSorting(true)}>
          <Icon name="sort" size={22} /><span>{t(SORTS.find(([x]) => x === sort)?.[1] ?? "vodSortProvider")}</span>
        </button>
        {/* The category in the right corner: OK opens the list of the provider's categories. */}
        <button class="st-focusable vod-sort vod-cat-pick" data-focus="vod-cat-pick" onClick={() => setPicking(true)}>
          <Icon name="list" size={22} /><span>{catName}</span><Icon name="chevron" size={20} />
        </button>
      </div>
      <div class="vod-columns">
        <div class="vod-main" ref={room} style={grid ? { "--poster-h": `${grid.posterH}px`, "--poster-row-h": `${grid.rowH}px` } : undefined}>
          {resume.length > 0 && !tvRows ? (
            <div class="vod-continue">
              <div class="setting-title">{t("vodContinue")}</div>
              <div class="vod-strip">
                {resume.map((r) => continued(r))}
              </div>
            </div>
          ) : null}
          {pc ? picks.rows.map((c) => (
            <PickRow key={c.id} row={c} known={picks.known} near={!!place[p.kind].focus?.startsWith(`vod-in-${c.id}-`)} onOpen={openPick} />
          )) : null}
          {pc && picks.rows.length > 0 ? <div class="setting-title vod-all">{folders ? t("picksAll") : allLabel}</div> : null}
          {items === null ? (
            <LoadingState class="vod-state" title={t("playlistLoading")} />
          ) : tvRows ? (
            <VirtualList key={`${p.kind}|tv|${folders ? "folders" : sort}`} items={tvRows} initialIndex={tvFrom} rowHeight={ROW_H} height={listH} columns idOf={(r) => r.id} renderRow={tvRow} />
          ) : folders && pc ? (
            <PosterPage key={`${p.kind}|folders`} rows={folderRows} rowHeight={ROW_H} page={root} idOf={(r) => `vod-folders-${r[0]?.id ?? ""}`} renderRow={folderRow} back={left.current !== null}
              initialIndex={Math.max(0, folderRows.findIndex((r) => r.some((f) => `vod-folder-${f.id ?? ""}` === left.current)))} />
          ) : folders ? (
            <VirtualList
              key={`${p.kind}|folders|${grid ? `${perRow}.${size.h}` : ""}`} items={folderRows}
              initialIndex={Math.max(0, folderRows.findIndex((r) => r.some((f) => `vod-folder-${f.id ?? ""}` === left.current)))}
              rowHeight={rowH} height={resume.length > 0 ? rowH : grid ? size.h : listH} toTop={compact ? t("homeToTop") : undefined}
              idOf={(r) => `vod-folders-${r[0]?.id ?? ""}`}
              renderRow={folderRow}
            />
          ) : rows.length === 0 ? (
            // Android a3d4cabf VodEmptyState, larger and without the circle: the mark, a short line, the hint, in the middle.
            <div class="empty-idle state vod-state">
              <div class="vod-empty-mark"><StageIcon name={p.kind === "movie" ? "movies" : "series"} size={128} /></div>
              <div class="empty-title">{(error ? t("playlistErrNetwork") : empty).replace(/[.。।]$/, "")}</div>
              {error ? <div class="empty-hint">{error}</div> : !settled.trim() ? <div class="empty-hint">{t("vodNoLibraryHint", { path: `${t("sa_common_nav_settings")} › ${t("sa_settings_short_sources")}` })}</div> : null}
            </div>
          ) : pc ? (
            <PosterPage key={`${p.kind}|${cat}|${settled}|${sort}`} rows={rows} rowHeight={ROW_H} page={root} idOf={(r) => `vod-row-${r[0]?.id ?? ""}`} renderRow={posterRow} back={backRow >= 0}
              initialIndex={Math.max(0, backRow)} />
          ) : (
            <VirtualList
              key={`${p.kind}|${cat}|${settled}|${sort}|${grid ? `${perRow}.${size.h}` : ""}`} items={rows} initialIndex={Math.max(0, backRow)} rowHeight={rowH} height={resume.length > 0 ? rowH : grid ? size.h : listH} toTop={compact ? t("homeToTop") : undefined} columns pageSize={1}
              idOf={(r) => `vod-row-${r[0]?.id ?? ""}`}
              renderRow={posterRow}
            />
          )}
        </div>
      </div>
      {picking ? (
        <CatMenu all={allLabel} cats={cats} cat={cat} favorites={p.anyMarked || cat === FAVORITES}
          onPick={(id) => { setCat(id); setInside(true); setPicking(false); setTimeout(() => focusFirst(document, "vod-cat-pick"), 0); }}
          onClose={() => { setPicking(false); setTimeout(() => focusFirst(document, "vod-cat-pick"), 0); }} />
      ) : null}
      {sorting ? <SortMenu sort={sort} onPick={(x) => { setSort(x); setSorting(false); setTimeout(() => focusFirst(document, "vod-sort"), 0); }}
        onClose={() => { setSorting(false); setTimeout(() => focusFirst(document, "vod-sort"), 0); }} /> : null}
    </div>
  );
}

/** The provider's categories, from the right corner (Back closes it); the chosen one is ticked. */
function CatMenu(p: { all: string; favorites: boolean; cats: VodCategory[]; cat: string | null; onPick: (id: string | null) => void; onClose: () => void }) {
  const box = useRef<HTMLDivElement>(null);
  useOwnBack(box, p.onClose);
  useEffect(() => { setTimeout(() => focusFirst(document, p.cat === null ? "vod-pick-all" : `vod-pick-${p.cat}`), 0); }, []);
  return (
    <div ref={box}>
      <Menu title={t("homeCategories")} width={520} place="top-end" onClose={p.onClose}>
        <MenuItem id="vod-pick-all" text={p.all} checked={p.cat === null} onClick={() => p.onPick(null)} />
        {p.favorites ? <MenuItem id={`vod-pick-${FAVORITES}`} text={t("favorites")} checked={p.cat === FAVORITES} onClick={() => p.onPick(FAVORITES)} /> : null}
        {p.cats.map((c) => <MenuItem key={c.id} id={`vod-pick-${c.id}`} text={c.name} checked={p.cat === c.id} onClick={() => p.onPick(c.id)} />)}
      </Menu>
    </div>
  );
}

/** The order of the posters, in a small window (Back closes it). */
function SortMenu(p: { sort: Sort; onPick: (s: Sort) => void; onClose: () => void }) {
  const box = useRef<HTMLDivElement>(null);
  useOwnBack(box, p.onClose);
  useEffect(() => { setTimeout(() => focusFirst(document, `vod-sort-${p.sort}`), 0); }, []);
  return (
    <div ref={box}>
      <Menu title={t("gssSortMenuTitle")} width={460} onClose={p.onClose}>
        {SORTS.map(([s, label]) => <MenuItem key={s} id={`vod-sort-${s}`} text={t(label)} checked={p.sort === s} onClick={() => p.onPick(s)} />)}
      </Menu>
    </div>
  );
}
