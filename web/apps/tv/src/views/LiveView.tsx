import { favoritesOf, isFavorite, migrateFavorites } from "../state/favorites";
import { wholeRows } from "./posterGrid";
import { HiddenChannels } from "./ChannelMenu";
import { EditsContext } from "../state/EditsContext";
import { createOkHold } from "../okHold";
import { LoadingState } from "./Spinner";
import { hasLines } from "./dayLines";
import { GuideSide } from "./GuideSide";
import { useFocusInside } from "./focusInside";
import type { ArtSettings } from "../state/tmdb";
import type { JSX } from "preact";
import { useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { groupsOf, type Channel } from "@skmate/core";
import { streamWarmer, WARM_REST_MS } from "@skmate/player";
import type { Programme } from "@skmate/epg";
import { keepRowsWhole, focusFirst, Icon, isBack, createPager, isMenuKey, Menu, MenuItem, pagingDirection, pastEnd, Presence, runGate, useLayout, VirtualList } from "@skmate/ui";
import { sorted, useSort } from "../state/listSort";
import { ListLook, LookItems, SORT_TEXT } from "./ListLook";
import { moveIn } from "../state/moveIn";
import { arrangeCategories, besideCategory, hideCategory, loadCategories, restoreAll, saveCategories, withoutHidden, type CategoryState } from "../state/categories";
import { CategoryMenu, MoveOrder, RestoreConfirm } from "./CategoryMenu";
import { editKey } from "../state/channelEdits";
import { loadChannelOrder, mergeOrder, orderChannels, saveChannelOrder } from "../state/channelOrder";
import { t } from "../i18n";
import { channelKey } from "../state/favorites";
import { scoped } from "../state/scope";
import { OLD_TV } from "../platform/oldTv";
import { channelsLook, type Look, lookOf, looksFor } from "../state/guideLook";
import { LookTools } from "./LookTools";
import { COMPACT_ROWS, TILES_AUTO, tileColumns, type Settings } from "../state/settings";
import type { Status } from "../state/usePlaylists";
import { ChannelSearch } from "../state/channelSearch";
import { interestRank } from "../state/interests";
import { mixesPlaylists, showsMarks } from "../state/playlistMark";
import { GuideContext } from "../state/GuideContext";
import { UiContext } from "../state/UiContext";
import { GroupIcon, StageIcon } from "./GroupIcon";
import { ChannelRow, zoomStyle } from "./ChannelRow";
import { PreviewPane } from "./PreviewPane";
import { previewClass, previewSizeOf, tilesAcross } from "./previewSize";
import { leftOfCats } from "../platform/giveBack";
import { canTake } from "../state/handOver";
import type { LeftArchive } from "../state/leftArchive";
import { SearchEntry } from "./EntryRow";
import { SIcon } from "./SettingsKit";
import { holdProps, holdSpent } from "./longPress";
import "./home.css";
import { rowNeed, rowZoom, textScale, tileLines, tileText } from "./rowFit";

/*
 * The channels screen (the open category), Android's Live TV in the TV-box look: features/live/LiveScreen.kt (state, keys,
 * layout) and LiveStage.kt (header, rows, stage, categories). Geometry in design px (= Android mpx) on the 1728×972
 * stage; horizontal positions are Android's fx() fractions of the screen width (fx(n) = 1728·n/1920).
 */

// Keys of the built-in groups; a leading "~" keeps them apart from any group a provider names.
const FAV = "~fav";
const ALL = "~all";
const RECENT = "~recent";
const ARCHIVE = "~archive";
/** Row 92 + the 8 between rows (LiveScreen.kt spacedBy(8), LiveStage.kt height 92). */
const ROW_PITCH = 92;
/** Compact: one row's pitch (a finger needs 48 and more; the logo and two lines fit in 64). */
const ROW_C = 64;
/** Compact: the preview and the programme go beside the list from this width (a 7" tablet in landscape is 960). */
const WIDE_MIN = 900;
/** The list runs from 186 (toolbar 118 + 48 + 20) to the bottom of the stage. */
const LIST_TOP = 186;
const LIST_HEIGHT = 972 - LIST_TOP;
/** Compact: a row of tiles and the least width of one. */
const TILE_C = 148;
const TILE_C_W = 150;
/** Focus resting this long on a row moves the preview to it (LiveScreen.kt PreviewDwellMs). */
const DWELL_MS = 1000;
const TYPING_PAUSE_MS = 180;
/** The categories need a search field only past this many entries (LiveStage.kt CategorySearchMin). */
const CATEGORY_SEARCH_MIN = 20;
/** Focus resting on another category this long shows its channels beside (2.6.9). */
const CATEGORY_FOLLOW_MS = 450;

/** LiveSort.kt LiveSortModes, in Android's order. */
/** "On now" picks of the ⋯ menu (core/content/SmartPicks.kt): words looked for in what is on air. */
type Pick = "sport" | "movies" | "news" | "kids";
const PICKS: Array<{ id: Pick; label: Parameters<typeof t>[0]; words: string[] }> = [
  { id: "sport", label: "homePickSport", words: ["футбол", "хоккей", "баскетбол", "теннис", "бокс", "ufc", "формула", "спорт", "football", "soccer", "sport"] },
  { id: "movies", label: "homePickMovies", words: ["фильм", "кино", "movie", "film", "cinema"] },
  { id: "news", label: "homePickNews", words: ["новости", "news", "итоги", "вести"] },
  { id: "kids", label: "homePickKids", words: ["мульт", "детск", "cartoon", "kids"] },
];
const PICK_LIMIT = 40;
/** "On now" in the More menu, an icon each as on Android: sport, films, the TV for news, play for children. */
const PICK_ICON: Record<Pick, "SPORTS" | "MOVIES" | "LIVE_TV" | "PLAY"> = { sport: "SPORTS", movies: "MOVIES", news: "LIVE_TV", kids: "PLAY" };

export interface GroupItem { key: string; label: string; count: number }

/** The categories as the screen lists them (also the tags of the phone's Search). Favourites and Recently watched
 *  always; Archive only when some channel keeps one (LiveViewModel.kt railItems). */
export function categoryList(channels: readonly Channel[], favCount: number, recentCount: number, interests: Settings["interests"], cats: CategoryState,
  /** What the caller has worked out already (the channels screen): two passes less over thousands of channels. */
  known?: { groups: ReadonlyArray<{ name: string; channels: readonly Channel[] }>; archived: number },
  /** Settings › Вид экрана › Категории: All channels, Recently watched and Catch-up can each be hidden. */
  shown: { catAll?: boolean; catRecent?: boolean; catArchive?: boolean } = {}): GroupItem[] {
  const archived = known ? known.archived : channels.filter((c) => (c.catchupDays ?? 0) > 0).length;
  return [
    { key: FAV, label: t("homeFavorites"), count: favCount },
    ...(shown.catRecent !== false ? [{ key: RECENT, label: t("homeRecent"), count: recentCount }] : []),
    ...(archived > 0 && shown.catArchive !== false ? [{ key: ARCHIVE, label: t("homeArchive"), count: archived }] : []),
    ...(shown.catAll !== false ? [{ key: ALL, label: t("homeAll"), count: channels.length }] : []),
    ...arrangeCategories(
      (known ? known.groups : groupsOf(channels as Channel[])).map((g) => ({ key: g.name, name: g.name, label: g.name, count: g.channels.length }))
        .map((g, i) => ({ g, i })).sort((a, b) => interestRank(a.g.label, interests) - interestRank(b.g.label, interests) || a.i - b.i).map((x) => x.g),
      cats,
    ),
  ];
}

/** What leaving the side menu does here (Android's onEntryHook): into the open categories, else onto the channel row. */
export interface LiveEntry {
  /** Focus the screen's own way in; false when there was nothing to focus. */
  enter: () => boolean;
  /** The categories beside the menu close and the channel row gets the focus; false when they were not open. */
  closeBeside: () => boolean;
  /** The pointer brought the menu out: the categories come too, to be pressed, and go when it leaves them. */
  showBeside: () => void;
  /** Full screen again with what goes on in the picture; false when it follows the cursor and says nothing of what was watched. */
  back: () => boolean;
}

/**
 * The channel screen goes away while a channel plays full screen. What the viewer had chosen (the category, the
 * filter and the channel the cursor was on) waits here, so Back from the player lands on that same row instead of the
 * top of "All channels". A profile switch reloads the page, which starts this afresh.
 */
const memory: { group: string; query: string; channel: string | null } = { group: ALL, query: "", channel: null };
/** What the typed filter has found: a channel that is not in it cannot be the row to come back to. */
let filtered: readonly Channel[] = [];
/** The channel in the mini window while the preview does not follow the cursor (Android's weak-device way): the one the viewer opened with OK. */
let pinnedId: string | null = null;

/*
 * settings functions (Android): Просмотр и списки › remember the last category / the last channel of Live TV across
 * restarts (SettingsRepository remember_cat_live / remember_last_live, kept per profile, saved 800 ms after a change),
 * and Запуск приложения › "Прямой эфир · Избранное" (the channels open on Favourites).
 */
const LAST_KEY = "skmate.liveLast";
const SAVE_MS = 800;
let saveTimer: ReturnType<typeof setTimeout> | undefined;
/** The channel is kept by its tvg-id and name: a refreshed playlist renumbers its channels and may renew tokens in the
 * addresses, and timeshift copies share one tvg-id. */
const rowKey = (c: Channel): string => `${c.tvgId ?? ""}|${c.name}`;
let lastKey: string | null = null;
/** The key restored at start, until the playlist is there to find it in. */
let pendingKey: string | null = null;
let primed = false;
/** The category last chosen, kept apart from where the channels screen starts: the start plays on in it even with
 * "remember the category" off (#3470: after the TV was off, CH walked out of Favourites into every folder). */
let playGroup: string | null = null;
function writeLast(): void {
  clearTimeout(saveTimer);
  saveTimer = undefined;
  try { localStorage.setItem(scoped(LAST_KEY), JSON.stringify({ group: memory.group, channel: lastKey, play: playGroup })); } catch { /* not remembered */ }
}
function saveLast(): void {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(writeLast, SAVE_MS);
}
// Leaving the app (Home, another input, power off) writes the place at once: one moved just before must not be lost
// to the timer (2.6.9, #650).
if (typeof window !== "undefined") {
  const flush = () => { if (saveTimer !== undefined) writeLast(); };
  window.addEventListener("pagehide", flush);
  window.addEventListener("beforeunload", flush);
  document.addEventListener("visibilitychange", () => { if (document.visibilityState === "hidden") flush(); });
  document.addEventListener("webOSRelaunch", flush);
}

/**
 * The row a list opens on when the cursor has none of its own there: the channel in the preview, else the one watched
 * last that the list holds. Without it every category chosen, and a start whose channel was not found, stood on the
 * first row (#5805). Null: the first row after all.
 */
export function landing(list: readonly Channel[], preview: string | null, recents: readonly Channel[]): string | null {
  if (list.length === 0 || (preview === null && recents.length === 0)) return null;
  if (preview !== null && list.some((c) => c.id === preview)) return preview;
  // The one watched last wins; by name too, since what was watched may be the channel's copy in another group. The list
  // may hold tens of thousands: it is gone through once, the few watched are looked up.
  const ids = new Map<string, number>(), names = new Map<string, number>();
  recents.forEach((c, i) => { if (!ids.has(c.id)) ids.set(c.id, i); const k = rowKey(c); if (!names.has(k)) names.set(k, i); });
  let best: string | null = null, rank = Infinity;
  for (const c of list) {
    const own = ids.get(c.id), at = own !== undefined ? own - 0.5 : names.get(rowKey(c));
    if (at !== undefined && at < rank) { best = c.id; rank = at; }
  }
  return best;
}

/** The channel kept by [key]: the list on screen first, since a playlist may name the same channel in several groups and the first of them was taken. */
export const keptChannel = (key: string, shown: readonly Channel[], channels: readonly Channel[]): Channel | undefined =>
  shown.find((c) => rowKey(c) === key) ?? channels.find((c) => rowKey(c) === key);

/** Before the channels screen first opens: where it starts. Off = "All channels", at the top (Android LiveKey.All). */
/**
 * The list the last channel plays from at startup (LiveViewModel.kt resumeFullscreen, 2.8.9): the category the
 * channel was watched from (Favourites, Recently watched, Catch-up, a group) while it holds it, else every channel.
 */
export function startupList(c: Channel, channels: readonly Channel[], favorites: ReadonlySet<string>, recents: readonly Channel[]): readonly Channel[] {
  const g = playGroup ?? memory.group;
  // The start comes in the same moment as the playlist, before the saved favourites are set to its new addresses.
  const favs = g === FAV ? migrateFavorites(favorites, channels) ?? favorites : favorites;
  const list = channelsOf(g, channels, favs, recents);
  return list && list.includes(c) ? list : channels;
}

/** "All channels" for [c] as the channels screen shows it, so CH+ does not walk through the hidden categories; every channel when [c] is in a hidden one. */
export function allListFor(c: Channel | null, channels: readonly Channel[]): readonly Channel[] {
  const cats = loadCategories();
  if (cats.hidden.length === 0) return channels;
  const all = withoutHidden(channels, groupsOf(channels as Channel[]), cats);
  return !c || all.some((x) => x.id === c.id) ? all : channels;
}

/** What a category holds; null for "All channels" and a category that is not there. */
export const channelsOf = (g: string, channels: readonly Channel[], favorites: ReadonlySet<string>, recents: readonly Channel[]): readonly Channel[] | null =>
  g === FAV ? orderChannels(favoritesOf(channels, favorites), loadChannelOrder()[FAV])
    : g === RECENT ? recents : g === ARCHIVE ? channels.filter((x) => (x.catchupDays ?? 0) > 0) : g && g !== ALL ? groupList(channels, g) : null;

/**
 * The player is left: the channels screen opens on the channel that was playing, also after zapping and after a start
 * that went straight to a channel (#4139: the cursor was on the first row). The category stays while it shows it; a
 * channel of a hidden group is not in "All channels" either, and the cursor fell to the first row there too (#4857): then
 * the list that does show it, the favourites or the ones watched, comes in its place.
 */
export function leavePlace(c: Channel, channels: readonly Channel[], favorites: ReadonlySet<string>, recents: readonly Channel[]): void {
  const shows = (g: string) => (g === ALL ? allListFor(null, channels) : channelsOf(g, channels, favorites, recents))?.some((x) => x.id === c.id);
  // A long playlist still being read (the start went straight to the channel): its row comes with a later part (#5472).
  const here = channels.some((x) => x.id === c.id);
  if (here && !shows(memory.group)) memory.group = [ALL, FAV, RECENT].find(shows) ?? ALL;
  // Picked in the player, from the ones watched or the guide: a word typed before would hide its row.
  if (memory.query !== "" && !filtered.some((x) => x.id === c.id)) memory.query = "";
  memory.channel = c.id;
  pendingKey = here ? null : rowKey(c);
  pinnedId = c.id;
  lastKey = rowKey(c);
  saveLast();
}

const groupList = (channels: readonly Channel[], g: string): readonly Channel[] | null =>
  orderChannels(groupsOf(channels as Channel[]).find((x) => x.name === g)?.channels ?? [], loadChannelOrder()[g]);

/** The category a list on screen is, by what it holds; null for a list that is none of them (a search). */
function listKey(list: readonly Channel[], channels: readonly Channel[], favorites: ReadonlySet<string>, recents: readonly Channel[]): string | null {
  const held = new Set(list);
  const same = (other: readonly Channel[] | null) => !!other && other.length === list.length && other.every((x) => held.has(x));
  // The one it was opened in first: with every channel a favourite the favourites were taken for "All channels" (#5594).
  if (same(channelsOf(memory.group, channels, favorites, recents))) return memory.group;
  if (list === recents) return RECENT;
  if (list.length === channels.length) return ALL;
  if (same(favoritesOf(channels, favorites))) return FAV;
  if (same(channels.filter((x) => (x.catchupDays ?? 0) > 0))) return ARCHIVE;
  const group = list[0]?.group;
  return group && same(groupList(channels, group)) ? group : null;
}

/** A channel opened by hand: the next start plays on in the list it was watched from, not the one browsed before. */
export function keepPlayList(c: Channel, list: readonly Channel[], channels: readonly Channel[], favorites: ReadonlySet<string>, recents: readonly Channel[]): void {
  const key = listKey(list, channels, favorites, recents);
  playGroup = key ?? ALL;
  if (key) memory.group = key;
  memory.channel = c.id;
  lastKey = rowKey(c);
  saveLast();
}

/** The start plays the last channel: Back lands in the list it plays from, on it. */
export function resumePlace(c: Channel): void {
  if (!playGroup) return;
  memory.group = playGroup;
  memory.channel = c.id;
}

/** How long after the channels come the closed panel of the categories is built, once per start; ◀ builds it at once. */
const CATS_AFTER_MS = 1500;
let catsOnce = false;

/** The channels screen came back to "All channels" at this start. */
export const startsOnAll = (): boolean => memory.group === ALL;

/** A channel picked in the player from another category: Back lands in that category, on it (not in the one left). */
export function rememberLivePlace(group: string, channelId: string): void {
  memory.group = group;
  playGroup = group;
  memory.channel = channelId;
  memory.query = ""; // a word typed before would leave the channel out of the list
  saveLast();
}

/** The place in each playlist, while the app runs: another one looked into and left again opens where it was (#5472). */
const places = new Map<string, { group: string; key: string | null }>();
let placeIn: string | null = null;
let turns = 0;
/** [playlist] is the open one now (also under the player, where its channels are picked too): its own place comes, the one of the playlist before it is kept. True when it changed. */
export function turnPlaylist(playlist: string | null): boolean {
  if (playlist === null || playlist === placeIn) return false;
  const first = placeIn === null;
  if (placeIn !== null) places.set(placeIn, { group: memory.group, key: memory.channel === null ? null : lastKey });
  placeIn = playlist;
  if (first) return false;
  const had = places.get(playlist);
  memory.group = had?.group ?? ALL;
  memory.channel = null;
  pendingKey = had?.key ?? null;
  playGroup = memory.group;
  turns++;
  saveLast();
  return true;
}

/** Where the channels screen opens next (tests). */
export const livePlace = (): Readonly<typeof memory> => memory;

export function primeLive(o: { favorites: boolean; rememberGroup: boolean; rememberItem: boolean }): void {
  if (primed) return; // once per start: a shell drawn again must not send the screen back to where it began
  primed = true;
  let last: { group?: unknown; channel?: unknown; play?: unknown } = {};
  try { last = JSON.parse(localStorage.getItem(scoped(LAST_KEY)) ?? "{}") as typeof last; } catch { /* nothing kept */ }
  memory.group = o.favorites ? FAV : o.rememberGroup && typeof last.group === "string" && last.group ? last.group : ALL;
  memory.channel = null;
  const played = typeof last.play === "string" ? last.play : last.group;
  playGroup = typeof played === "string" && played ? played : null;
  pendingKey = o.rememberItem && typeof last.channel === "string" ? last.channel : null;
  lastKey = typeof last.channel === "string" ? last.channel : null;
}

interface Props {
  channels: Channel[];
  favorites: ReadonlySet<string>;
  status: Status;
  settings: Settings;
  /** The ⋯ menu sets how the lists look. */
  onSettings: (s: Settings) => void;
  onOpen: (c: Channel, list: readonly Channel[]) => void;
  onFav: (c: Channel) => void;
  /** The recording the player was left in: it plays on in the pane, OK on its channel opens it full screen again. */
  left?: LeftArchive | null;
  onOpenLeft?: (list: readonly Channel[], at: number) => void;
  onForgetLeft?: () => void;
  onAddPlaylist: () => void;
  /** Every added playlist: with two or more, the categories column shows each as a section that opens and folds. */
  playlists?: ReadonlyArray<{ id: string; name: string }>;
  playlistId?: string | null;
  onSelectPlaylist?: (id: string) => void;
  recents: Channel[];
  /** A stream is playing full screen: the preview must not compete with it. */
  paused: boolean;
  /** Another way to see the channels (the switch over them); the grid is the guide in their place. */
  onLook: (look: Look) => void;
  /** OK on a programme to come in the schedule under the preview: watch or be reminded. */
  onUpcoming?: (c: Channel, p: Programme, list: readonly Channel[]) => void;
  /** OK on an aired programme in the channel's guide (▶ on a channel, 2.6.0): play it from the archive. */
  onArchive?: (c: Channel, p: Programme, list: readonly Channel[]) => void;
  /** The shell's hook for the side menu (▶ / Back out of it, OK on Home beside open categories). */
  entry?: { current: LiveEntry | null };
  /** screens 2.5.4 (Android LiveMoreMenu): adult categories; null when the lock is off, true while they are closed. */
  adultLocked?: boolean | null;
  /** The More menu's adult row: open them (asks the PIN) or close them again. */
  onAdult?: () => void;
}

/** The open playlist's section folded by the viewer (kept while the app runs). */
let plFoldedMemory = false;

/** An id for a selector. `CSS` itself is missing on old engines (Tizen 2.4): `CSS.escape ?` threw there and the right arrow from the rail went nowhere. */
const cssId = (id: string): string => (typeof CSS !== "undefined" && typeof CSS.escape === "function" ? CSS.escape(id) : id.replace(/["\\]/g, "\\$&"));

export function LiveView(p: Props) {
  // Compact (tablet, phone): a list that measures itself, category chips, the preview only when there is room beside the list.
  const { compact, orient } = useLayout();
  const [wideWin, setWideWin] = useState(() => window.innerWidth >= WIDE_MIN);
  useEffect(() => {
    if (!compact) return;
    const f = () => setWideWin(window.innerWidth >= WIDE_MIN);
    f();
    window.addEventListener("resize", f);
    return () => window.removeEventListener("resize", f);
  }, [compact]);
  const sidePane = !compact || (orient === "landscape" && wideWin);
  // Settings › Player › "Programme in the middle, three columns" (2.7.2): on, the programme stands beside the list all
  // the time; off (the default), as before: the programme opens with ▶ over the picture and goes with ◀ or Back.
  // Compact (tablet, phone) opens it on a tap and keeps its own layout either way.
  const cols = !compact && p.settings.threeColumns === true;
  const shape = cols || compact;
  const pvSize = compact ? 0 : previewSizeOf(p.settings);
  const rowsBox = useRef<HTMLDivElement>(null);
  const chipsBox = useRef<HTMLDivElement>(null);
  const [rowsH, setRowsH] = useState(LIST_HEIGHT);
  const [rowsW, setRowsW] = useState(0);
  const groups = useMemo(() => groupsOf(p.channels), [p.channels]);
  // The viewer's own order inside a group or the favourites (channel menu › Move); each save draws the list anew.
  const [order, setOrder] = useState(loadChannelOrder);
  const [orderRev, setOrderRev] = useState(0);
  // Favourites that moved to a new address take their places along: the order saved for them is read again.
  const orderFavs = useRef(p.favorites);
  if (orderFavs.current !== p.favorites) { orderFavs.current = p.favorites; setOrder(loadChannelOrder()); }
  const [moving, setMoving] = useState<Channel | null>(null);
  const favs = useMemo(() => orderChannels(favoritesOf(p.channels, p.favorites), order[FAV]), [p.channels, p.favorites, order]);
  const perGroup = p.settings.numberPerGroup === true;
  const numbers = useMemo(() => new Map(p.channels.map((c, i) => [c.id, i + 1])), [p.channels]);
  const [group, setGroupState] = useState<string>(memory.group);
  const turn = useRef(turns);
  if (turn.current !== turns) { turn.current = turns; if (group !== memory.group) setGroupState(memory.group); }
  // The long-press menu of a provider category (Android CategoryContextMenu): hide, move, restore.
  const [cats, setCatsState] = useState<CategoryState>(() => loadCategories(p.playlistId ?? null));
  // Another playlist shown: its own hidden groups and order.
  useEffect(() => { setCatsState(loadCategories(p.playlistId ?? null)); }, [p.playlistId]);
  const [catLayer, setCatLayer] = useState<null | { kind: "menu" | "restore" | "move"; name: string }>(null);
  const setCats = (c: CategoryState) => { saveCategories(c, p.playlistId ?? null); setCatsState(c); };
  const closeCatLayer = (refocus = true) => { const n = catLayer?.name; setCatLayer(null); if (refocus && n) setTimeout(() => focusFirst(document, `g:${n}`), 0); };
  const [sort, setSort] = useSort();
  const [query, setQueryState] = useState(memory.query);
  const [settled, setSettled] = useState(memory.query);
  const groupNow = useRef(group);
  groupNow.current = group;
  const setGroup = (g: string) => { groupNow.current = g; memory.group = g; playGroup = g; setGroupState(g); saveLast(); };
  // A long playlist comes in parts: a category or a channel not there yet is not one that is gone. The first part used to
  // throw the remembered place away for "All channels", and for good.
  const partial = p.status.kind === "loading";
  // A remembered provider category that this playlist no longer has: back to "All channels" (Android restores it only
  // while it still exists).
  useEffect(() => {
    if (partial || p.channels.length === 0 || group.charAt(0) === "~" || groups.some((g) => g.name === group && !cats.hidden.includes(g.name))) return;
    memory.channel = null;
    setGroup(ALL);
  }, [groups, group, cats, partial]);
  const setQuery = (q: string) => { memory.query = q; memory.channel = null; setQueryState(q); };
  const [catsOpen, setCatsOpen] = useState(false);
  // The panel's hundreds of rows, unseen until ◀, were built in the frames the first list waited for (#5512).
  const [catsBuilt, setCatsBuilt] = useState(catsOnce);
  useEffect(() => {
    if (catsBuilt || p.channels.length === 0) return;
    const build = () => { catsOnce = true; setCatsBuilt(true); };
    if (catsOpen) { build(); return; }
    const timer = setTimeout(build, CATS_AFTER_MS);
    return () => clearTimeout(timer);
  }, [catsBuilt, catsOpen, p.channels.length === 0]);
  const [catQuery, setCatQuery] = useState("");
  const [menu, setMenu] = useState<null | "sort" | "more" | "rows" | "size" | Pick>(null);
  // The row under the cursor, kept out of state: a key press must not redraw the whole screen (a weak TV feels each one).
  // Only whether it has left the preview's channel is state: the preview's picture stops while it has (one decoder).
  const focusedRef = useRef<Channel | null>(null);
  const [away, setAway] = useState(false);
  // ▶ on a channel puts its guide in the list's place; ◀ or Back bring the list back (2.6.0 LiveGuideSide).
  // 2.6.7 / 2.7.0: the guide is a column beside the list, following the channel under the cursor (compact: only on a tap).
  const [guideCh, setGuideCh] = useState<Channel | null>(null);
  const artSettings = useMemo<ArtSettings>(() => ({
    metadataOn: p.settings.metadataOn, tmdbKey: p.settings.tmdbKey, tmdbLanguage: p.settings.tmdbLanguage, programmePosters: p.settings.programmePosters,
  }), [p.settings.metadataOn, p.settings.tmdbKey, p.settings.tmdbLanguage, p.settings.programmePosters]);
  // The channels watched before carry the history mark; worked out once per history, not on every step (2.6.1).
  const watchedIds = useMemo(() => new Set(p.recents.slice(0, 200).map((c) => c.id)), [p.recents]);
  // 2.6.7: the programme is a column in the preview's place; the list stays. ◀ from it back to the list, the column
  // following the channel the list is on; ▶ into it again; ◀ on the list (or Back) closes it.
  const [guideActive, setGuideActive] = useState(false);
  const colsRef = useRef(shape);
  colsRef.current = shape;
  /** Settings › channels as tiles (#936): four in a row; with three columns the list stays a list. */
  // The light build has no short rows: a set number of channels alone, each row drawn smaller as a whole.
  const look = channelsLook(p.settings, compact); const keptLook = lookOf(p.settings, compact);
  const viewMode = look === "tiles" ? "tiles" : !cols && !compact && !OLD_TV ? p.settings.channelView ?? "list" : "list";
  const tiles = viewMode === "tiles";
  // A set number of channels on screen sets the height of a row (Android ChannelViewPrefs): the rows fill the list exactly;
  // "auto" keeps the usual row, and the short-rows view has ten. In tiles the number sets the columns and the rows of tiles.
  const wantRows = p.settings.channelRows ?? 0;
  const listRows = wantRows > 0 ? wantRows : viewMode === "compact" ? COMPACT_ROWS : 0;
  const textK = textScale(p.settings.fontSize);
  /** Compact: a row grows with the text past 120 %, so a name never touches the bar of the row above. */
  const rowC = ROW_C + Math.max(0, Math.round((p.settings.fontSize - 120) / 2));
  const rowPitch = !tiles && listRows > 0 ? Math.max(38, Math.floor(LIST_HEIGHT / listRows)) : wholeRows(Math.max(ROW_PITCH, rowNeed(textK)), LIST_HEIGHT - 8);
  // A set number of rows: each is drawn smaller or larger as a whole, exactly as in the list over the picture.
  const zoom = !tiles && !compact && listRows > 0 ? rowZoom(rowPitch, textK) : null;
  const tileShown = wantRows > 0 ? wantRows : TILES_AUTO;
  // A larger window takes room from the list: fewer tiles across, each as big as before. A phone and a tablet: as many as
  // the width has room for, the finger has the rest.
  const TILES_PER_ROW = compact ? Math.max(2, Math.floor(rowsW / TILE_C_W)) : tilesAcross(tileColumns(tileShown), pvSize);
  // Whole rows of them on a phone: what is left of the height goes to the tiles.
  const tilePitch = compact ? Math.max(TILE_C - 28, Math.floor(rowsH / Math.max(1, Math.round(rowsH / TILE_C)))) : Math.floor(LIST_HEIGHT / Math.ceil(tileShown / tileColumns(tileShown)));
  const tileScale = Math.min(1.15, Math.max(0.5, (tilePitch - 12) / 184));
  const [lineProg, setLineProg] = useState<Programme | null>(null);
  // The list stays shrunk only while the focus is in the programme column (its days included).
  // Focus gone from the programme: with three columns it stays beside; without, the list it covers comes back.
  useFocusInside(guideActive, ".gs, .hp-pane", () => { setGuideActive(false); if (!colsRef.current) setGuideCh(null); });
  const guideFollow = useRef<ReturnType<typeof setTimeout>>();
  // Off: the column is closed (Back, ◀ on the list, its close button, a channel opened from it).
  const closeGuide = () => {
    setGuideActive(false);
    setGuideCh(null);
    setTimeout(() => focusCurrentRow(), 30);
  };
  const leaveGuide = () => {
    setGuideActive(false);
    const id = guideCh?.id;
    setTimeout(() => {
      const row = id ? document.querySelector<HTMLElement>(`.home-rows [data-focus="ch-${cssId(id)}"]`) : null;
      if (row) row.focus(); else focusCurrentRow();
    }, 0);
  };
  const [dwelled, setDwelled] = useState<Channel | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout>>();

  // Hidden categories drop out of "All channels": its count and its list are what the shown categories hold.
  const allShown = useMemo(() => withoutHidden(p.channels, groups, cats) as Channel[], [p.channels, groups, cats.hidden]);
  const archive = useMemo(() => p.channels.filter((c) => (c.catchupDays ?? 0) > 0), [p.channels]);
  // Kept between renders: a new array each time made a new search index, the search ran again, its answer drew the
  // screen again, and so on without end while a query was typed in a provider group (and that group was sorted again
  // on every render).
  // Favourites count from one in their own order.
  const favNumbers = useMemo(() => new Map(favs.map((c, k) => [c.id, k + 1])), [favs]);
  const base = useMemo(
    () => group === FAV ? favs : group === RECENT ? p.recents : group === ARCHIVE ? archive : group === ALL ? allShown : orderChannels(groups.find((g) => g.name === group)?.channels ?? [], order[group]),
    [group, favs, p.recents, archive, allShown, groups, order],
  );
  const listOf = (key: string): readonly Channel[] => (key === group ? base : orderChannels(groups.find((g) => g.name === key)?.channels ?? [], order[key]));
  const moveKey = (c: Channel) => moveIn(group, c.group, settled.trim() !== "", (key) => (key === group ? base.length : groups.find((g) => g.name === key)?.channels.length ?? 0));
  const moveOwn = settled.trim() !== "" || (group !== FAV && group.charAt(0) === "~");
  const canMove = (c: Channel) => moveKey(c) !== null;
  const startMove = (c: Channel) => setMoving(c);
  const moveList = useMemo(() => (moving ? listOf(moveKey(moving) ?? "") : []), [moving]);
  const endMove = (keys?: string[]) => {
    const c = moving;
    setMoving(null);
    if (!c) return;
    memory.channel = c.id;
    const at = moveKey(c);
    if (keys && at) {
      const byId = new Map(moveList.map((x) => [x.id, x]));
      const next = { ...order, [at]: mergeOrder(order[at], keys.map((id) => editKey(byId.get(id) as Channel))) };
      saveChannelOrder(next);
      setOrder(next);
      setOrderRev((n) => n + 1);
      // Another sort would hide the order just made (Android switches to the playlist's order the same way).
      if (at === group && sort !== "provider" && sort !== "number") setSort("provider");
    }
    setTimeout(() => focusFirst(document, `ch-${c.id}`), 60);
  };
  const guide = useContext(GuideContext);
  const ui = useContext(UiContext);
  const index = useMemo(() => new ChannelSearch(base, guide.data, guide.now), [base, guide.data, Math.floor(guide.now / 60_000)]);
  // The search runs in short slices (the remote and the picture stay alive: one pass over thousands of names is seconds on a TV);
  // the list on screen stays until the answer is ready.
  const [answer, setAnswer] = useState<{ q: string; list: Channel[] } | null>(null);
  useEffect(() => {
    const q = settled.trim();
    if (q === "") { setAnswer(null); return; }
    let live = true;
    index.searchSliced(q, () => new Promise<void>((r) => { setTimeout(r, 2); }), () => !live).then((list) => { if (live && list) setAnswer({ q, list }); });
    return () => { live = false; };
  }, [index, settled]);
  // The answer of the last Done / pause is still being worked out: the list gives way to a spinner, then the result appears at once.
  const searching = settled.trim() !== "" && (answer === null || answer.q !== settled.trim());
  const found = settled.trim() === "" ? base : (answer ? answer.list : base);
  const shown = useMemo(() => (settled.trim() !== "" ? found : sorted(found, sort, p.recents)) as Channel[], [found, sort, settled, p.recents]);
  const mixed = useMemo(() => mixesPlaylists(shown), [shown]);
  if (settled.trim() !== "" && !searching) filtered = shown;
  const tileRows = useMemo(() => { const out: Channel[][] = []; for (let i = 0; i < shown.length; i += TILES_PER_ROW) out.push(shown.slice(i, i + TILES_PER_ROW)); return out; }, [shown, TILES_PER_ROW]);

  // Favourites and Recently watched always; Archive only when some channel keeps one (LiveViewModel.kt railItems).
  const groupItems = useMemo<GroupItem[]>(
    () => categoryList(allShown, favs.length, p.recents.length, p.settings.interests, cats, { groups, archived: archive.length }, p.settings),
    [allShown, favs.length, p.recents.length, p.settings.interests, cats, groups, archive, p.settings.catAll, p.settings.catRecent, p.settings.catArchive],
  );
  // A fixed category just hidden (or All channels, where the screen starts, when it is hidden): Favourites if any, else
  // the playlist's first group, so the list never stands on one that is not there.
  useEffect(() => {
    if ((partial && group !== ALL) || p.channels.length === 0 || group.charAt(0) !== "~" || group === FAV || groupItems.some((g) => g.key === group)) return;
    const next = (groupItems.find((g) => g.key === FAV && g.count > 0) ?? groupItems.find((g) => g.key.charAt(0) !== "~" && g.count > 0)
      ?? groupItems.find((g) => g.key !== RECENT && g.count > 0))?.key;
    if (!next || next === group) return;
    memory.channel = null;
    setGroup(next);
  }, [groupItems, group, p.channels.length, partial]);
  // The count beside each category, written once per list and language (a number in the TV's language is slow on old
  // engines), and each one's place, for the "Groups" heading: worked out once, not on every key press.
  const lang = typeof document !== "undefined" ? document.documentElement.lang : "";
  const catMeta = useMemo(() => {
    const m = new Map<string, { at: number; count: string }>();
    // One formatter for them all: on old engines each toLocaleString with a language makes its own.
    let count: (n: number) => string = String;
    try { count = new Intl.NumberFormat(lang || undefined).format; } catch { /* plain figures */ }
    groupItems.forEach((g, at) => m.set(g.key, { at, count: count(g.count) }));
    return m;
  }, [groupItems, lang]);
  const groupLabel = groupItems.find((g) => g.key === group)?.label ?? t("homeAll");
  const firstGroup = groupItems.findIndex((g) => !g.key.startsWith("~"));
  const catSearch = groupItems.length > CATEGORY_SEARCH_MIN || catQuery !== "";
  const catShown = useMemo(() => {
    const q = catQuery.trim().toLowerCase();
    return q === "" ? groupItems : groupItems.filter((g) => g.label.toLowerCase().indexOf(q) >= 0);
  }, [groupItems, catQuery]);

  const previewNow = useRef<string | null>(null);
  /** The remembered row came with a later part of the playlist: the list and the cursor move to it, if the viewer has not moved. */
  const awaited = useRef(false);
  const late = useRef(false);
  const [landed, setLanded] = useState(0);
  useEffect(() => {
    if (!late.current || shown.length === 0 || pendingKey !== null) return;
    late.current = false;
    const on = document.activeElement as HTMLElement | null;
    const at = on?.dataset?.focus;
    if (catsRef.current || query !== "" || (on && on !== document.body && at !== "live-search" && at !== `ch-${shown[0]?.id}`)) return;
    const id = shown.some((c) => c.id === memory.channel) ? memory.channel : shown[0]?.id;
    setLanded((n) => n + 1);
    setTimeout(() => focusFirst(document, `ch-${id}`), 30);
  }, [shown, partial]);
  // The row the cursor was on before a channel was opened, while it is still in the list; else the first.
  if (pendingKey !== null && p.channels.length > 0) {
    const key = pendingKey;
    const hit = keptChannel(key, shown, p.channels);
    // Its copy from another group came first, the list on screen is still being read: the right one may follow.
    if ((hit && (!partial || shown.includes(hit))) || !partial) { pendingKey = null; memory.channel = hit?.id ?? null; if (hit && awaited.current) late.current = true; }
    awaited.current = true;
  }
  if (partial && p.channels.length > 0 && shown.length === 0) late.current = true; // the remembered category is still to come
  // The list on screen does not hold the channel the cursor was on (another category, a start whose channel is gone).
  const landedOn = useRef<readonly Channel[] | null>(null);
  if (!partial && pendingKey === null && query.trim() === "" && settled.trim() === "" && shown.length > 0 && landedOn.current !== shown) {
    landedOn.current = shown;
    if (memory.channel === null || !shown.some((c) => c.id === memory.channel)) memory.channel = landing(shown, previewNow.current, p.recents) ?? memory.channel;
  }
  const back = memory.channel !== null ? shown.findIndex((c) => c.id === memory.channel) : -1;
  // Preview off (the default, as on Android's weak devices), or on without Auto-switch in the list (Android 2.8.7: listing
  // must not tune every row it passes): the mini window keeps its channel while the cursor walks; OK on another channel
  // puts that one in the window, OK on the one in the window opens it full screen. With Auto-switch it follows the cursor.
  const manualAll = !p.settings.preview || p.settings.panelDwell !== true;
  // The recently watched have a switch of their own (Settings › Вид экрана › Недавно просмотренные).
  const recentLive = manualAll && p.settings.recentPreview && group === RECENT;
  const manual = manualAll && !recentLive;
  const [preview, setPreview] = useState<Channel | null>(() => (manual ? shown.find((c) => c.id === pinnedId) ?? null : back >= 0 ? shown[back] : shown[0]) ?? null);
  previewNow.current = preview?.id ?? null;
  useEffect(() => { if (dwelled && !manual) setPreview(dwelled); }, [dwelled]);
  useEffect(() => { setAway(!manual && !!preview && !!focusedRef.current && focusedRef.current.id !== preview.id); }, [preview?.id]);
  // The preview turned on in the settings (the sheet over this screen): it starts at once on the channel the cursor was
  // on (else the remembered or the first one), not only after the cursor moves again.
  useEffect(() => {
    if (manualAll || shown.length === 0) return;
    const on = focusedRef.current ?? (back >= 0 ? shown[back] : shown[0]) ?? null;
    if (on && preview?.id !== on.id) { setPreview(on); setAway(false); }
  }, [manualAll]);
  // A playlist that arrives after the screen opened: the preview starts on the remembered (or the first) channel.
  useEffect(() => { if (!preview && shown.length > 0) setPreview((manual ? shown.find((c) => c.id === pinnedId) ?? null : back >= 0 ? shown[back] : shown[0]) ?? null); }, [shown.length > 0]);
  /** OK on a channel row. */
  const okChannel = (ch: Channel, leaveGuide: boolean) => {
    clearTimeout(timer.current);
    // "Open at once" belongs to the screen without a preview (its row is hidden while the preview is on): with the preview
    // on, the first OK always puts the channel in the pane.
    if (manual && (p.settings.preview || !p.settings.openAtOnce) && preview?.id !== ch.id) { pinnedId = ch.id; setPreview(ch); setAway(false); return; }
    if (manual) pinnedId = ch.id;
    if (leaveGuide) setGuideCh(null);
    if (p.left && p.left.channel.id === ch.id && p.onOpenLeft) { p.onOpenLeft(shown, leftAt.current ?? p.left.at); return; }
    p.onOpen(ch, shown);
  };
  /** How far the recording has played on in the pane. */
  const leftAt = useRef<number | null>(null);
  // Another channel in the pane: the recording is left for good (its programme still goes on from there in the archive).
  useEffect(() => { if (p.left && preview && preview.id !== p.left.channel.id) p.onForgetLeft?.(); }, [preview?.id]);
  useEffect(() => {
    if (catsRef.current) return; // the list follows the category the cursor is on (2.6.9): the cursor stays there
    if (document.querySelector(".st-sheet-layer")) return; // settings are open over the list: a cursor put here would close them
    const id = back >= 0 ? memory.channel : shown[0]?.id;
    focusFirst(document, id ? `ch-${id}` : "live-search");
  }, [group, p.channels.length === 0]);
  // Back from a channel into a typed filter: the rows come once the search has run again, the cursor with them.
  useEffect(() => {
    if (searching || settled.trim() === "" || catsRef.current) return;
    const on = document.activeElement;
    if (on && on !== document.body) return;
    const id = back >= 0 ? memory.channel : shown[0]?.id;
    focusFirst(document, id ? `ch-${id}` : "live-search");
  }, [searching]);
  useEffect(() => { const id = setTimeout(() => setSettled(query), TYPING_PAUSE_MS); return () => clearTimeout(id); }, [query]);
  useEffect(() => () => { clearTimeout(timer.current); streamWarmer.forget(); }, []);

  /** The channel's row: the one in the preview (Android: the previewed channel), else the remembered one, else the first drawn. */
  const focusCurrentRow = (): boolean => {
    const ids = [preview?.id, memory.channel].filter((x): x is string => !!x);
    for (const id of ids) {
      const el = document.querySelector<HTMLElement>(`.home-rows [data-focus="ch-${cssId(id)}"]`);
      if (el) { el.focus(); return true; }
    }
    const first = document.querySelector<HTMLElement>(".home-rows [data-focus]");
    if (first) { first.focus(); return true; }
    return false;
  };
  /** ◀ from the card or the schedule under it: back to the programme's days when it is open, else to the list. */
  const cardLeave = () => {
    const day = document.querySelector<HTMLElement>(".home .gs-day.on");
    if (day && guideCh) { day.focus(); return; }
    focusCurrentRow();
  };
  const [plFolded, setPlFolded] = useState(plFoldedMemory);
  const plSections = (p.playlists?.length ?? 0) > 1 && p.playlistId ? p.playlists! : null;
  const plAt = plSections ? plSections.findIndex((x) => x.id === p.playlistId) : -1;
  /** OK on a playlist's line: the open one folds and unfolds, another one becomes the open one. */
  const pickPlaylist = (id: string) => {
    if (id === p.playlistId) { plFoldedMemory = !plFolded; setPlFolded(!plFolded); return; }
    plFoldedMemory = false; setPlFolded(false);
    p.onSelectPlaylist?.(id);
    setTimeout(() => focusFirst(document, `pl:${id}`), 60);
  };
  const plHead = (x: { id: string; name: string }) => {
    const here = x.id === p.playlistId, open = here && !plFolded;
    return (
      <button key={`pl:${x.id}`} class={`st-focusable home-cat home-pl${here ? " here" : ""}${open ? " unfolded" : ""}`} data-focus={`pl:${x.id}`}
        aria-expanded={open} onClick={() => pickPlaylist(x.id)}>
        <span class="home-cat-name">{x.name}</span>
        <span class="home-pl-mark"><SIcon name="CHEVRON_DOWN" size={22} /></span>
      </button>
    );
  };
  const focusSelectedCategory = () => {
    const box = document.querySelector(".home-cats");
    if (!box) return false;
    const all = Array.from(box.querySelectorAll<HTMLElement>("[data-focus]"));
    const el = all.find((e) => e.dataset.focus === `g:${group}`) ?? all.find((e) => e.dataset.focus?.startsWith("g:")) ?? all.find((e) => e.dataset.focus === `pl:${p.playlistId}`) ?? all[0];
    el?.focus();
    return !!el;
  };
  const openCats = () => {
    setCatsOpen(true);
    setTimeout(focusSelectedCategory, 0); // the next frame: the sheet is drawn
  };
  const closeCats = () => {
    setCatsOpen(false);
    focusCurrentRow();
  };
  const catsRef = useRef(catsOpen);
  catsRef.current = catsOpen;
  /** The categories came out for a pointer passing the edge: they go when it is past them, a focus on the list stays there. */
  const byPointer = useRef(false);
  if (!catsOpen) byPointer.current = false;
  const pointerPast = () => {
    if (!byPointer.current) return;
    if (document.activeElement?.closest(".home-cats")) closeCats(); else setCatsOpen(false);
  };
  if (p.entry) {
    p.entry.current = {
      enter: () => (catsRef.current ? focusSelectedCategory() : focusCurrentRow()),
      closeBeside: () => { if (!catsRef.current) return false; closeCats(); return true; },
      showBeside: () => { if (compact || catsRef.current) return; byPointer.current = true; setCatsOpen(true); },
      back: () => {
        if (p.left && p.onOpenLeft) { p.onOpenLeft(shown, leftAt.current ?? p.left.at); return true; }
        if (!manual || !preview) return false;
        p.onOpen(preview, shown);
        return true;
      },
    };
  }
  useEffect(() => () => { if (p.entry) p.entry.current = null; }, []);

  // The focus must never be lost: if a fast press left it on nothing (a row recycled under it, a list rebuilt), the next
  // arrow puts it back on the row in the preview, or on the open category, instead of doing nothing.
  const lost = useRef<() => boolean>(() => false);
  lost.current = () => (catsRef.current ? focusSelectedCategory() : focusCurrentRow());
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!(e.keyCode >= 37 && e.keyCode <= 40)) return;
      const a = document.activeElement as HTMLElement | null;
      if (a && a !== document.body && a.closest("[data-focus]")) return;
      if (a instanceof HTMLInputElement || document.querySelector("[data-modal]")) return;
      if (lost.current()) { e.preventDefault(); e.stopImmediatePropagation(); }
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, []);

  // Back while the focus is in the categories: a typed search is cleared first, then the sheet closes (before the
  // app's own Back, which would leave the screen). Back in a toolbar menu closes it and returns to its tool.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!isBack(e) || document.activeElement?.closest(".tb-rail")) return; // the menu over it all closes first
      // Back in the move window keeps the order, as it says there.
      if (moving) { e.stopPropagation(); e.preventDefault(); document.querySelector<HTMLElement>('[data-focus="mv-save"]')?.click(); return; }
      if (catLayer) { e.stopPropagation(); e.preventDefault(); const save = catLayer.kind === "move" ? document.querySelector<HTMLElement>('[data-focus="mv-save"]') : null; if (save) save.click(); else if (catLayer.kind === "restore") setCatLayer({ kind: "menu", name: catLayer.name }); else closeCatLayer(); return; }
      if (document.querySelector(".st-popup-layer[data-modal]")) return; // the text entry's own Back
      if (menu !== null) { e.stopPropagation(); e.preventDefault(); closeMenu(); return; }
      // The column beside the list closes on Back wherever the remote is (LiveGuideSide BackHandler); in it, it answers itself.
      // Off: the same, but in the column itself Back is answered there (its poster first).
      if (!cols && guideCh && !catsOpen && (compact || !guideActive) && !document.querySelector("[data-modal]")) { e.stopPropagation(); e.preventDefault(); closeGuide(); return; }
      const inCats = !!(document.activeElement as HTMLElement | null)?.closest(".home-cats");
      if (!(catsOpen && inCats)) return;
      e.stopPropagation(); e.preventDefault();
      if (catQuery !== "") { setCatQuery(""); setTimeout(() => focusFirst(document, "cat-search"), 0); return; }
      closeCats();
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, [catsOpen, catQuery, menu, shown, preview, catLayer, moving, guideCh, compact, cols, guideActive]);

  // The preview follows the cursor only after it has rested on a channel: listing fast must not open a stream per row.
  const onFocusChannel = (c: Channel) => {
    // The first row, focused by itself while the remembered one is still to come: nothing to remember yet.
    if (pendingKey !== null) { if (c.id === shown[0]?.id) { focusedRef.current = c; return; } pendingKey = null; late.current = false; }
    memory.channel = c.id;
    lastKey = rowKey(c);
    saveLast();
    focusedRef.current = c;
    // The middle column always shows the programme of the channel the cursor rests on (#760).
    // Compact: the column opens only on a tap (see onSchedule), it does not follow the finger's focus.
    if (!compact && (cols || guideCh)) { clearTimeout(guideFollow.current); guideFollow.current = setTimeout(() => runGate.wait(() => { if (focusedRef.current === c) setGuideCh(c); }), 150); }
    setAway(!manual && !!preview && c.id !== preview.id);
    clearTimeout(timer.current);
    // Not opened by resting: its stream is woken, so OK shows the picture at once (wake.ts).
    if (manual) { if (c.id !== preview?.id) streamWarmer.soon(c.url, c.headers, WARM_REST_MS); }
    else timer.current = setTimeout(() => {
      setDwelled(c);
      // It stays in the window when the viewer goes on to another list.
      if (recentLive) { pinnedId = c.id; setPreview(c); }
    }, DWELL_MS);
  };

  // 2.6.9 (#651): the list beside follows the category the cursor rests on, after a short pause (not on every step),
  // the categories staying open; OK or ▶ go into the list. The rest keeps rows passed on the way from loading channels.
  // Not state: a step through the categories need not draw the channels, the preview and the guide again.
  const catRest = useRef<string | null>(null);
  const catStop = useRef<(() => void) | null>(null);
  const followCat = () => {
    catStop.current?.();
    catStop.current = null;
    const catFocus = catRest.current;
    // Nor under a pointer the categories came out for: it may only be on its way over them, a press picks one.
    if (!catsOpen || byPointer.current || catFocus === null || catFocus === group || menu !== null || catLayer !== null) return;
    // Not under a held ▲ ▼: the pause before a remote's first repeat is as long as this rest.
    let off: (() => void) | undefined;
    const id = setTimeout(() => { off = runGate.wait(() => { memory.channel = preview?.id ?? null; setGroup(catFocus); }); }, CATEGORY_FOLLOW_MS);
    catStop.current = () => { clearTimeout(id); off?.(); };
  };
  const setCatFocus = (key: string | null) => { if (key === catRest.current) return; catRest.current = key; followCat(); };
  useEffect(() => { followCat(); return () => catStop.current?.(); }, [catsOpen, group, menu, catLayer]);
  const pickCategory = (key: string) => {
    // [groupNow], not [group]: a short OK is told from a long one a moment after the release, and the list may have
    // gone over to this very category meanwhile (followCat). Taken for another one, it left the focus on nothing.
    const here = key === groupNow.current;
    if (!here) { memory.channel = preview?.id ?? null; setGroup(key); }
    setCatsOpen(false);
    if (here) focusCurrentRow();
  };

  const [menuFrom, setMenuFrom] = useState<string>("live-sort");
  const openMenu = (m: NonNullable<typeof menu>, from: string) => { setMenuFrom(from); setMenu(m); };
  const closeMenu = () => { setMenu(null); setTimeout(() => focusFirst(document, menuFrom), 0); };
  const picks = useMemo(() => {
    const pick = PICKS.find((x) => x.id === menu);
    if (!pick) return [];
    const out: Array<{ c: Channel; title: string; start: number }> = [];
    for (const c of p.channels) {
      const on = guide.data.nowNext(c.id, guide.now).now;
      if (!on) continue;
      const text = `${on.title} ${on.desc ?? ""}`.toLowerCase();
      if (pick.words.some((w) => text.indexOf(w) >= 0)) out.push({ c, title: on.title, start: on.start });
    }
    return out.sort((a, b) => a.start - b.start).slice(0, PICK_LIMIT);
  }, [menu, p.channels, guide.data, guide.now]);

  if (p.channels.length === 0 && p.status.kind !== "loading") {
    return (
      <div class="screen empty">
        <div class="empty-title">{t("emptyTitle")}</div>
        <div class="empty-hint">{p.status.kind === "error" ? p.status.message : t("emptyHint")}</div>
        <div class="empty-actions">
          <button class="btn" data-focus="empty-add" onClick={p.onAddPlaylist}>{t("emptyAdd")}</button>
        </div>
      </div>
    );
  }

  const stop = (e: KeyboardEvent) => { e.preventDefault(); e.stopPropagation(); };
  const key = (e: KeyboardEvent, name: string, code: number) => e.key === name || e.keyCode === code;
  // The toolbar: ◀ on the search opens the categories; ▲ goes nowhere; ▼ lands on the current channel row; ▶ never
  // leaves the toolbar for the stage beside it (LiveScreen.kt focus rules).
  const onToolsKey = (e: KeyboardEvent) => {
    const id = (document.activeElement as HTMLElement | null)?.dataset.focus;
    // Compact: ▲ from the toolbar reaches the category chips (the TV has none: ▲ goes nowhere).
    if (key(e, "ArrowUp", 38)) { stop(e); focusFirst(document, compact ? `chip:${group}` : `look-${look}`); return; }
    if (key(e, "ArrowDown", 40)) { stop(e); if (!focusCurrentRow()) focusFirst(document); return; }
    if (key(e, "ArrowLeft", 37) && id === "live-search") { stop(e); openCats(); return; }
    if (key(e, "ArrowRight", 39) && id === "live-more") { stop(e); if (!compact) focusFirst(document, `look-${look}`); }
  };
  // The switch on the heading's line, right of the toolbar: ◀ from its first look and ▼ go back to the toolbar.
  const onLookKey = (e: KeyboardEvent) => {
    const dir = key(e, "ArrowLeft", 37) ? -1 : key(e, "ArrowRight", 39) ? 1 : 0;
    const down = key(e, "ArrowDown", 40);
    if (dir === 0 && !down && !key(e, "ArrowUp", 38)) return;
    stop(e);
    const at = looksFor(false).findIndex((x) => `look-${x}` === (document.activeElement as HTMLElement | null)?.dataset.focus);
    const to = looksFor(false)[at + dir];
    // An open programme has taken the toolbar with it: back to the channels then, as by ◀ from it.
    if (down || (dir < 0 && !to)) { if (!guideActive) focusFirst(document, "live-more"); else if (cols) leaveGuide(); else closeGuide(); } else if (dir !== 0 && to) focusFirst(document, `look-${to}`);
  };
  /** Another look: the programme that stood in the channels' place goes, so it never comes to stand over the next one. */
  const pickLook = (to: Look) => { clearTimeout(guideFollow.current); setGuideCh(null); setGuideActive(false); p.onLook(to); };
  // A row: ◀ the categories, ▶ the schedule under the preview, ▼ past the last row nowhere (▲ past the first: the toolbar).
  const onListKey = (e: KeyboardEvent) => {
    if (!(e.target as HTMLElement).closest?.("[data-index]")) return;
    // Tiles: ◀ ▶ walk the row; only past its first or last tile do they open the categories or the programme.
    if (tiles && (key(e, "ArrowLeft", 37) || key(e, "ArrowRight", 39))) {
      const tile = (e.target as HTMLElement).closest<HTMLElement>(".ltile");
      const next = key(e, "ArrowLeft", 37) ? tile?.previousElementSibling : tile?.nextElementSibling;
      if (next instanceof HTMLElement && next.classList.contains("ltile")) { stop(e); next.focus(); return; }
    }
    if (key(e, "ArrowLeft", 37)) { stop(e); if (!cols && !compact && guideCh) closeGuide(); else openCats(); return; }
    if (!cols && !compact && isBack(e) && guideCh) { stop(e); closeGuide(); return; }
    if (key(e, "ArrowRight", 39)) {
      stop(e);
      // No programme for this channel: ▶ goes straight to the card beside, not into an empty column (Android 2.7.2).
      if (focusedRef.current && !catsOpen && !hasLines(focusedRef.current, guide.data.of(focusedRef.current.id))) { focusFirst(document, "hp-0"); return; }
      if (focusedRef.current && !catsOpen) { clearTimeout(guideFollow.current); setGuideCh(focusedRef.current); setGuideActive(true); }
      return;
    }
    if (key(e, "ArrowDown", 40)) {
      stop(e); // the list handles every Down it can; this one is past the last row
      // Compact portrait: the menu is the bar under the list, so ▼ past the last row goes to it.
      if (compact && orient === "portrait") (document.querySelector<HTMLElement>(".tb-rail .active") ?? document.querySelector<HTMLElement>(".tb-rail [data-focus]"))?.focus();
    }
    // ▲ on the first channel: up to the search and buttons above the list, never across to the programme beside.
    if (key(e, "ArrowUp", 38) && (e.target as HTMLElement).closest?.("[data-index]")?.getAttribute("data-index") === "0") {
      stop(e);
      document.querySelector<HTMLElement>(".home-tools [data-focus], .home-tools button, .home-tools input")?.focus();
    }
  };
  // The categories: ▲/▼ walk them in order (the ends: see pastEnd), ▶ closes the sheet; ◀ is left to the app (the menu).
  const catPress = useRef(createOkHold()).current;
  const [hiddenOpen, setHiddenOpen] = useState(false);
  const hiddenCount = useContext(EditsContext).hidden.length;
  const catPager = useRef(createPager());
  const catEl = () => (document.activeElement as HTMLElement | null);
  const catKeyOf = (el: HTMLElement | null) => (el?.dataset.focus?.startsWith("g:") ? el.dataset.focus.slice(2) : null);
  /** A provider group has the menu; Favourites, All, Recent and Archive have none (LiveScreen.kt onCategoryLongSelect). */
  const hasCatMenu = (k: string | null): k is string => k !== null && k.charAt(0) !== "~";
  const onCatsKeyUp = (e: KeyboardEvent) => {
    if (e.key === "Enter" || e.keyCode === 13) {
      const k = catKeyOf(catEl());
      catPress.up(() => { if (k !== null) pickCategory(k); });
      return;
    }
    // CH+/CH-, rewind / forward move the highlight by the skip, a long press to the first / last (chNavPaging on the rail).
    const all = Array.from((e.currentTarget as HTMLElement).querySelectorAll<HTMLElement>('[data-focus^="g:"]'));
    const r = catPager.current.up(e, all.indexOf(catEl() as HTMLElement), all.length - 1);
    if (!r.handled) return;
    e.preventDefault(); e.stopPropagation();
    if (r.to !== null) all[r.to]?.focus();
  };
  const onCatsKey = (e: KeyboardEvent) => {
    byPointer.current = false; // the remote has taken over
    const k = catKeyOf(catEl());
    if (hasCatMenu(k)) {
      // OK held (or the Menu key) opens the category menu; a short OK picks it on the release.
      if (isMenuKey(e)) { stop(e); catPress.cancel(); setCatLayer({ kind: "menu", name: k }); return; }
      if (e.key === "Enter" || e.keyCode === 13) {
        stop(e);
        if (!catLayer) catPress.down(() => setCatLayer({ kind: "menu", name: k }), e.repeat);
        return;
      }
    }
    if (pagingDirection(e) !== 0 && catPager.current.down(e)) { stop(e); return; }
    if (key(e, "ArrowRight", 39)) { stop(e); closeCats(); return; }
    // The list lies under them, a little further to the left: ◀ would find its rows before the menu.
    if (key(e, "ArrowLeft", 37) && !compact && !(document.activeElement instanceof HTMLInputElement)) { stop(e); leftOfCats(document.activeElement)?.focus(); return; }
    const dir = key(e, "ArrowUp", 38) ? -1 : key(e, "ArrowDown", 40) ? 1 : 0;
    if (dir === 0) return;
    stop(e);
    const all = Array.from((e.currentTarget as HTMLElement).querySelectorAll<HTMLElement>("[data-focus]"));
    const at = all.indexOf(document.activeElement as HTMLElement);
    // With the looping list chosen a press goes round here too, over the search of the categories, and the held ▲ leads up to it, as in the channels (#6340).
    const first = all.findIndex((el) => el.dataset.focus?.startsWith("g:"));
    if (p.settings.listWrap && !e.repeat && first > 0 && (dir < 0 ? at === first : at === all.length - 1)) { all[dir < 0 ? all.length - 1 : first]?.focus(); return; }
    if (at + dir >= 0 && at + dir < all.length) { all[at + dir]?.focus(); return; }
    // ▲ over the first one: the search, the order and the guide's button above; held, round to the last. ▼ on the last: the first.
    const to = pastEnd(at, dir, all.length, { held: e.repeat, wrap: true, above: !compact, chosen: p.settings.listWrap });
    if (typeof to === "number") all[to]?.focus();
    else if (to === "leave" && dir < 0 && !compact) { setCatsOpen(false); focusFirst(document, "live-search"); }
  };
  // Edge scrolling in the categories: the focused row and one more stay in view (LiveStage.kt edgeScrollSpec).
  const catList = useRef<HTMLDivElement>(null);
  const onCatsFocus = (e: FocusEvent) => {
    const el = e.target as HTMLElement;
    setCatFocus(el.dataset.focus?.startsWith("g:") ? el.dataset.focus.slice(2) : null);
    const box = catList.current;
    if (!box || !box.contains(el)) return;
    keepRowsWhole(box, el);
  };
  const listKey = `${p.playlistId ?? ""}|${group}|${settled}|${sort}`;
  // Compact: the list is as tall as the room it has (the window changes with rotation and the soft keyboard).
  useLayoutEffect(() => {
    if (!compact) return;
    let late: ReturnType<typeof setTimeout> | undefined;
    const measure = () => { const h = rowsBox.current?.clientHeight ?? 0; if (h > 0) setRowsH(h); setRowsW(rowsBox.current?.clientWidth ?? 0); };
    // Once at once, once more after the layout attributes (orientation) have followed a rotation.
    const onSize = () => { measure(); clearTimeout(late); late = setTimeout(measure, 150); };
    onSize();
    window.addEventListener("resize", onSize);
    window.addEventListener("orientationchange", onSize);
    return () => { window.removeEventListener("resize", onSize); window.removeEventListener("orientationchange", onSize); clearTimeout(late); };
  }, [compact, orient, sidePane, listKey, p.channels.length === 0]);
  // Compact: the chosen category's chip stays in view.
  useEffect(() => {
    if (!compact) return;
    const box = chipsBox.current;
    const el = box?.querySelector<HTMLElement>(`[data-focus="chip:${group}"]`);
    if (box && el) box.scrollLeft = Math.max(0, el.offsetLeft - (box.clientWidth - el.offsetWidth) / 2);
  }, [compact, group, groupItems.length]);
  const chooseChip = (key: string) => { if (key !== group) { memory.channel = preview?.id ?? null; setGroup(key); } };
  const playing = (p.settings.preview || manualAll) && !p.paused ? preview?.id ?? null : null;
  const empty = shown.length === 0;
  // Back from the player with the picture going on: the list stands at once beside it.
  const [over] = useState(() => !!preview && canTake(preview.url));
  const emptyText = settled.trim() !== "" ? t("homeNoChannelsFound", { q: settled.trim() }) : p.channels.length === 0 ? t("homeNoPlaylist") : t("homeNoChannelsHere");

  const pvClass = previewClass(pvSize);
  /** The playlist's name stands in a tile only when the joined list has more than one. */
  const named = showsMarks(mixed, ui.marks);
  /** The light build draws the tile at the styles' own size and scales it as a whole: nothing in it is scaled once more. */
  const tileStyle = OLD_TV ? { "--ts": "1", "--tt": String(tileText(tilePitch / tileScale - 10, 1, p.settings.fontSize)), "--tc": String(TILES_PER_ROW) }
    : { "--th": `${tilePitch - 12}px`, "--ts": String(tileScale), "--tt": String(tileText(tilePitch - 12, tileScale, p.settings.fontSize)), "--tc": String(TILES_PER_ROW) };
  const lines = OLD_TV ? tileLines(tilePitch / tileScale - 10, 1, Math.max(60, Math.min(140, p.settings.fontSize)) / 100, named)
    : tileLines(tilePitch - 12, tileScale, tileText(tilePitch - 12, tileScale, p.settings.fontSize), named);
  /** Three columns: the middle one is never empty, also before the cursor has moved. */
  const sideCh = cols ? guideCh ?? preview ?? shown[Math.max(0, back)] ?? null : null;

  return (
    <div class={`screen home${over ? " over" : ""}`}>
      <div class={`home-side${compact && sidePane ? " with-pane" : ""}${shape ? " home-3col" : ""}${!shape && guideCh ? " home-guide" : ""}${shape && guideActive ? " guide-on" : ""}${pvClass}`} onFocusIn={() => { if (catsRef.current) setCatsOpen(false); }}>
        <h1 class="home-title">{groupLabel}</h1>
        {compact ? null : <LookTools class="home-look" now={look} kept={keptLook} onPick={pickLook} onKeyDown={onLookKey} />}
        <div class="home-list">
          <div class="home-tools" onKeyDown={onToolsKey as unknown as (e: Event) => void} onFocusIn={() => clearTimeout(timer.current)}>
            <SearchEntry id="live-search" value={query} placeholder={t("homeSearchIn", { name: groupLabel })}
              entryTitle={t("homeSearchIn", { name: groupLabel })} entryHint={t("searchChannelsHint")}
              results=".home-rows .vlist"
              onDone={(v) => { setQuery(v); setSettled(v); }} />
            {compact ? <LookTools class="home-look" now={look} kept={keptLook} narrow onPick={pickLook} /> : null}
            <button class="st-focusable st-tool boxed home-tool" data-focus="live-sort" aria-label={t("homeSortTitle")} onClick={() => openMenu("sort", "live-sort")}>
              <StageIcon name="sort" size={20} /><span class="st-tool-value">{sort === "provider" ? t("homeProvider") : t(SORT_TEXT[sort].name)}</span>
            </button>
            <button class="st-focusable st-tool boxed home-tool" data-focus="live-more" aria-label={t("homeMoreTitle")} onClick={() => openMenu("more", "live-more")}>
              <StageIcon name="more" size={20} />
            </button>
          </div>
          {/* The phone and the tablet: the search field first, the categories under it. */}
          {compact ? (
            <div class="home-chips" ref={chipsBox} role="tablist" aria-label={t("homeCategories")}>
              <button class="st-focusable home-chip all" data-focus="chip-all" aria-label={t("homeCategories")} onClick={openCats}><Icon name="list" size={24} /></button>
              {groupItems.map((g) => (
                <button key={g.key} class={`st-focusable home-chip${g.key === group ? " sel" : ""}`} data-focus={`chip:${g.key}`} role="tab" aria-selected={g.key === group}
                  onClick={() => chooseChip(g.key)}><span>{g.label}</span></button>
              ))}
            </div>
          ) : null}
          <div class={`home-rows${tiles ? ` in-tiles${lines.name > 1 ? " two-names" : ""}${lines.prog > 1 ? " two-progs" : ""}` : ""}${zoom ? ` rows-zoom${zoom.tight ? " rows-tight" : ""}` : ""}`} style={tiles ? tileStyle : !zoom && rowPitch !== ROW_PITCH ? { "--lh": `${rowPitch}px`, "--ls": "1", "--lt": "1" } : undefined} key={listKey} ref={rowsBox} onKeyDown={onListKey as unknown as (e: Event) => void}>
            {p.channels.length === 0 ? <ListSkeleton /> : searching ? <LoadingState title={t("gssSearching")} /> : empty ? (
              <div class="home-empty">
                <StageIcon name="tv" size={72} />
                <div class="home-empty-text">{emptyText}</div>
              </div>
            ) : tiles ? (
              // A list of its own per category: the one before it must not leave its scroll behind (#3229).
              <VirtualList key={`tiles.${group}.${compact ? `${rowsH}.${TILES_PER_ROW}` : 0}.${orderRev}.${landed}`}
                items={tileRows} rowHeight={tilePitch} height={compact ? rowsH : LIST_HEIGHT} toTop={compact ? t("homeToTop") : undefined} pageSize={3} room={1} columns wrap={p.settings.listWrap} above initialIndex={Math.max(0, Math.floor(Math.max(0, back) / TILES_PER_ROW))}
                idOf={(row) => `tr-${row[0]?.id ?? ""}`}
                renderRow={(row, r) => (
                  <div class={`ltiles${OLD_TV ? " whole" : ""}`} style={OLD_TV ? zoomStyle(tileScale) : undefined}>
                    {row.map((c, k) => (
                      <ChannelRow key={c.id} variant="tile" showPlaylist={mixed} onMove={startMove} canMove={canMove} moveOwn={moveOwn} channel={c} index={r * TILES_PER_ROW + k} number={perGroup ? undefined : group === FAV ? favNumbers.get(c.id) : numbers.get(c.id)} favorite={isFavorite(p.favorites, c)}
                        previewing={sidePane && playing === c.id} watched={watchedIds.has(c.id)}
                        onOpen={(ch) => okChannel(ch, false)} onFav={p.onFav} onFocus={onFocusChannel}
                        onSchedule={compact ? (ch) => { clearTimeout(timer.current); setGuideCh(ch); setGuideActive(true); } : undefined} />
                    ))}
                    {/* The last row keeps the width of its tiles. */}
                    {row.length < TILES_PER_ROW ? Array.from({ length: TILES_PER_ROW - row.length }, (_, k) => <span class="ltile-gap" key={`-${k}`} />) : null}
                  </div>
                )}
              />
            ) : (
              <VirtualList key={`${group}.${compact ? rowsH : 0}.${orderRev}.${landed}`}
                items={shown} rowHeight={compact ? rowC : rowPitch} height={compact ? rowsH : LIST_HEIGHT} pageSize={10} room={1} endJump={group !== ALL} wrap={p.settings.listWrap} above initialIndex={Math.max(0, back)}
                toTop={compact ? t("homeToTop") : undefined}
                idOf={(c) => `ch-${c.id}`}
                renderRow={(c, i) => (
                  <ChannelRow variant="live" zoom={zoom?.zoom} showPlaylist={mixed} onMove={startMove} canMove={canMove} moveOwn={moveOwn} channel={c} index={i} number={perGroup ? undefined : group === FAV ? favNumbers.get(c.id) : numbers.get(c.id)} favorite={isFavorite(p.favorites, c)}
                    previewing={sidePane && playing === c.id} opened={shape && guideActive && (guideCh ?? preview)?.id === c.id} watched={watchedIds.has(c.id)}
                    onOpen={(ch) => okChannel(ch, !cols)} onFav={p.onFav} onFocus={onFocusChannel}
                    onSchedule={compact ? (ch) => { clearTimeout(timer.current); setGuideCh(ch); setGuideActive(true); } : undefined} />
                )}
              />
            )}
          </div>
        </div>
        {/* Three columns (#760): channels, the programme of the one under the cursor, the picture. Kept while the
            categories are open: all three slide right together (Android). "Back" in it goes back to the channels. */}
        {!cols && guideCh ? (
          <GuideSide channel={guideCh} at={p.left?.channel.id === guideCh.id ? p.left.at : null} art={artSettings} onClose={closeGuide} onLeave={closeGuide} active={guideActive} onLine={setLineProg} onRight={() => focusFirst(document, "hp-0")}
            onWatch={(c) => { closeGuide(); clearTimeout(timer.current); p.onOpen(c, shown); }}
            onArchive={(c, prog) => { closeGuide(); p.onArchive?.(c, prog, shown); }}
            onUpcoming={(c, prog) => p.onUpcoming?.(c, prog, shown)} />
        ) : null}
        {sideCh ? (
          <GuideSide channel={sideCh} at={p.left?.channel.id === sideCh.id ? p.left?.at : null} art={artSettings} onClose={leaveGuide} onLeave={leaveGuide} active={guideActive} onLine={setLineProg} onRight={() => focusFirst(document, "hp-0")}
            onWatch={(c) => { setGuideActive(false); clearTimeout(timer.current); p.onOpen(c, shown); }}
            onArchive={(c, prog) => { setGuideActive(false); p.onArchive?.(c, prog, shown); }}
            onUpcoming={(c, prog) => p.onUpcoming?.(c, prog, shown)} />
        ) : null}
        {sidePane ? (
          <PreviewPane channel={p.paused ? null : preview} left={p.left ?? null} onLeftAt={(at) => { leftAt.current = at; }} away={away} pinned={manualAll} settings={p.settings}
            number={preview ? (perGroup || group === FAV ? (perGroup ? shown : favs).findIndex((c) => c.id === preview.id) + 1 || undefined : numbers.get(preview.id)) : undefined}
            onBack={cardLeave}
            onProgramme={(c, prog) => p.onUpcoming?.(c, prog, shown)} prog={guideActive ? lineProg : null} progOf={guideCh ?? preview}
            onCardLeave={cardLeave}
            onGuide={compact && preview ? () => { setGuideCh(preview); setGuideActive(true); } : undefined} />
        ) : null}
      </div>

      {/* A press outside the categories closes them and does nothing else. */}
      <div class={`home-cats-scrim${catsOpen ? " open" : ""}`} onClick={closeCats} onMouseMove={pointerPast} aria-hidden="true" />
      {/* Built once and only shown and hidden (2.6.3), over the list: no long first frame on ◀. */}
      {(
          <aside class={`home-cats${catsOpen ? " open" : ""}${compact ? "" : `${cols ? " cols" : ""}${pvClass}`}`} aria-hidden={!catsOpen} onKeyDown={onCatsKey as unknown as (e: Event) => void} onKeyUp={onCatsKeyUp as unknown as (e: Event) => void}
            onFocusIn={onCatsFocus as unknown as (e: Event) => void} onFocusOut={() => setCatFocus(null)}>
            <div class="home-cats-title">
              {t("homeCategories")}
              {compact ? <button class="st-focusable home-cats-close" data-focus="cats-close" aria-label={t("sa_settings_close")} onClick={closeCats}><Icon name="close" size={24} /></button> : null}
            </div>
            <div class="home-cats-list" ref={catList}>
              {catSearch ? (
                <div class="home-cats-search">
                  <SearchEntry id="cat-search" value={catQuery} placeholder={t("homeSearchCategories")}
                    entryTitle={t("homeSearchCategories")} entryHint="" results=".home-cats-list"
                    onDone={(v) => setCatQuery(v)} />
                </div>
              ) : null}
              {plSections ? plSections.slice(0, plAt + 1).map(plHead) : null}
              {/* One flat list, no wrapper around a category: Preact puts moved wrappers in the wrong place, and another
                  playlist's line ended up among the open one's groups (#5450). */}
              {((plSections && plFolded) || !(catsBuilt || catsOpen) ? [] : catShown).reduce<JSX.Element[]>((out, g) => {
                const meta = catMeta.get(g.key);
                const i = meta ? meta.at : -1;
                if (i === firstGroup && catQuery.trim() === "") out.push(<div class="home-cats-head" key="__groups__">{t("homeGroups")}</div>);
                out.push(
                    <button key={`g:${g.key}`} class={`st-focusable home-cat${g.key === group ? " sel" : ""}`} data-focus={`g:${g.key}`}
                      {...(hasCatMenu(g.key) ? holdProps(() => setCatLayer({ kind: "menu", name: g.key })) : {})}
                      onContextMenu={hasCatMenu(g.key) ? ((e: Event) => { e.preventDefault(); e.stopPropagation(); setCatLayer({ kind: "menu", name: g.key }); }) : undefined}
                      aria-pressed={g.key === group} onClick={() => { if (holdSpent()) return; pickCategory(g.key); }}>
                      <GroupIcon id={g.key} size={28} />
                      <span class="home-cat-name">{g.label}</span>
                      <span class="home-cat-count">{meta ? meta.count : g.count}</span>
                    </button>,
                );
                return out;
              }, [])}
              {plSections ? plSections.slice(plAt + 1).map(plHead) : null}
            </div>
          </aside>
      )}

      <Presence show={catLayer?.kind === "menu"}>
        {(out) => (
          <CategoryMenu name={catLayer?.name ?? ""} closing={out} onClose={() => closeCatLayer()}
            onMove={() => setCatLayer({ kind: "move", name: catLayer?.name ?? "" })}
            onHide={() => {
              const n = catLayer?.name ?? "";
              setCatLayer(null);
              const next = besideCategory(groupItems.map((g) => g.key), n) ?? ALL;
              if (group === n) { memory.channel = null; setGroup(next); }
              setCats(hideCategory(cats, n));
              setTimeout(() => focusFirst(document, `g:${next}`), 0);
            }}
            onRestore={() => setCatLayer({ kind: "restore", name: catLayer?.name ?? "" })} />
        )}
      </Presence>
      <Presence show={catLayer?.kind === "restore"}>
        {(out) => (
          <RestoreConfirm name={catLayer?.name ?? ""} state={cats} closing={out}
            onRestore={() => { setCats(restoreAll()); closeCatLayer(); }} onClose={() => setCatLayer({ kind: "menu", name: catLayer?.name ?? "" })} />
        )}
      </Presence>
      <Presence show={catLayer?.kind === "move"}>
        {(out) => {
          const names = groupItems.filter((g) => !g.key.startsWith("~")).map((g) => g.key);
          return (
            <MoveOrder title={t("kp_move")} names={names} start={Math.max(0, names.indexOf(catLayer?.name ?? ""))} closing={out}
              onCancel={() => closeCatLayer()} onSave={(order) => { setCats({ ...cats, order }); closeCatLayer(); }} />
          );
        }}
      </Presence>
      <Presence show={moving !== null}>
        {(out) => (
          <MoveOrder title={t("cmMove")} names={moveList.map((c) => c.id)} labels={new Map(moveList.map((c) => [c.id, c.name]))}
            start={Math.max(0, moveList.findIndex((c) => c.id === moving?.id))} closing={out} onCancel={() => endMove()} onSave={(ids) => endMove(ids)} />
        )}
      </Presence>
      <Presence show={menu === "sort" || menu === "rows" || menu === "size"}>
        {(out) => (
          <ListLook step={menu === "rows" || menu === "size" ? menu : "sort"} onStep={() => {}} onClose={closeMenu} closing={out}
            settings={p.settings} onSettings={p.onSettings} sort={sort} onSort={setSort} />
        )}
      </Presence>
      <Presence show={menu === "more"}>
        {(out) => (
          <Menu title={t("homeMoreTitle")} width={760} onClose={closeMenu} closing={out} className="home-menu">
            {PICKS.map((x) => (
              <MenuItem key={x.id} id={`pick-${x.id}`} lead={<SIcon name={PICK_ICON[x.id]} size={28} />} text={t("homePickNow", { what: t(x.label) })}
                onClick={() => setMenu(x.id)} />
            ))}
            {p.adultLocked !== null && p.adultLocked !== undefined ? (
              <MenuItem id="more-adult" lead={<SIcon name="EYE_OFF" size={28} />}
                text={t(p.adultLocked ? "sa_live_adult_open" : "sa_live_adult_close")}
                value={p.adultLocked ? t("sa_profiles_pin") : undefined}
                onClick={() => { setMenu(null); setTimeout(() => { focusFirst(document, menuFrom); p.onAdult?.(); }, 0); }} />
            ) : null}
            {compact ? null : <LookItems settings={p.settings} onStep={(x) => setMenu(x as "rows" | "size")} />}
            <MenuItem id="more-hidden" lead={<SIcon name="EYE_OFF" size={28} />} text={t("cmHidden")} value={hiddenCount > 0 ? String(hiddenCount) : undefined}
              onClick={() => { setMenu(null); setHiddenOpen(true); }} />
            <FocusOnOpen id="pick-sport" />
          </Menu>
        )}
      </Presence>
      <Presence show={hiddenOpen}>
        {(out) => <HiddenChannels closing={out} onClose={() => { setHiddenOpen(false); setTimeout(() => focusFirst(document, menuFrom), 0); }} />}
      </Presence>
      <Presence show={menu !== null && menu !== "sort" && menu !== "more" && menu !== "rows" && menu !== "size"}>
        {(out) => {
          const pick = PICKS.find((x) => x.id === menu);
          return (
            <Menu title={t("homePickNow", { what: pick ? t(pick.label) : "" })} subtitle={t("homePickHint")} width={760} onClose={closeMenu} closing={out} className="home-menu">
              {picks.length === 0 ? <MenuItem id="pick-none" text={t("homeNoChannelsHere")} disabled /> : picks.map((x) => (
                <MenuItem key={x.c.id} id={`pickc-${x.c.id}`} lead={<LiveDot />} text={x.c.name} value={x.title}
                  onClick={() => { setMenu(null); p.onOpen(x.c, allListFor(x.c, p.channels)); }} />
              ))}
              <FocusOnOpen />
            </Menu>
          );
        }}
      </Presence>
    </div>
  );
}

/** Puts the focus into a menu that has just opened: on [id], else its first row. */
function FocusOnOpen({ id }: { id?: string }) {
  const ref = useRef<HTMLSpanElement>(null);
  useEffect(() => {
    const box = ref.current?.closest(".st-menu");
    if (box) focusFirst(box, id && box.querySelector(`[data-focus="${id}"]`) ? id : undefined);
  }, []);
  return <span ref={ref} hidden />;
}

/** The LIVE_DOT glyph of the "On now" rows: a dot inside a ring. */
function LiveDot() {
  return (
    <svg class="st-icon" viewBox="0 0 24 24" width={28} height={28} fill="currentColor" aria-hidden="true">
      <circle cx="12" cy="12" r="4" /><path d="M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Zm0 2a7 7 0 1 1 0 14 7 7 0 0 1 0-14Z" />
    </svg>
  );
}


/** Channel rows standing in while the playlist loads (LiveStage.kt ChannelListSkeleton, still on a weak TV). */
function ListSkeleton() {
  return (
    <div class="home-skel" aria-hidden="true">
      {Array.from({ length: 8 }, (_, i) => (
        <div class="home-skel-row" key={i}>
          <i style={{ width: "40px", height: "16px", borderRadius: "4px" }} />
          <i style={{ width: "76px", height: "54px", borderRadius: "4px" }} />
          <span>
            <i style={{ width: "220px", height: "18px", borderRadius: "4px" }} />
            <i style={{ width: "300px", height: "12px", borderRadius: "4px", marginTop: "8px" }} />
          </span>
        </div>
      ))}
    </div>
  );
}
