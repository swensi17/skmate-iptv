import { isFavorite } from "../state/favorites";
import { COMPACT_ROWS, type Settings } from "../state/settings";
import { sorted, type Sort, useSort } from "../state/listSort";
import { ListLook, type LookStep } from "./ListLook";
import { OLD_TV } from "../platform/oldTv";
import { rowNeed, rowZoom, textScale } from "./rowFit";
import { useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { createPortal } from "@skmate/ui";
import { wholeRows } from "./posterGrid";
import { groupsOf, type Channel } from "@skmate/core";
import { streamWarmer, WARM_REST_MS } from "@skmate/player";
import { loadCategories, withoutHidden } from "../state/categories";
import { channelNumbers } from "../state/channelNumbers";
import { followList } from "../state/followList";
import type { Programme } from "@skmate/epg";
import { focusFirst, Icon, isBack, memoRow, pastEnd, Presence, runGate, useSettled, useStageHeight, VirtualList, type IconName } from "@skmate/ui";
import { t, type Key } from "../i18n";
import { channelKey } from "../state/favorites";
import { GuideContext } from "../state/GuideContext";
import { UiContext } from "../state/UiContext";
import { ChannelLogo } from "./ChannelLogo";
import { CountdownRing, useDwell, useTick } from "./PlayerChrome";
import { useProgrammeArt, type ArtSettings, type ProgrammeArt } from "../state/tmdb";
import { PosterViewer, ProgDetails } from "./ProgrammeArt";
import { hasLines } from "./dayLines";
import { GuideSide } from "./GuideSide";
import { categoryList, rememberLivePlace } from "./LiveView";
import { panelList } from "../state/panelList";
import { GroupIcon, StageIcon } from "./GroupIcon";
import { createOkHold } from "../okHold";
import { ChannelMenu } from "./ChannelMenu";
import { FAV_ORDER, loadChannelOrder, mergeOrder, orderChannels, saveChannelOrder } from "../state/channelOrder";
import { editKey } from "../state/channelEdits";
import { MoveOrder } from "./CategoryMenu";
import { moveIn } from "../state/moveIn";
import { NoGuide } from "./PreviewPane";
import { COLS_WINDOW_W, HOME_WINDOW, previewClass, type PreviewSize, previewSizeOf } from "./previewSize";
import { DaysTag } from "./DaysTag";
import { holdProps } from "./longPress";
import { useFocusInside } from "./focusInside";
import { Marquee, PlaylistCorner, Title, zoomStyle } from "./ChannelRow";
import { markOf, mixesPlaylists } from "../state/playlistMark";
import { clock } from "../time";
import { Ticks } from "./Spinner";
import { focusSurvivor, rowsAround } from "../state/hideFocus";
import "./player.css";

/** The two panels over the picture: ◀ the channels of the playing category, ▶ the recently watched. */
export type PanelTab = "channels" | "history";
/** Places of the app the side menu over the picture leads to. */
export type Go = "live" | "kino" | "guide" | "sport" | "search";

/** Stage geometry (1728×972 mpx) of TvBoxDock (TvBoxChannelPanel.kt:76-87) and the columns beside it. */
const STAGE_W = 1728;
const DOCK_LEFT = 680;
const DOCK_TOP = 36;
const CATS_W = 440;
const MENU_W = 84;
/** A channel row is 92 high with 4 between; the list fills the column under its title (36 + 31 + 14 above, 10 below). */
const ROW = 92;
/** The room the list has; it holds whole rows, taller ones for a large text size. */
const LIST_EDGES = 36 + 31 + 14 + 10;
/** A phone (layout "compact"): lower rows as on the channels screen, the list as tall as the screen allows. */
const ROW_PHONE = 68;
const phone = (): boolean => typeof document !== "undefined" && document.documentElement.dataset.layout === "compact";
const phoneListH = (): number => Math.max(ROW_PHONE * 3, Math.floor((window.innerHeight - 72) / ROW_PHONE) * ROW_PHONE);
const CATS_EDGES = 30 + 50 + 10;
/** DwellTiming: a channel rests 1.5 s before 3-2-1. */
const CHANNEL_QUIET_MS = 1500;
const CATEGORY_FOLLOW_MS = 450;
/** Steps closer than this are a held (or hammered) key. */
const RUN_MS = 350;
/** OK held this long on a channel opens its programme instead of tuning it. */

export interface DockRect { x: number; y: number; w: number; h: number }

/** The picture's corner while the panel is open: right of the list (and of the categories), 36 from the top. */
/** Where the channels screen's preview card is from the top (home.css .hp-pane), in the same stage pixels. */
const HOME_TOP = 120;
const COLS_LIST_W = 440;
const COLS_GUIDE_W = 644;
export function dockRect(inset: number, menu: number, cols = false, size: PreviewSize = 0): DockRect {
  if (cols) {
    // Three columns (2.7.1, as TiviMate): the picture at the right, the programme between it and the list.
    const w = COLS_WINDOW_W[size];
    // With the categories open all three columns slide right together (Android); the picture goes partly off.
    return { x: STAGE_W - 36 - w + inset + menu, y: DOCK_TOP, w, h: Math.round((w * 9) / 16) };
  }
  // One layout with the channels screen (2.7.2): the picture exactly where and as big as the screen's preview.
  const { x, w } = HOME_WINDOW[size];
  return { x: Math.round(x) + inset + menu, y: HOME_TOP, w: Math.round(w), h: Math.round((w * 9) / 16) };
}

/** The picture [by] px narrower, still 16:9: no black bars above and below it. */
const narrowed = (r: DockRect, by: number): DockRect => (by ? { ...r, w: r.w - by, h: Math.round(((r.w - by) * 9) / 16) } : r);

/** The category the panel was last on: reopening it lands there while the picture still plays from it. */
const memory: { key: string | null } = { key: null };

/** [head]: the "Groups" heading between the viewer's own lists and the provider's groups, as on the channels screen. */
interface CatItem { key: string; label: string; count: number; channels: readonly Channel[]; head?: boolean }

/** The side menu over the picture (StageRail.kt, TV-box): Home, Sport, Guide, Search, and the gear. */
const RAIL: Array<[string, IconName, Key, Go | "home" | "settings"]> = [
  ["home", "home", "tbNavHome", "home"],
  ["sport", "sports", "navSport", "sport"],
  ["guide", "epg", "navGuide", "guide"],
  ["search", "search", "navSearch", "search"],
  ["more", "settings", "tbNavMore", "settings"],
];

/**
 * The TV-box player's panel (TvBoxChannelPanel.kt + TvBoxPlayerPanels.kt): dark glass over everything but the
 * picture's corner, the channel list on the left, under the picture the focused channel and its day. ◀ in the
 * channels opens the categories beside them (◀ again the side menu); ▶ walks back. OK watches; resting on a row
 * plays it in the corner after 3-2-1 (the live preview setting); Back closes, back to the channel that was on.
 * [onDock] tells the player where the picture goes, so it is laid out there once (never animated: a TV's hardware
 * video plane does not follow a transform).
 */
export function PlayerPanel(p: {
  kind: PanelTab;
  /** Opened by the "archive" key (#951): the playing channel's programme with its archive days, at once. */
  archive?: boolean;
  /** Opened by the "all channels" key: the whole playlist, not the category that plays. */
  everything?: boolean;
  closing: boolean;
  /** The list the player steps through now, the playing channel in it. */
  channels: readonly Channel[];
  catalog: readonly Channel[];
  playing: Channel;
  /** The recorded moment that plays: the playing channel's programme opens there, not at what is on now. Null: live. */
  at?: number | null;
  recents: readonly Channel[];
  favorites: ReadonlySet<string>;
  /** "Live preview": a channel the focus rests on plays in the corner. */
  preview: boolean;
  /** Settings › switch by itself: off, resting on a channel never counts down. */
  dwell?: boolean;
  /** Settings › Recently watched: in that list the channel the cursor rests on plays, whatever [dwell] says. */
  recentPreview?: boolean;
  /** The picture is opening a channel: a spinner in its window. */
  loading: boolean;
  /** OK on a channel: it plays and the panel closes. */
  onPick: (c: Channel, list: readonly Channel[]) => void;
  /** The 3-2-1 on a row ran out: it plays in the corner, the panel stays. */
  onPreview: (c: Channel, list: readonly Channel[]) => void;
  /** Back: the panel closes. */
  /** [byBack]: closed with the Back key, not by an arrow or the cross. */
  onDismiss: (byBack?: boolean) => void;
  onGo: (to: Go) => void;
  onSettings: () => void;
  /** Settings › channel list loops: ▼ on the last channel goes to the first. */
  wrap?: boolean;
  onDock: (rect: DockRect | null) => void;
  settings: Settings;
  /** The list's own menu: channels on screen, the window's size; the channels screen keeps the same ones. */
  onLook: (s: Settings) => void;
  /** The list that plays was put in another order. */
  onOrder: (list: readonly Channel[]) => void;
  /** TMDB and the posters switch: the poster and story of a film or series on air under the picture (2.5.3). */
  art: ArtSettings;
  /** OK on an aired programme under the picture: it plays from the archive and the panel closes (2.5.3). */
  onArchive: (c: Channel, p: Programme, list: readonly Channel[]) => void;
  /** Favourite on or off from the channel's menu (long OK). */
  onFav: (c: Channel) => void;
  /** OK on a programme still to come: the app asks about a reminder over the picture. */
  onUpcoming?: (c: Channel, p: Programme, list: readonly Channel[]) => void;
  /** A recording plays: "Watch" on its own channel leaves it for the broadcast. */
  onLive?: (() => void) | undefined;
  /** Settings › interests: the groups the viewer likes first, as on the channels screen. */
  interests?: string[];
  /** Settings › player › "Programme beside the channel list" (2.7.1): three columns. */
  columns?: boolean;
}) {
  const stageH = useStageHeight();
  const listRoom = stageH - LIST_EDGES;
  const saved = p.settings;
  const [sort, setSort] = useSort();
  const [look, setLook] = useState<LookStep | null>(null);
  const lookRef = useRef(false);
  lookRef.current = look !== null;
  const closeLook = () => { setLook(null); setTimeout(() => focusFirst(document, "pl-look"), 30); };
  // Settings › channels on screen: the same number here as on the channels screen (#5976).
  const wantRows = phone() ? 0 : saved.channelRows || (saved.channelView === "compact" && !p.columns && !OLD_TV ? COMPACT_ROWS : 0);
  const textK = textScale(saved.fontSize);
  const row = wantRows > 0 ? Math.floor(listRoom / wantRows) : wholeRows(Math.max(ROW, rowNeed(textK)), listRoom);
  const fit = wantRows > 0 ? rowZoom(row, textK) : null;
  const catRow = wholeRows(56, stageH - CATS_EDGES);
  const catsH = Math.floor((stageH - CATS_EDGES) / catRow) * catRow;
  const ui = useContext(UiContext);
  const { data } = useContext(GuideContext);
  const now = useTick(30_000);
  const history = p.kind === "history";

  // Counts the orders saved here, so the categories and the list are built anew (channel menu › Move).
  const [orderRev, setOrderRev] = useState(0);
  // The categories: the very list of the channels screen (LiveView categoryList), the same items in the same order and
  // with the same marks: Favourites and Recently watched always (empty too), Catch-up, All channels, the groups.
  const cats = useMemo<CatItem[]>(() => {
    const order = loadChannelOrder();
    const favs = orderChannels(p.catalog.filter((c) => isFavorite(p.favorites, c)), order[FAV_ORDER]);
    const archive = p.catalog.filter((c) => (c.catchupDays ?? 0) > 0);
    const groups = groupsOf(p.catalog);
    const byName = new Map(groups.map((g) => [g.name, g.channels] as const));
    const kept = loadCategories();
    const all = withoutHidden(p.catalog, groups, kept);
    const list: CatItem[] = categoryList(all, favs.length, p.recents.length, p.interests ?? [], kept, { groups, archived: archive.length }, saved).map((g) => ({
      key: g.key, label: g.label || "—", count: g.count,
      channels: g.key === "~fav" ? favs : g.key === "~recent" ? p.recents : g.key === "~archive" ? archive : g.key === "~all" ? all
        : orderChannels(byName.get(g.key) ?? [], order[g.key]),
    }));
    const first = list.findIndex((c) => !c.key.startsWith("~"));
    if (first >= 0) list.splice(first, 0, { key: "~groups-head", label: t("homeGroups"), count: 0, channels: [], head: true });
    return list;
  }, [p.catalog, p.favorites, p.recents, p.interests, orderRev]);
  // The category the playing list is: the one picked here last, else the playing channel's own group, else all.
  const inOrder = (channels: readonly Channel[], by: Sort = sort) => sorted(channels, by, p.recents);
  const whole = useMemo(() => (p.everything ? inOrder(cats.find((c) => c.key === "~all")?.channels ?? p.catalog) : null), []);
  // The same channels, in whatever order they stand.
  const playingList = (c: CatItem) => {
    if (c.head || c.channels.length !== p.channels.length) return false;
    const ids = new Set(p.channels.map((x) => x.id));
    return c.channels.every((x) => ids.has(x.id));
  };
  const initialKey = useMemo(() => {
    if (whole) return "~all";
    const has = (key: string | null) => key !== null && cats.some((c) => c.key === key && c.channels.some((x) => x.id === p.playing.id));
    // The one picked here only while it is still the list that plays: a category just looked through is not (#3333).
    if (has(memory.key) && cats.some((c) => c.key === memory.key && playingList(c))) return memory.key as string;
    // The list the channel plays from is one of the categories (Favourites, Recently watched, a group): the panel names
    // that one, not the channel's own folder (2.8.9: opened from Favourites, the panel said "Эфирные").
    const same = p.channels.length < p.catalog.length ? cats.find(playingList) : undefined;
    if (same && has(same.key)) return same.key;
    // "~all" only while it is listed (Settings › Вид экрана › Категории); else the first category playing this channel.
    const all = cats.some((c) => c.key === "~all") ? "~all" : cats.find((c) => !c.head && c.channels.some((x) => x.id === p.playing.id))?.key ?? "~all";
    if (p.channels.length === p.catalog.length) return all;
    if (has(memory.key)) return memory.key as string;
    return has(p.playing.group) ? p.playing.group : all;
  }, []);
  const [catKey, setCatKey] = useState<string>(initialKey);
  const [list, setList] = useState<readonly Channel[]>(() => {
    if (history) return p.recents;
    if (whole) return whole;
    const open = panelList(p.channels, p.playing, initialKey, cats);
    return open === p.channels ? open : inOrder(open);
  });
  // A channel hidden, renamed or given a logo from its menu here: the list on screen follows the playlist.
  const catalogWas = useRef(p.catalog);
  useEffect(() => {
    if (catalogWas.current === p.catalog) return;
    catalogWas.current = p.catalog;
    setList((cur) => followList(cur, p.catalog, p.playing));
  }, [p.catalog]);
  const title = history ? t("tbRecent") : cats.find((c) => c.key === catKey)?.label ?? t("tbChannels");

  const [catsOpen, setCatsOpen] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const inset = catsOpen ? CATS_W : 0;
  const menu = menuOpen ? MENU_W : 0;
  const cols = !!p.columns && !history;
  // The categories narrow the list; a large window (Settings › preview window) is the usual one meanwhile, as on the channels screen.
  const chosen = phone() ? 0 : previewSizeOf(saved);
  const size = catsOpen && !cols ? 0 : chosen;
  const full = dockRect(0, 0, cols, size);
  // The side menu pushes the screen right: the picture and what is under it give up its width, nothing leaves the edge.
  const dock = narrowed(full, menu); // the group is pushed by the menu as a whole (tp-group), the picture with it
  // Before the first draw: the panel was seen with the picture still full screen behind its hole.
  useLayoutEffect(() => { p.onDock(narrowed(dockRect(0, menu, cols, size), menu)); }, [menu, cols, size]);
  useLayoutEffect(() => () => p.onDock(null), []);

  // Focus is kept by channel: on opening, and back from the categories, the playing one.
  const [focused, setFocused] = useState<Channel | null>(p.playing);
  // ▶ on a channel: its programme with the archive's days as a column, the same as on the channels screen (#735).
  const [guideCh, setGuideCh] = useState<Channel | null>(() => (p.archive && !p.columns ? p.playing : null));
  const guideOpen = useRef(false);
  /** The programme was opened over the picture by its own key: Back from it is Back to the picture, not to a list nobody opened (#6288). */
  const straight = useRef(!!p.archive);
  const okHold = useRef(createOkHold()).current;
  const [menuCh, setMenuCh] = useState<Channel | null>(null);
  const closeMenuCh = () => { const c = menuCh; setMenuCh(null); setTimeout(() => focusFirst(document, `pc-${c?.id}`), 30); };
  // "Move": the same window as on the channels screen, for the favourites or a provider group.
  const [movingCh, setMovingCh] = useState<Channel | null>(null);
  const movingRef = useRef(false);
  movingRef.current = movingCh !== null;
  const shownKey = history ? "~recent" : catKey;
  const moveOwn = shownKey !== "~fav" && shownKey.charAt(0) === "~";
  const moveKey = (c: Channel) => moveIn(shownKey, c.group, false, (key) => (key === shownKey ? list : cats.find((x) => x.key === key)?.channels ?? []).length);
  const moveList = movingCh ? cats.find((x) => x.key === moveKey(movingCh))?.channels ?? [] : [];
  const endMove = (ids?: string[]) => {
    const c = movingCh;
    setMovingCh(null);
    if (!c) return;
    if (ids) {
      const byId = new Map(moveList.map((x) => [x.id, x]));
      const next = ids.map((id) => byId.get(id) as Channel);
      const order = loadChannelOrder();
      const key = moveKey(c) ?? c.group;
      const at = key === "~fav" ? FAV_ORDER : key;
      saveChannelOrder({ ...order, [at]: mergeOrder(order[at], next.map(editKey)) });
      if (!moveOwn) setList(inOrder(next));
      setOrderRev((n) => n + 1);
    }
    setFocused(c);
    setTimeout(() => focusFirst(document, `pc-${c.id}`), 60);
  };
  // Three columns: the programme follows the list; ▶ or a held OK put the remote into it, ◀ or Back out again.
  const [colActive, setColActive] = useState(() => !!p.archive && !!p.columns);
  const [cardProg, setCardProg] = useState<Programme | null>(null);
  guideOpen.current = guideCh !== null || colActive;
  // As on the channels screen: the list shrinks to its logos only while the focus is in the programme (with its days).
  useFocusInside(colActive, ".tp-mid, .tp-under", () => setColActive(false));
  // The line the remote was on in the programme stands in the card only while the programme is open: left with ◀, the
  // card follows the list again (it stayed on the last line, #2223).
  const leaveCol = () => { straight.current = false; setColActive(false); setCardProg(null); setTimeout(() => focusFirst(document, `pc-${focused?.id}`), 0); };
  const closeGuide = () => { straight.current = false; const c = guideCh; setGuideCh(null); setCardProg(null); setTimeout(() => focusFirst(document, `pc-${(c ?? focused)?.id}`), 0); };
  // Each channel's place, once per list: looked up on every step, a walk through thousands of channels was not.
  const places = useMemo(() => { const m = new Map<string, number>(); list.forEach((c, i) => m.set(c.id, i)); return m; }, [list]);
  const mixed = useMemo(() => mixesPlaylists(list), [list]);
  const start = places.get(p.playing.id) ?? 0;
  const listActive = !catsOpen && !menuOpen;
  // Picked here: the channels screen under the player follows to this category, so Back lands there.
  const keepPlace = (c: Channel) => { if (!history) rememberLivePlace(catKey, c.id); };
  const pick = (c: Channel) => { keepPlace(c); p.onPick(c, list); };
  const watchLive = (c: Channel) => { if (c.id === p.playing.id && p.onLive) { keepPlace(c); p.onLive(); } else pick(c); };
  const choose = (c: Channel) => { if (!p.preview && c.id !== p.playing.id) { keepPlace(c); p.onPreview(c, list); } else pick(c); };
  // With the preview off (the default) the picture stays on its channel however long the cursor rests: no countdown. OK on another
  // channel puts it in the picture (the panel stays), OK on the channel in the picture closes the panel.
  // The same number as on the channels screen (the place in the whole playlist), or the place in this list when that is chosen.
  const numberOf = channelNumbers(p.catalog);
  const perGroup = saved.numberPerGroup === true;
  const follows = (p.recentPreview === true && (history || catKey === "~recent")) || (!history && p.preview && p.dwell === true);
  const dwell = useDwell(focused?.id ?? null, follows && listActive && !!focused && focused.id !== p.playing.id,
    CHANNEL_QUIET_MS, () => { if (focused) p.onPreview(focused, list); });
  // Not opened by resting: the channel under the cursor is woken for the OK to come.
  useEffect(() => {
    if (focused && listActive && !follows && focused.id !== p.playing.id) streamWarmer.soon(focused.url, focused.headers, WARM_REST_MS);
    return () => streamWarmer.forget();
  }, [focused?.id, listActive, follows]);

  // ---- Under the picture (2.5.3): the focused channel once it rests (120 ms), its programme with its poster and story.
  const [head, setHead] = useState<Channel | null>(p.playing);
  // A held ▲ ▼: a step takes a slow TV about as long as the 120 ms, so every row passed drew its programme, asked for its
  // story and poster. While steps follow each other closely it waits until the list stands still.
  const movedAt = useRef(0);
  useEffect(() => {
    if (!focused) return;
    const t = Date.now(), running = t - movedAt.current < RUN_MS;
    movedAt.current = t;
    let off: (() => void) | undefined;
    const id = setTimeout(() => { off = runGate.wait(() => setHead(focused)); }, head ? (running ? RUN_MS : 120) : 0);
    return () => { clearTimeout(id); off?.(); };
  }, [focused?.id]);
  const [big, setBig] = useState<ProgrammeArt | null>(null);
  const poster = useRef(false);
  poster.current = big !== null;

  // Categories: the playing list's category focused first. 2.6.9 (#667): resting ~300 ms on another shows its channels
  // beside at once, the categories staying open and the picture playing on; OK or ▶ go into the list.
  const [catFocus, setCatFocus] = useState<string | null>(null);
  // Another category opens on the playing channel, else the last one watched that is in it, else its first (Android 2.9.7).
  const landing = (channels: readonly Channel[]): Channel | null => {
    const ids = new Map(channels.map((c) => [c.id, c] as const));
    const seen = [p.playing, ...p.recents].find((c) => ids.has(c.id));
    return (seen ? ids.get(seen.id) : channels[0]) ?? null;
  };
  const showCat = (key: string) => {
    const item = cats.find((c) => c.key === key);
    if (!item) return;
    memory.key = key;
    setCatKey(key);
    const next = inOrder(item.channels);
    setList(next);
    setFocused(landing(next));
  };
  useEffect(() => {
    if (!catsOpen || menuOpen || catFocus === null || catFocus === catKey) return;
    let off: (() => void) | undefined;
    const id = setTimeout(() => { off = runGate.wait(() => showCat(catFocus)); }, CATEGORY_FOLLOW_MS);
    return () => { clearTimeout(id); off?.(); };
  }, [catFocus, catsOpen, menuOpen, catKey]);
  const pickCat = (key: string) => {
    const item = cats.find((c) => c.key === key);
    if (!item) return;
    memory.key = key;
    setCatKey(key);
    const next = inOrder(item.channels);
    setList(next);
    setFocused(landing(next));
    setCatsOpen(false);
  };

  const focusRail = () => setTimeout(() => focusFirst(document, "pr-home"), 30);
  const focusCats = () => setTimeout(() => focusFirst(document, `pg:${catKey}`), 30);
  useEffect(() => { if (menuOpen) focusRail(); }, [menuOpen]);

  // The panel's own keys, after the player's (which leaves them alone while a panel is open).
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const left = e.key === "ArrowLeft" || e.keyCode === 37;
      const right = e.key === "ArrowRight" || e.keyCode === 39;
      const up = e.key === "ArrowUp" || e.keyCode === 38;
      const down = e.key === "ArrowDown" || e.keyCode === 40;
      const ok = e.key === "Enter" || e.keyCode === 13;
      const back = isBack(e);
      if (back && e.repeat) return; // a held Back is counted by installDpad (about a second closes the app), not a new Back
      // The move window takes its own keys; Back keeps the order, as it says there.
      if (movingRef.current) {
        if (back) { e.stopPropagation(); e.preventDefault(); document.querySelector<HTMLElement>('[data-focus="mv-save"]')?.click(); }
        return;
      }
      if ((document.activeElement as HTMLElement | null)?.closest?.(".card-stops")) return; // the card takes its own keys
      if (guideOpen.current) return; // the programme column takes its own keys
      // The poster over the whole screen: nothing behind it moves; OK or Back closes it, back on the poster.
      if (poster.current) {
        if (left || right || up || down || ok || back) {
          e.stopPropagation(); e.preventDefault();
          if ((ok || back) && !e.repeat) setBig(null);
        }
        return;
      }
      // The list's menu over the panel: the remote walks it, Back closes it alone.
      if (lookRef.current) { if (back) { e.stopPropagation(); e.preventDefault(); closeLook(); } return; }
      const onLook = (document.activeElement as HTMLElement | null)?.dataset.focus === "pl-look";
      if (onLook && (up || down || right)) { e.stopPropagation(); e.preventDefault(); if (down) focusFirst(document, `pc-${focused?.id}`); return; }
      // OK on a channel: a press tunes it on release, a hold opens its programme with the archive (#761, #768).
      const onRow = (document.activeElement as HTMLElement | null)?.dataset.focus?.startsWith("pc-");
      // ▲ on the first channel: the list's own button over it, as on the channels screen (a list that loops: the held ▲).
      if (up && onRow && !history && !menuOpen && !catsOpen && (document.activeElement as HTMLElement).dataset.focus === `pc-${list[0]?.id}`
        && pastEnd(0, -1, list.length, { held: e.repeat, wrap: !!p.wrap, above: true, chosen: true }) === "leave") { e.stopPropagation(); e.preventDefault(); focusFirst(document, "pl-look"); return; }
      // The ends are walls, unless the list loops: then the list itself takes a fresh press round (#4011).
      const wall = !p.wrap || e.repeat || list.length < 2;
      if (up && wall && onRow && !menuOpen && !catsOpen && list.length > 0 && (document.activeElement as HTMLElement).dataset.focus === `pc-${list[0]!.id}`) { e.stopPropagation(); e.preventDefault(); return; }
      // ▼ on the last channel stays there: the programme beside is reached by ▶ only.
      if (down && wall && onRow && !menuOpen && !catsOpen && list.length > 0 && (document.activeElement as HTMLElement).dataset.focus === `pc-${list[list.length - 1]!.id}`) { e.stopPropagation(); e.preventDefault(); return; }
      if (ok && onRow && !menuOpen && !catsOpen && focused) {
        e.stopPropagation(); e.preventDefault();
        const c = focused;
        // Held: the channel's menu, the same as on the channels screen; its programme stays on ▶.
        okHold.down(() => setMenuCh(c), e.repeat);
        return;
      }
      // ▲ ▼ in the side menu stay in it, the ends are walls: never down into the categories beside (#889).
      if (menuOpen && (up || down)) {
        e.stopPropagation(); e.preventDefault();
        const items = Array.from(document.querySelectorAll<HTMLElement>(".tp-rail [data-focus]"));
        const at = items.indexOf(document.activeElement as HTMLElement);
        const next = items[Math.max(0, Math.min(items.length - 1, (at < 0 ? 0 : at) + (down ? 1 : -1)))];
        next?.focus();
        return;
      }
      if (!left && !right && !back) return;
      e.stopPropagation();
      e.preventDefault();
      if (menuOpen) {
        if (left) return; // the menu is the deepest layer
        setMenuOpen(false); // ▶ or Back: to the screen's entry, the categories when they are open
        if (catsOpen) focusCats();
        return;
      }
      if (catsOpen) {
        if (left) { setMenuOpen(true); return; }
        setCatsOpen(false); // ▶ or Back: the channels again, on the playing one
        setFocused(list.find((c) => c.id === p.playing.id) ?? focused);
        return;
      }
      if (back) { p.onDismiss(true); return; }
      if (left) { if (history) p.onDismiss(); else { setCatFocus(catKey); setCatsOpen(true); } return; }
      // ▶ in the list: the channel's programme with the archive's days, as on the channels screen (#735).
      if (right && !e.repeat && focused) {
        // No programme for this channel: ▶ goes straight to the card beside, not into an empty column (Android 2.7.2).
        if (!hasLines(focused, data.of(focused.id))) { focusFirst(document, "tc-0"); return; }
        if (cols) setColActive(true); else setGuideCh(focused);
      }
    };
    const onKeyUp = (e: KeyboardEvent) => {
      if (!(e.key === "Enter" || e.keyCode === 13) || movingRef.current || lookRef.current) return;
      if (okHold.up(() => { if (focused) choose(focused); })) { e.stopPropagation(); e.preventDefault(); }
    };
    document.addEventListener("keydown", onKey, true);
    document.addEventListener("keyup", onKeyUp, true);
    return () => { document.removeEventListener("keydown", onKey, true); document.removeEventListener("keyup", onKeyUp, true); };
  }, [p.wrap, menuOpen, catsOpen, history, catKey, list, focused, p.playing.id, p.preview, head, cols, look]);

  const rail = (go: Go | "home" | "settings") => {
    if (go === "home") { setMenuOpen(false); p.onDismiss(); return; } // Home is the picture itself
    if (go === "settings") { p.onSettings(); return; }
    p.onGo(go);
  };

  /** ◀ from the programme card: back to the programme's days when it is open, else to the channel's row. */
  const leaveCard = () => {
    const day = document.querySelector<HTMLElement>(".tp .gs-day.on") ?? document.querySelector<HTMLElement>(".tp .gs [data-focus]");
    if (day && (guideCh || colActive)) { day.focus(); return; }
    const row = focused ? document.querySelector<HTMLElement>(`[data-focus="pc-${focused.id}"]`) : null;
    row?.focus();
  };
  /** [c] is the channel whose recording plays: the moment on screen. */
  const recordedAt = (c: Channel): number | null => (p.at != null && c.id === p.playing.id ? p.at : null);
  const underTop = dock.y + dock.h + 24;
  const underBox = { left: `${dock.x}px`, top: `${underTop}px`, width: `${dock.w}px` };
  return (
    <div class={`tp${p.closing ? " out" : ""}${cols ? " tp-cols" : " tp-home"}${previewClass(size)}${!cols && guideCh ? " tp-home-guide" : ""}${cols && colActive ? " tp-guide-on" : ""}`} role="dialog" aria-label={title}>
      {guideCh ? (
        <div class="tp-guide">
          <GuideSide channel={guideCh} at={recordedAt(guideCh)} art={p.art} active onClose={() => (straight.current ? p.onDismiss(true) : closeGuide())} onLeave={closeGuide} onLine={setCardProg} onRight={() => focusFirst(document, "tc-0")}
            onWatch={(c) => { setGuideCh(null); watchLive(c); }}
            onArchive={(c, prog) => { setGuideCh(null); p.onArchive(c, prog, list); }}
            onUpcoming={(c, prog) => p.onUpcoming?.(c, prog, list)} />
        </div>
      ) : null}
      {menuCh ? (
        <ChannelMenu
          channel={menuCh} favorite={isFavorite(p.favorites, menuCh)} closing={false} onClose={closeMenuCh}
          onFav={() => { p.onFav(menuCh); closeMenuCh(); }}
          onHide={(hide) => { const ids = rowsAround("pc-", menuCh.id); hide(); setMenuCh(null); setTimeout(() => focusSurvivor(ids), 30); }}
          moveOwn={moveOwn} onMove={moveKey(menuCh) ? () => { setMovingCh(menuCh); setMenuCh(null); } : undefined}
          onWatch={() => { setMenuCh(null); watchLive(menuCh); }}
          onSchedule={() => { const c = menuCh; setMenuCh(null); setTimeout(() => { if (!hasLines(c, data.of(c.id))) { focusFirst(document, `pc-${c.id}`); return; } if (cols) setColActive(true); else setGuideCh(c); }, 30); }}
        />
      ) : null}
      <Presence show={look !== null}>
        {(out) => (
          <ListLook step={look ?? "main"} onStep={setLook} onClose={closeLook} closing={out} settings={saved} onSettings={p.onLook} sort={sort}
            onSort={(v) => {
              setSort(v);
              const cat = cats.find((c) => c.key === catKey);
              if (!cat) return;
              const next = inOrder(cat.channels, v);
              setList(next);
              if (playingList(cat)) p.onOrder(next);
            }} />
        )}
      </Presence>
      {movingCh ? createPortal(
        <MoveOrder title={t("cmMove")} names={moveList.map((c) => c.id)} labels={new Map(moveList.map((c) => [c.id, c.name]))}
          start={Math.max(0, moveList.findIndex((c) => c.id === movingCh.id))} closing={false} onCancel={() => endMove()} onSave={(ids) => endMove(ids)} />,
        document.getElementById("app") ?? document.body,
      ) : null}
      {menuOpen ? (
        <nav class="tp-rail" aria-label={t("playerMenu")}>
          {RAIL.map(([id, icon, label, go]) => (
            <button key={id} class={`tp-rail-item${id === "home" ? " sel" : ""}`} data-focus={`pr-${id}`} aria-label={t(label)} onClick={() => rail(go)}>
              <Icon name={icon} size={32} />
            </button>
          ))}
        </nav>
      ) : null}
      <div class={`tp-group${menuOpen ? " menu" : ""}`}>
        <div class={`tp-in${history ? " from-right" : ""}`}>
          <div class="tp-hole" style={{ left: `${dock.x}px`, top: `${dock.y}px`, width: `${dock.w}px`, height: `${dock.h}px` }} />
          {p.loading ? <div class="tp-spin" style={{ left: `${dock.x}px`, top: `${dock.y}px`, width: `${dock.w}px`, height: `${dock.h}px` }}><div class="spinner"><Ticks /></div></div> : null}
          <div class={`tp-list tp-shift${catsOpen ? " narrow" : ""}`} style={{ transform: `translateX(${inset}px)` }}>
            <div class="tp-title">{title}{phone() ? <button class="tp-close" aria-label={t("sa_settings_close")} onClick={() => p.onDismiss()}><Icon name="close" size={22} /></button> : null}</div>
            {history ? null : (
              <button class="st-focusable st-tool boxed tp-look" data-focus="pl-look" aria-label={t("sa_settings_channel_view")} onClick={() => setLook(phone() ? "sort" : "main")}>
                <StageIcon name="more" size={20} />
              </button>
            )}
            <div class={`tp-rows${fit?.tight ? " rows-tight" : ""}`}>
              {list.length === 0 ? <div class="tp-none">{t("recentEmpty")}</div> : (
                <VirtualList
                  key={`${p.kind}|${catKey}|${listActive}|${orderRev}|${row}|${sort}`} items={list} rowHeight={phone() ? ROW_PHONE : row} height={phone() ? phoneListH() : Math.floor(listRoom / row) * row} wrap={p.wrap} room={1} autofocus={listActive}
                  initialIndex={focused ? places.get(focused.id) ?? 0 : start}
                  idOf={(c) => `pc-${c.id}`}
                  renderRow={(c, i) => {
                    const lit = focused?.id === c.id;
                    const counting = c.id !== p.playing.id && dwell.n > 0 && lit;
                    return (
                      <PanelRow zoom={fit?.zoom} showPlaylist={mixed} channel={c} index={i} number={perGroup || (catKey === "~fav" && !history) ? i + 1 : numberOf.get(c.id) ?? i + 1} now={now} playing={c.id === p.playing.id} opened={head?.id === c.id}
                        lit={lit && !colActive && guideCh === null} count={counting ? dwell.n : 0} countFrom={counting ? dwell.startedAt : 0}
                        onFocus={() => setFocused(c)} onClick={() => choose(c)} onMenu={() => { setFocused(c); setMenuCh(c); }} />
                    );
                  }}
                />
              )}
            </div>
          </div>
          {cols && head && !menuOpen && !catsOpen ? (
            <div class="tp-mid tp-shift" style={{ transform: `translateX(${inset}px)` }}>
              <GuideSide channel={head} at={recordedAt(head)} art={p.art} compact active={colActive} onClose={() => (straight.current ? p.onDismiss(true) : leaveCol())} onLeave={leaveCol} onLine={setCardProg} onRight={() => focusFirst(document, "tc-0")}
                onWatch={(c) => { setColActive(false); watchLive(c); }}
                onArchive={(c, prog) => { setColActive(false); p.onArchive(c, prog, list); }}
                onUpcoming={(c, prog) => p.onUpcoming?.(c, prog, list)} />
            </div>
          ) : null}
          <div class="tp-under" style={underBox}>
            {head ? <ProgCard channel={guideCh ?? head} prog={guideCh || colActive ? cardProg : null} now={recordedAt(guideCh ?? head) ?? now} art={p.art} onLeave={leaveCard} onPoster={setBig} /> : null}
          </div>
        </div>
        {catsOpen ? (
          <div class="tp-cats">
            <div class="tp-cats-title">{t("tbCategories")}</div>
            <VirtualList
              key="cats" items={cats} rowHeight={catRow} height={catsH} autofocus={!menuOpen} wrap
              initialIndex={Math.max(0, cats.findIndex((c) => c.key === catKey))}
              idOf={(c) => `pg:${c.key}`} skip={(c) => !!c.head}
              renderRow={(c) => c.head ? <div class="tp-cats-head">{c.label}</div> : (
                <button class={`st-focusable st-sheet-item${c.key === catKey ? " sel" : ""}`} data-focus={`pg:${c.key}`}
                  onFocus={() => setCatFocus(c.key)} onClick={() => pickCat(c.key)}>
                  <GroupIcon id={c.key} size={28} />
                  <span class="st-sheet-item-text">{c.label}</span>
                  <span class="st-count">{c.count}</span>
                </button>
              )}
            />
          </div>
        ) : null}
      </div>
      {/* The poster over the whole screen, from OK on it; focus goes back to it when it closes. */}
      {big ? <PosterViewer art={big} /> : null}
    </div>
  );
}

/**
 * Under the picture in three columns: the programme the remote is on in the column, else what is on the channel now:
 * its title (two lines), its time, how far it has got and what is left while it is on, its description.
 */
function ProgCard({ channel, prog, now, art: artSettings, onLeave, onPoster }: { channel: Channel; prog: Programme | null; now: number; art: ArtSettings; onLeave?: () => void; onPoster?: (a: ProgrammeArt) => void }) {
  const { data } = useContext(GuideContext);
  const p = prog ?? data.nowNext(channel.id, now).now;
  const poster = useProgrammeArt(p?.title ?? null, artSettings);
  const [desc, setDesc] = useState<string | undefined>(p?.desc);
  useEffect(() => {
    let live = true;
    setDesc(p?.desc);
    if (p) data.describe(channel.id, p).then((d) => { if (live) setDesc(d); });
    return () => { live = false; };
  }, [p, channel.id]);
  if (!p) return <NoGuide />;
  const on = p.start <= now && now < p.stop;
  const done = on ? Math.max(0, Math.min(1, (now - p.start) / Math.max(1, p.stop - p.start))) : 0;
  return (
    <div class="tp-card">
      <div class="tp-card-title"><Title text={p.title} /></div>
      <div class="tp-card-time">
        <span>{clock(p.start)} – {clock(p.stop)}</span>
        {on ? <span class="tp-card-bar"><i style={{ width: `${(done * 100).toFixed(1)}%` }} /></span> : null}
        {on ? <span>{t("tbMinutes", { n: Math.max(0, Math.round((p.stop - now) / 60_000)) })}</span> : null}
      </div>
      {desc || poster ? <div class="tp-card-around"><ProgDetails prefix="tc" text={desc ?? ""} posterUrl={poster?.posterUrl} width={130} onLeave={onLeave} onPoster={poster && onPoster ? () => onPoster(poster) : undefined} /></div> : null}
    </div>
  );
}

/**
 * A channel of the player's list. Drawn again only when its own data changes (memoRow): a step redraws the two rows
 * whose focus moved, not every row over the picture.
 */
const PanelRow = memoRow(function PanelRow(p: {
  channel: Channel; index: number; now: number; playing: boolean; opened: boolean;
  /** Focused, with the list in charge: its lines scroll. */
  lit: boolean;
  /** The 3-2-1 before the picture follows the cursor (0: none) and when it began. */
  count: number; countFrom: number;
  /** The number to show: the channel's place in the whole playlist (as on the channels screen), or its place in this list. */
  number: number;
  /** The whole row drawn at this size: a set number of channels on screen. */
  zoom?: number | undefined;
  /** The list mixes playlists: the row names its own. */
  showPlaylist: boolean;
  onFocus: () => void; onClick: () => void;
  onMenu: () => void;
}) {
  const ui = useContext(UiContext);
  const plMark = ui.marks && p.showPlaylist ? markOf(ui.marks, p.channel.id) : null;
  const { data } = useContext(GuideContext);
  const c = p.channel, i = p.index;
  const settled = useSettled(); // under a held ▲ ▼ the words alone, the logo and the archive tag after (see runGate)
  const on = ui.program ? data.nowNext(c.id, p.now) : { now: null, next: null, progress: 0 };
  return (
    <button class={`st-row tp-row${ui.program && (on.now || on.next || !settled) ? " has-prog" : ""}${(c.catchupDays ?? 0) > 0 ? " has-days" : ""}${p.playing ? " playing" : ""}${p.opened ? " opened" : ""}${i === 0 ? " st-row-first" : ""}${plMark ? " pl-marked" : ""}`} data-focus={`pc-${c.id}`} style={zoomStyle(p.zoom)} onFocus={p.onFocus} onClick={p.onClick}
      {...holdProps(p.onMenu)} onContextMenu={(e) => { e.preventDefault(); e.stopPropagation(); p.onMenu(); }}>
      {/* The number on the logo's top right corner, as on the channels screen (one look for both lists). */}
      {ui.logos ? <span class="tp-row-logo">{settled ? <ChannelLogo channel={c} /> : <span class="logo-tile wait" />}{ui.numbers && ui.onLogo !== false ? <span class="lrow-num">{p.number}</span> : null}</span> : null}
      <span class="tp-row-text">
        <span class="tp-row-name">{ui.numbers && (!ui.logos || ui.onLogo === false) ? <span class="n">{p.number}</span> : null}<Marquee class="t" text={c.name} on={p.lit} /></span>
        {on.now ? (
          <>
            <Marquee class="tp-row-prog" text={on.now.title} on={p.lit} />
            <span class="tp-row-bar"><i style={{ width: `${Math.round(on.progress * 100)}%` }} /></span>
          </>
        ) : ui.program ? (
          // A gap in the guide: the next programme with its time, as the column beside already lists it (#3341).
          <span class="tp-row-prog">{on.next ? `${clock(on.next.start)} ${on.next.title}` : t("tbNoGuideShort")}</span>
        ) : null}
      </span>
      {p.count > 0 ? <span class="tp-row-end"><CountdownRing n={p.count} totalMs={3000} startedAt={p.countFrom} /></span>
        : p.playing ? <span class="tp-row-end" aria-label={t("tbLive")}><Icon name="pause" size={30} /></span> : null}
      {settled && (c.catchupDays ?? 0) > 0 ? <DaysTag days={c.catchupDays as number} extra=" tp-row-days" /> : null}
      {plMark ? <PlaylistCorner mark={plMark} on={p.lit} /> : null}
      <span class="mini-num">{p.number}</span>
      {on.now ? <span class="mini-bar"><i style={{ width: `${Math.round(on.progress * 100)}%` }} /></span> : null}
    </button>
  );
});
