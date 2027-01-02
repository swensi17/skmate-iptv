import { Marquee } from "./ChannelRow";
import { isFavorite } from "../state/favorites";
import { UiContext } from "../state/UiContext";
import { useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { hasArchive, type Channel } from "@skmate/core";
import type { GuideData, Programme } from "@skmate/epg";
import { Button, createPager, focusFirst, memo, focusWithoutScroll, Icon, isBack, isMenuKey, logoGate, Menu, MenuItem, useLayout, useOwnBack } from "@skmate/ui";
import { t } from "../i18n";
import { channelKey } from "../state/favorites";
import { channelNumbers, placesInGroups } from "../state/channelNumbers";
import { markOf } from "../state/playlistMark";
import { GuideContext } from "../state/GuideContext";
import type { GuideStatus } from "../state/useGuide";
import type { Settings } from "../state/settings";
import {
  cellsIn, cursorStep, followCursor, gapAround, gapsIn, guideWindow, programmeAt, pxAt, ROW_GAP, ROW_STEP, SLOT_MIN, stepScroll, timeAt,
  sampled,
} from "../state/guideGrid";
import { FAVORITE_ROWS, guideGroups, keepGuideGroup, openingGroup, rowsOf } from "../state/guideGroup";
import { clock, dayText } from "../time";
import { GuideCompact } from "./GuideCompact";
import { logosOf, pickLogo } from "./logoPick";
import { PreviewVideo } from "./PreviewPane";
import { Ticks } from "./Spinner";
import { holdProps } from "./longPress";
import { lastTuned, tunedTo } from "../state/guidePlace";
import "./guide.css";
import type { Look } from "../state/guideLook";
import { LookTools } from "./LookTools";
import { GUIDE_WINDOW_H, previewClass, type PreviewSize, previewSizeOf } from "./previewSize";

/*
 * The TV Guide, ported 1:1 from the Android app's TV-box look (features/epg/EpgScreen.kt, GuideStage.kt, GuideCore.kt):
 * the video top left (640×360) and the programme under the cursor beside it; the day and the ruler with the blue "now"
 * chip and line; slim rows of channel labels and programme cells. No control line, no key hints (TvBoxNav).
 *
 * Each row's programmes are one focus target with a time cursor, as on Android: row stage (the light bar on the row,
 * ▲ ▼ rows, ◀ leaves for the menu, ▶ or OK enter the row) and cell stage (◀ ▶ programme by programme, OK watches, Back
 * returns to row stage). Holding OK opens the programme menu.
 *
 * Fast on a 2019 TV: only the rows in view exist, and only the cells near the view; the strips and the labels sit on
 * planes moved by `transform`, so a scroll is one style change; a row repaints only when its own props change.
 */

/** The stage is 1728 mpx wide; `fx(n)` = n of 1920 of its width, as Android's `fx`. */
const W = 1728;
const fx = (n: number) => (W * n) / 1920;
/**
 * The channel column: number, logo and name. As wide as the longest name needs (no empty band before the programmes
 * when the names are short), between 260 and 420 of 1920 (296 was about six letters); the longest tenth may be cut.
 */
const LABEL_MIN = (W * 260) / 1920;
const LABEL_MAX = (W * 420) / 1920;
const NAMES_MEASURED = 400;

/** The column's width for these names: the widest of them (measured once per list) with the number and the logo. */
function labelWidth(names: readonly string[], numLeft: number): number {
  // Nine names in ten fit whole: a few very long ones would widen the column for all; they run as a marquee when chosen.
  let widest = 0;
  try {
    const ctx = document.createElement("canvas").getContext("2d");
    if (ctx) {
      // The names' own font (the app's), so the measure is the drawn width.
      ctx.font = `700 21px ${getComputedStyle(document.body).fontFamily || "sans-serif"}`;
      const widths: number[] = [];
      // A few hundred of them, from the whole list, tell the same width: three thousand held the guide back as it opened.
      for (const name of sampled(names, NAMES_MEASURED)) widths.push(ctx.measureText(name).width);
      widths.sort((a, b) => a - b);
      widest = widths.length > 0 ? (widths[Math.floor((widths.length - 1) * 0.9)] as number) : 0;
    }
  } catch { widest = LABEL_MAX; }
  // padding 8, the number column, the logo 64 + 14, the name, a little air before the programmes
  return Math.round(Math.max(LABEL_MIN, Math.min(LABEL_MAX, 8 + numLeft + 78 + widest + 14)));
}
const LEFT = fx(48);
/** Whole rows only: seven, the air under them left to the page (the eighth showed a strip of its top); fewer under a larger picture. */
const viewHeight = (size: PreviewSize): number => Math.floor((972 - (44 + GUIDE_WINDOW_H[size] + 30 + 48) + ROW_GAP) / ROW_STEP) * ROW_STEP - ROW_GAP;
/** Android clips the strip 40 past its right edge, so the last cell runs a little under the screen's margin. */
const CLIP_EXTRA = 40;
/** Cells are kept this far beyond the view, so a step of the cursor rarely has to build new ones. */
const OVERSCAN_X = 220;
const PREVIEW_DELAY_MS = 700;
/** With the preview on, the picture follows the row the cursor rests on this long (the channels screen's dwell). */
const PREVIEW_DWELL_MS = 600;
const HOLD_MS = 500;
const MENU_RETURN_MS = 60;
const MINUTE = 60_000;

interface Props {
  settings: Settings;
  channels: Channel[];
  favorites: ReadonlySet<string>;
  status: GuideStatus;
  onRefresh: () => void;
  onOpen: (c: Channel, list: readonly Channel[]) => void;
  /** A past programme on a channel that keeps a recording of it. */
  onArchive: (c: Channel, p: Programme, list: readonly Channel[]) => void;
  /** A programme still to come: the app's own "watch or be reminded" dialog (used when [onRemind] is not given). */
  onUpcoming: (c: Channel, p: Programme, list: readonly Channel[]) => void;
  /** Whether a reminder is set for that programme (a bell on it). */
  reminded: (c: Channel, p: Programme) => boolean;
  /** Remind me / cancel the reminder of a programme still to come (the programme menu). */
  onRemind?: (c: Channel, p: Programme) => void;
  /** Add or remove the channel from favourites (the programme menu). */
  onFav?: (c: Channel) => void;
  /** Another way to see the channels, chosen over the guide. */
  onLook: (look: Look) => void;
  /** To the channels from a guide with nothing in it (#4296: opened as the guide, it had no visible way out). */
  onNoGuide?: () => void;
}

type MenuFor = { channel: Channel; programme: Programme | null } | null;

/** The hours grid needs a wide screen: a phone and a tablet get the list (GuideCompact). */
export function GuideView(p: Props) {
  const { compact } = useLayout();
  return compact ? <GuideCompact {...p} /> : <GuideGrid {...p} />;
}

function GuideGrid(p: Props) {
  const { settings, channels, favorites, status } = p;
  const { data, now } = useContext(GuideContext);
  const pvSize = previewSizeOf(settings);
  const VIEW_H = viewHeight(pvSize);
  const ui = useContext(UiContext);
  const marks = ui.marks;
  const onLogo = ui.numbers && ui.onLogo !== false;
  const syncing = status.kind === "syncing";
  const firstGuide = status.kind === "syncing" && status.first === true;
  // A channel is a row when the guide has it at all, also when the hours in memory hold none of its programmes:
  // rows do not come and go as the grid scrolls and days are read in. While a first guide arrives (2.5.2), a channel
  // already linked is a row too, with a quiet bar until its programmes are written.
  // The same rows stay the same array when a fresh guide replaces the stored one, so nothing below them moves.
  const prevRows = useRef<Channel[]>([]);
  /** One group of the channels, chosen over the grid (#5898); null: all of them. */
  const [group, setGroup] = useState(() => openingGroup(channels, lastTuned, favorites));
  const [picking, setPicking] = useState(false);
  /** Another group was chosen: the grid starts at its first channel when the one in focus is not in it. */
  const regrouped = useRef(false);
  // The hours read in as the grid scrolls change none of it: only another guide does.
  const every = useMemo(() => channels.filter((c) => data.stored(c.id) || (firstGuide && data.links.has(c.id))), [channels, data.links, data.storedKey, firstGuide]);
  const rows = useMemo(() => {
    const own = rowsOf(every, group, favorites);
    const next = own.length > 0 ? own as Channel[] : every; // the group has gone (another playlist)
    const prev = prevRows.current;
    return next.length === prev.length && next.every((c, i) => c === prev[i]) ? prev : next;
  }, [every, group, group === FAVORITE_ROWS ? favorites : null]);
  const groupName = group === null || rows === every ? t("homeAll") : group === FAVORITE_ROWS ? t("favorites") : group;
  const numberOf = useMemo(() => (settings.numberPerGroup === true ? placesInGroups(channels) : channelNumbers(channels)), [channels, settings.numberPerGroup]);
  const numW = Math.max(38, String(channels.length).length * 11);
  const labelW = useMemo(() => labelWidth(rows.map((c) => c.name), onLogo ? 0 : numW + 12), [rows, onLogo, numW]);
  const GX = LEFT + labelW;
  const TIMELINE_W = W - fx(48) - labelW - fx(64);
  const halfHour = Math.floor(now / (30 * MINUTE));
  const win = useMemo(() => {
    // A guide kept in IndexedDB says itself how far it reaches: the days kept (Settings).
    if (data.horizon > 0) return guideWindow(now, data.horizon);
    let last = 0;
    for (const c of rows) { const l = data.of(c.id); const s = l.length ? (l[l.length - 1] as Programme).stop : 0; if (s > last) last = s; }
    return guideWindow(now, last);
  }, [rows, data.horizon > 0 ? data.horizon : data, halfHour]);
  const maxX = Math.max(0, Math.round(pxAt(win.end, win.start) - TIMELINE_W));
  const maxY = Math.max(0, rows.length * ROW_STEP - ROW_GAP - VIEW_H);

  // --- Focus, cursor and the two scrolls (refs mirror them, so a held key counts from where the last press went) ---
  const startRow = Math.max(0, lastTuned ? rows.findIndex((c) => c.id === lastTuned) : 0);
  const [row, setRow] = useState(startRow);
  const [cellMode, setCellMode] = useState(false);
  const [gridFocused, setGridFocused] = useState(false);
  const [cursor, setCursor] = useState(0);
  const [scrollX, setScrollX] = useState(0);
  const [scrollY, setScrollY] = useState(() => stepScroll(startRow, 0, VIEW_H, maxY));
  const [menu, setMenu] = useState<MenuFor>(null);
  const [tick, setTick] = useState(0);
  const st = useRef({ row, cursor, scrollX, scrollY, cellMode });
  st.current = { row, cursor, scrollX, scrollY, cellMode };
  const view = useRef<HTMLDivElement>(null);
  const okDown = useRef(false);
  const holdTimer = useRef(0);
  const holdGuard = useRef(false);
  const pager = useRef(createPager());
  /** ◀ ▶ moved the cursor off "now": until then a row shows what is on, also when that programme ends (the cursor stood at the minute it came). */
  const stepped = useRef(false);
  useEffect(() => { if (!cellMode && !stepped.current) setCursor(0); }, [cellMode]);

  // The time a programme is shown 3/8 of the way across, as the Android guide opens: room on both sides of "now".
  // Set before the frame is painted (2.5.2): the grid never shows the start of its window, and that date, first.
  // The window moves on every half hour: a cursor among the programmes keeps the hours it is looking at, not thrown back to now.
  const winStart = useRef(win.start);
  useLayoutEffect(() => {
    const was = winStart.current;
    winStart.current = win.start;
    const x = st.current.cellMode && was !== win.start ? st.current.scrollX - pxAt(win.start, was) : pxAt(Date.now(), win.start) - (TIMELINE_W * 3) / 8;
    setScrollX(Math.round(Math.min(maxX, Math.max(0, x))));
  }, [win.start, rows.length > 0]);
  // Other rows (a fresh guide has more or fewer channels): the focus stays on the channel it was on, at the same
  // height on the screen, before anything is painted; a playlist with fewer rows keeps it on one that exists.
  useLayoutEffect(() => {
    const prev = prevRows.current;
    prevRows.current = rows;
    if (prev === rows || prev.length === 0) return;
    const was = prev[st.current.row];
    const at = was ? rows.indexOf(was) : -1;
    const anew = regrouped.current;
    regrouped.current = false;
    if (at < 0 && anew) { st.current.row = 0; st.current.scrollY = 0; setRow(0); setScrollY(0); }
    else if (at >= 0 && at !== st.current.row) {
      const y = Math.min(Math.max(0, rows.length * ROW_STEP - ROW_GAP - VIEW_H), Math.max(0, st.current.scrollY + (at - st.current.row) * ROW_STEP));
      st.current.row = at;
      st.current.scrollY = y;
      setRow(at);
      setScrollY(y);
    } else if (at < 0 && st.current.row > rows.length - 1) { setRow(Math.max(0, rows.length - 1)); setScrollY(0); }
  }, [rows]);

  // The grid of a long playlist takes a while to lay out on a TV: the screen first shows that the guide is coming,
  // and the grid is built a frame later, so the wait is never an empty grey page.
  const [ready, setReady] = useState(false);
  useEffect(() => {
    let timer = 0;
    const frame = requestAnimationFrame(() => { timer = window.setTimeout(() => setReady(true), 0); });
    return () => { cancelAnimationFrame(frame); clearTimeout(timer); };
  }, []);
  const grid = ready && rows.length > 0;
  // The stored guide is read in a moment after the start: until then (and while a first download runs) a spinner.
  const loading = !grid && (!ready || syncing || status.kind === "restoring");
  useEffect(() => { if (grid) { try { performance.mark("skmate:guide-grid"); } catch { /* no user timing */ } } }, [grid]);
  useEffect(() => {
    // The state follows the focus call itself too: a window that is not focused yet (a TV app still starting) sends no focus event.
    if (grid && view.current) { focusWithoutScroll(view.current); if (document.activeElement === view.current) setGridFocused(true); }
    else if (!loading) focusFirst(document, p.onNoGuide ? "guide-empty-channels" : "guide-empty-refresh");
  }, [grid, loading]);

  // --- The preview: it follows the row the cursor rests on, and plays 700 ms later; OK opens the row full screen.
  // One decoder on a TV: this is the only <video> of the screen, released when it goes. ---
  const effPreview = settings.preview;
  const [preview, setPreview] = useState<Channel | null>(null);
  const [playing, setPlaying] = useState<Channel | null>(null);
  useEffect(() => {
    setPlaying(null);
    if (!preview || !effPreview) return;
    const id = setTimeout(() => setPlaying(preview), PREVIEW_DELAY_MS);
    return () => clearTimeout(id);
  }, [preview?.id, effPreview]);
  const previewNeeds = (c: Channel) => effPreview && preview?.id !== c.id;
  // The preview on: the picture follows the row the cursor rests on (listing fast opens no stream per row).
  useEffect(() => {
    if (!effPreview) return;
    const c = rows[Math.min(row, rows.length - 1)];
    if (!c || preview?.id === c.id) return;
    const id = setTimeout(() => setPreview(c), preview ? PREVIEW_DWELL_MS : 0);
    return () => clearTimeout(id);
  }, [row, rows, effPreview]);

  const listOf = (i: number): readonly Programme[] => { const c = rows[i]; return c ? data.of(c.id) : []; };
  const cursorOr = (c: number) => (c >= win.start && c < win.end ? c : Date.now());

  // --- Moving ---
  const showCursor = (c: number) => {
    setCursor(c);
    setScrollX(followCursor(pxAt(c, win.start), st.current.scrollX, TIMELINE_W, maxX));
  };
  const stepRow = (to: number) => {
    logoGate.busy();
    st.current.row = to;
    setRow(to);
    const y = stepScroll(to, st.current.scrollY, VIEW_H, maxY);
    st.current.scrollY = y;
    setScrollY(y);
  };
  const enterCell = (i: number) => {
    const c = rows[i];
    stepped.current = false;
    showCursor(Date.now());
    setCellMode(true);
    if (c && previewNeeds(c)) setPreview(c);
  };
  const watch = (c: Channel) => { tunedTo(c.id); p.onOpen(c, rows); };
  const ok = (i: number) => {
    const c = rows[i];
    if (!c) return;
    const prog = programmeAt(listOf(i), st.current.cursor);
    const at = Date.now();
    if (prog && prog.stop <= at && hasArchive(c, prog.start, prog.stop, at)) { tunedTo(c.id); p.onArchive(c, prog, rows); }
    else watch(c);
  };
  const openMenu = () => {
    const c = rows[st.current.row];
    if (!c) return;
    setMenu({ channel: c, programme: programmeAt(listOf(st.current.row), st.current.cursor || Date.now()) });
  };
  const closeMenu = () => {
    setMenu(null);
    setTick((n) => n + 1);
    setTimeout(() => { if (view.current) { focusWithoutScroll(view.current); if (document.activeElement === view.current) setGridFocused(true); } }, MENU_RETURN_MS);
  };

  const pickGroup = (g: string | null) => {
    setPicking(false);
    if (g !== group) { regrouped.current = true; keepGuideGroup(g); setCellMode(false); setGroup(g); }
    closeMenu();
  };

  const onKeyDown = (e: KeyboardEvent) => {
    const k = e.key;
    const code = e.keyCode;
    const consume = () => { e.preventDefault(); e.stopPropagation(); };
    const s = st.current;
    // CH+/− and rewind / fast-forward page the channels, as in the lists (#3373).
    if (pager.current.down(e)) { consume(); return; }
    if (k === "Enter" || code === 13) {
      consume();
      // Held: the programme menu, on the remote's own repeat (Android: the second KeyDown of a held OK) or after
      // HOLD_MS on a TV that does not repeat. The rest of the hold is swallowed (holdGuard).
      const hold = () => { clearTimeout(holdTimer.current); if (!okDown.current) return; okDown.current = false; holdGuard.current = true; openMenu(); };
      if (e.repeat) { hold(); return; }
      if (okDown.current) return;
      okDown.current = true;
      clearTimeout(holdTimer.current);
      holdTimer.current = window.setTimeout(hold, HOLD_MS);
      return;
    }
    if (isMenuKey(e)) { consume(); openMenu(); return; } // KEYCODE_MENU (EpgScreen.kt:901), also ContextMenu / 93
    if (k === "ArrowLeft" || code === 37) {
      if (!s.cellMode) return; // row stage: the side menu, through the app's own arrows
      consume();
      stepped.current = true;
      showCursor(cursorStep(listOf(s.row), cursorOr(s.cursor), -1, win.start, win.end));
      return;
    }
    if (k === "ArrowRight" || code === 39) {
      consume();
      if (!s.cellMode) enterCell(s.row);
      else { stepped.current = true; showCursor(cursorStep(listOf(s.row), cursorOr(s.cursor), +1, win.start, win.end)); }
      return;
    }
    if (k === "ArrowUp" || code === 38) {
      consume();
      if (s.row === 0) { if (!e.repeat) focusFirst(document, "guide-group"); return; } // the line over the grid
      setCellMode(false);
      stepRow(s.row - 1);
      return;
    }
    if (k === "ArrowDown" || code === 40) {
      consume();
      if (s.row < rows.length - 1) { setCellMode(false); stepRow(s.row + 1); }
    }
  };
  const onKeyUp = (e: KeyboardEvent) => {
    const paged = pager.current.up(e, st.current.row, rows.length - 1);
    if (paged.handled) {
      e.preventDefault(); e.stopPropagation();
      if (paged.to !== null) { setCellMode(false); stepRow(paged.to); }
      return;
    }
    if (!(e.key === "Enter" || e.keyCode === 13) || !okDown.current) return;
    e.preventDefault();
    okDown.current = false;
    clearTimeout(holdTimer.current);
    if (st.current.cellMode) ok(st.current.row); else enterCell(st.current.row);
  };

  // Back in a row's programmes returns to the row; and the rest of a held OK must not press the menu's first item.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (holdGuard.current && (e.key === "Enter" || e.keyCode === 13)) { e.preventDefault(); e.stopImmediatePropagation(); return; }
      if (!isBack(e) || !st.current.cellMode || document.querySelector("[data-modal]")) return;
      if (document.activeElement !== view.current) return;
      e.preventDefault(); e.stopImmediatePropagation();
      setCellMode(false);
    };
    const onUp = (e: KeyboardEvent) => { if (e.key === "Enter" || e.keyCode === 13) holdGuard.current = false; };
    document.addEventListener("keydown", onKey, true);
    document.addEventListener("keyup", onUp, true);
    return () => { document.removeEventListener("keydown", onKey, true); document.removeEventListener("keyup", onUp, true); clearTimeout(holdTimer.current); };
  }, []);

  // The rows get callbacks that never change, so `memo` skips every row whose own props did not move.
  const latest = useRef({ reminded: p.reminded, clickCell: (_i: number, _p: Programme | null, _at: number) => {}, menuCell: (_i: number, _p: Programme | null) => {} });
  const stable = useMemo(() => ({
    reminded: (c: Channel, pr: Programme) => latest.current.reminded(c, pr),
    onCell: (i: number, pr: Programme | null, at: number) => latest.current.clickCell(i, pr, at),
    onMenu: (i: number, pr: Programme | null) => latest.current.menuCell(i, pr),
  }), []);

  // A pointer: a cell takes the cursor (and a second click on it is OK); a channel's label watches it.
  const clickCell = (i: number, prog: Programme | null, at: number) => {
    if (view.current && document.activeElement !== view.current) focusWithoutScroll(view.current);
    const sameRow = st.current.row === i && st.current.cellMode;
    const t0 = prog ? Math.max(prog.start, win.start) : at;
    if (sameRow && prog && programmeAt(listOf(i), st.current.cursor) === prog) { ok(i); return; }
    stepRow(i);
    stepped.current = true;
    setCellMode(true);
    showCursor(t0);
  };
  // A programme pressed long, or with the right button: the menu a held OK opens.
  const menuCell = (i: number, prog: Programme | null) => {
    const c = rows[i];
    if (!c) return;
    if (view.current && document.activeElement !== view.current) focusWithoutScroll(view.current);
    st.current.row = i;
    setRow(i);
    if (prog) { stepped.current = true; setCellMode(true); setCursor(Math.max(prog.start, win.start)); }
    setMenu({ channel: c, programme: prog ?? programmeAt(listOf(i), Date.now()) });
  };
  latest.current = { reminded: p.reminded, clickCell, menuCell };

  // --- What the top shows: the programme under the cursor on the focused row (Android: `selected`) ---
  const topChannel = rows[Math.min(row, rows.length - 1)] ?? null;
  const topList = topChannel ? data.of(topChannel.id) : [];
  const shown = topChannel ? programmeAt(topList, cursor > 0 ? cursor : now) : null;
  const videoChannel = effPreview && preview ? preview : topChannel;
  const videoNow = videoChannel ? programmeAt(data.of(videoChannel.id), now) : null;
  const dayAt = timeAt(scrollX + (TIMELINE_W * 3) / 8, win.start);

  // The hours in view (and a margin) are asked of the guide: a later day is read in from storage as it comes near.
  const hour = 3_600_000;
  const viewFrom = Math.floor(timeAt(scrollX - OVERSCAN_X, win.start) / hour);
  const viewTo = Math.ceil(timeAt(scrollX + TIMELINE_W + OVERSCAN_X, win.start) / hour);
  useEffect(() => { if (grid) data.need(viewFrom * hour, viewTo * hour); }, [grid, viewFrom, viewTo, data]);

  // The description of a programme far ahead is on disk: read when the cursor rests on it.
  const [desc, setDesc] = useState<{ p: Programme; text: string } | null>(null);
  useEffect(() => {
    if (!shown || shown.desc || !topChannel) return;
    let live = true;
    const id = setTimeout(() => { void data.describe(topChannel.id, shown).then((text) => { if (live && text) setDesc({ p: shown, text }); }); }, 250);
    return () => { live = false; clearTimeout(id); };
  }, [shown, topChannel?.id, data]);
  const synopsis = shown?.desc ?? (desc && shown && desc.p.start === shown.start && desc.p.title === shown.title ? desc.text : "");

  /** The line over the grid: ◀ ▶ along it, ▼ back into the rows; ◀ from its first button is the side menu's. */
  const onTopKey = (e: KeyboardEvent) => {
    const is = (name: string, code: number) => e.key === name || e.keyCode === code;
    const dir = is("ArrowLeft", 37) ? -1 : is("ArrowRight", 39) ? 1 : 0;
    const down = is("ArrowDown", 40);
    if (dir === 0 && !down && !is("ArrowUp", 38)) return;
    const all = Array.from((e.currentTarget as HTMLElement).querySelectorAll<HTMLElement>("[data-focus]"));
    const at = all.indexOf(document.activeElement as HTMLElement);
    if (dir < 0 && at <= 0) return;
    if (down && !grid) return; // to the buttons of an empty guide
    e.preventDefault(); e.stopPropagation();
    if (down) { if (view.current) focusWithoutScroll(view.current); } else if (dir !== 0) all[at + dir]?.focus();
  };

  // --- Rows and cells in view ---
  const first = Math.max(0, Math.floor(scrollY / ROW_STEP) - 1);
  const last = Math.min(rows.length - 1, Math.floor((scrollY + VIEW_H) / ROW_STEP) + 1);
  const shownRows: number[] = [];
  for (let i = first; i <= last; i++) shownRows.push(i);
  const nowX = pxAt(now, win.start) - scrollX;
  const lit = gridFocused && !cellMode;

  return (
    <div class={`screen gd${previewClass(pvSize)}`}>
      <div class="gd-video">
        {videoChannel ? <span class="gd-logo"><Logo channel={videoChannel} data={data} size={48} /></span> : null}
        {playing && effPreview ? <PreviewVideo key={playing.url} channel={playing} settings={settings} /> : null}
        <span class="gd-shade" />
        {videoChannel ? (
          <div class="gd-cap">
            {numberOf.get(videoChannel.id) ?? ""} · {videoChannel.name}
            {videoNow && now < videoNow.stop ? <span> · {videoNow.title}</span> : null}
          </div>
        ) : null}
      </div>

      {topChannel ? (
        <div class="gd-block">
          {shown ? <div class="gd-eyebrow"><Icon name="clock" size={18} /><span>{eyebrow(shown, topChannel.name, now)}</span></div> : null}
          <div class={`gd-title${titleSize(shown?.title ?? topChannel.name)}`}>{shown?.title ?? topChannel.name}</div>
          {shown ? null : <div class="gd-details">{t("gssNoProgramme")}</div>}
          <div class="gd-syn">{synopsis}</div>
        </div>
      ) : null}

      <div class="gd-top" onKeyDown={onTopKey as unknown as (e: Event) => void}>
        {grid ? (
          <button class="st-focusable gd-group" data-focus="guide-group" onClick={() => setPicking(true)}>
            <Icon name="list" size={22} /><span>{groupName}</span><Icon name="chevron" size={20} />
          </button>
        ) : null}
        <LookTools now="grid" onPick={p.onLook} />
      </div>

      {loading ? (
        <div class="gd-state" role="status" aria-label={t("guideLoading")}>
          <span class="gd-spin"><Ticks /></span>
          {syncing && status.text !== t("guideLoading") ? <div class="gd-state-hint">{status.text}</div> : null}
        </div>
      ) : !grid ? (
        <div class="gd-state">
          <div class="gd-state-title">{t("gssNoGuide")}</div>
          <div class="gd-state-body">{t("guideEmptyHint")}</div>
          <div class="gd-state-act">{p.onNoGuide ? <Button small id="guide-empty-channels" icon="live_tv" text={t("tbChannels")} onClick={p.onNoGuide} /> : null}<Button small id="guide-empty-refresh" icon="refresh" text={t("guideRefresh")} onClick={p.onRefresh} /></div>
        </div>
      ) : (
        <>
          <div class="gd-day" style={{ width: `${labelW - 24}px` }}>{dayLabel(dayAt)}</div>
          {syncing ? <div class="gd-sync" role="status"><span class="gd-sync-spin"><Ticks /></span>{status.text}</div> : null}
          <Ruler start={win.start} end={win.end} now={now} scrollX={scrollX} tw={TIMELINE_W} />
          <div class="gd-labels" style={{ width: `${labelW}px` }}>
            <div class="gd-plane" style={{ transform: `translate3d(0,${-scrollY}px,0)` }}>
              {shownRows.map((i) => {
                const c = rows[i] as Channel, from = marks ? markOf(marks, c.id) : null;
                return (
                  <div class={`gd-label${gridFocused && i === row ? " sel" : ""}`} key={c.id} style={{ top: `${i * ROW_STEP}px`, width: `${labelW}px` }} onClick={() => watch(c)} {...holdProps(() => menuCell(i, null))}
                    onContextMenu={(e) => { e.preventDefault(); e.stopPropagation(); menuCell(i, null); }}>
                    {/* The number on the logo's corner, as in the channel list (Settings › channel number on the logo), or before it. */}
                    {onLogo ? null : <span class="gd-num" style={{ width: `${numW}px` }}>{numberOf.get(c.id) ?? ""}</span>}
                    <span class="gd-logo">
                      <span class="gd-plate"><Logo channel={c} data={data} size={34} /></span>
                      {onLogo ? <span class="lrow-num">{numberOf.get(c.id) ?? ""}</span> : null}
                    </span>
                    <span class="gd-who">
                      <Marquee class="gd-name" text={c.name} on={gridFocused && i === row} />
                      {from ? <span class="gd-pl" style={{ color: from.color }}>{from.name}</span> : null}
                    </span>
                  </div>
                );
              })}
            </div>
          </div>
          {/* A soft edge where the strips go under the channel column: one still gradient over them, never repainted with a scroll. */}
          <div class="gd-fade" aria-hidden="true" style={{ left: `${GX}px` }} />
          <div
            class="gd-view" style={{ left: `${GX}px`, width: `${TIMELINE_W + CLIP_EXTRA}px` }} ref={view} tabIndex={-1} data-focus="guide-grid" aria-label={t("navGuide")}
            onKeyDown={onKeyDown} onKeyUp={onKeyUp}
            onFocus={() => {
              setGridFocused(true);
              if (st.current.cursor < win.start || st.current.cursor >= win.end) { stepped.current = false; setCursor(0); }
            }}
            onBlur={() => { setGridFocused(false); okDown.current = false; if (!menu) setCellMode(false); }}
          >
            <div class="gd-plane" style={{ transform: `translate3d(${-scrollX}px,${-scrollY}px,0)` }}>
              {shownRows.map((i) => {
                const c = rows[i] as Channel;
                const sel = i === row;
                return (
                  <Strip
                    key={c.id} index={i} channel={c} list={data.of(c.id)} ws={win.start} we={win.end} now={now} scrollX={scrollX} tw={TIMELINE_W}
                    reading={!data.stored(c.id)}
                    lit={sel && lit} cursor={sel && gridFocused ? (cellMode || cursor > 0 ? cursor : now) : -1} tick={tick}
                    reminded={stable.reminded} onCell={stable.onCell} onMenu={stable.onMenu}
                  />
                );
              })}
            </div>
          </div>
          {nowX >= 0 && nowX <= TIMELINE_W ? <div class="gd-nowline" style={{ transform: `translate3d(${GX - 1.5 + nowX}px,0,0)` }} /> : null}
        </>
      )}

      {picking ? <GroupMenu every={every} group={rows === every ? null : group} favorites={every.some((c) => isFavorite(favorites, c))} onPick={pickGroup}
        onClose={() => { setPicking(false); setTimeout(() => focusFirst(document, "guide-group"), 0); }} /> : null}
      {menu ? (
        <GuideMenu
          menu={menu} number={numberOf.get(menu.channel.id)} now={now}
          favorite={isFavorite(favorites, menu.channel)} reminded={menu.programme ? p.reminded(menu.channel, menu.programme) : false}
          lead={settings.reminderLead}
          onWatch={() => { closeMenu(); watch(menu.channel); }}
          onFromStart={menu.programme && hasArchive(menu.channel, menu.programme.start, menu.programme.stop, Date.now())
            ? () => { const m = menu; closeMenu(); tunedTo(m.channel.id); p.onArchive(m.channel, m.programme as Programme, rows); } : null}
          onRemind={menu.programme && menu.programme.start > Date.now()
            ? () => { const m = menu; closeMenu(); if (p.onRemind) p.onRemind(m.channel, m.programme as Programme); else p.onUpcoming(m.channel, m.programme as Programme, rows); } : null}
          onGroups={() => { setMenu(null); setPicking(true); }}
          onFav={p.onFav ? () => { const m = menu; closeMenu(); p.onFav?.(m.channel); } : null}
          onClose={closeMenu}
        />
      ) : null}
    </div>
  );
}

/** "Live now · 12:15 – 14:45 · 150 min · Channel", "Starts in 58 min · …", or the times alone once it has been on. */
function eyebrow(p: Programme, channelName: string, now: number): string {
  const range = t("gssTimeRange", { a: clock(p.start), b: clock(p.stop) });
  const lead = p.start > now ? t("gssStartsIn", { d: duration(Math.floor((p.start - now + 59_999) / MINUTE)) }) : p.stop > now ? t("gssLiveNow") : null;
  const len = Math.floor((p.stop - p.start) / MINUTE);
  return [lead, range, len > 0 ? t("gssMinutes", { n: len }) : null, channelName].filter((x): x is string => !!x).join(" · ");
}

/** "58 min", "1 h 05 min" (Android `durationText`). */
function duration(min: number): string {
  return min >= 60 ? t("gssHoursMinutes", { h: Math.floor(min / 60), m: String(min % 60).padStart(2, "0") }) : t("gssMinutes", { n: min });
}

/** The day at the 3/8 mark: "ср, 25 нояб." (Android `EEEdMMM`, the app's language). */
function dayLabel(ms: number): string {
  return dayText(ms, (typeof document !== "undefined" && document.documentElement.lang) || undefined);
}

/**
 * A channel's logo on its plate, or the TV mark (Android `LivePlate`'s placeholder). As in the channel list: the guide's
 * logo after the playlist's own that did not load, and none starts loading while the rows are being walked (logoGate).
 */
function Logo({ channel, data, size }: { channel: Channel; data: GuideData; size: number }) {
  const [broken, setBroken] = useState<readonly string[]>([]);
  const [armed, setArmed] = useState<string | null>(null);
  const loading = useRef<string | null>(null);
  const src = pickLogo(...logosOf(channel, data, useContext(GuideContext).logos), broken);
  const lost = !src || broken.includes(src);
  const lose = (u: string) => setBroken((l) => (l.includes(u) ? l : [...l, u]));
  const finish = (u: string, ok: boolean) => { if (loading.current === u) loading.current = null; logoGate.done(u, ok); };
  useEffect(() => {
    if (!src || lost) return;
    const cancel = logoGate.request(src, () => { loading.current = src; setArmed(src); }, () => { if (loading.current === src) { loading.current = null; lose(src); } });
    return () => { cancel(); if (loading.current === src) finish(src, false); };
  }, [src, lost]);
  if (!src || lost) return <Icon name="live_tv" size={size} />;
  if (armed !== src && !logoGate.isSeen(src)) return null;
  return <img key={src} src={src} alt="" decoding="async" onLoad={() => finish(src, true)} onError={() => { finish(src, false); lose(src); }} />;
}

/** The ruler: a time every half hour (none within 12 minutes of now) and the blue chip on the now-line. */
function Ruler({ start, end, now, scrollX, tw: TIMELINE_W }: { start: number; end: number; now: number; scrollX: number; tw: number }) {
  const slot = SLOT_MIN * MINUTE;
  const from = timeAt(scrollX - 80, start);
  const to = timeAt(scrollX + TIMELINE_W - 16, start); // the last one whole at the largest text
  const marks: number[] = [];
  for (let m = Math.ceil(Math.max(start, from) / slot) * slot; m < end && m <= to; m += slot) if (Math.abs(m - now) > 12 * MINUTE) marks.push(m);
  const chipX = pxAt(now, start) - scrollX - 34;
  return (
    <div class="gd-ruler" style={{ left: `${W - fx(64) - TIMELINE_W}px`, width: `${TIMELINE_W}px` }}>
      {marks.map((m) => <span class="gd-mark" key={m} style={{ transform: `translate3d(${pxAt(m, start) - scrollX}px,0,0)` }}>{clock(m)}</span>)}
      {now >= start && now <= end && chipX > -80 && chipX < TIMELINE_W ? <span class="gd-chip" style={{ transform: `translate3d(${chipX}px,0,0)` }}>{clock(now)}</span> : null}
    </div>
  );
}

interface StripProps {
  index: number; channel: Channel; list: readonly Programme[]; ws: number; we: number; now: number; scrollX: number;
  /** The timeline's width (the screen less the channel column). */
  tw: number;
  /** The row's programmes are still being read (a first guide arriving): a quiet bar where they go. */
  reading?: boolean;
  /** Row stage on this row (the programme at the cursor, else on now, is the lit tile; the row has no bar of its own). */
  lit: boolean;
  /** The lit time on the focused row: the cursor, or now in row stage (−1 elsewhere, so a cursor move repaints one row). */
  cursor: number;
  tick: number;
  reminded: (c: Channel, p: Programme) => boolean;
  onCell: (i: number, p: Programme | null, at: number) => void;
  onMenu: (i: number, p: Programme | null) => void;
}

/** One channel's programmes as TV-box cells (`ProgrammeStripCanvas`, TvBoxNav branch). */
const Strip = memo(function Strip({ index, channel, list, ws, we, now, scrollX, tw: TIMELINE_W, lit, cursor, reminded, onCell, onMenu, reading }: StripProps) {
  const cells = cellsIn(list, ws, we, scrollX - OVERSCAN_X, scrollX + TIMELINE_W + OVERSCAN_X);
  const top = index * ROW_STEP;
  const focusOn = cursor >= 0 ? programmeAt(list, cursor) : null;
  let gap: [number, number] | null = null;
  if (cursor >= 0 && focusOn === null) {
    const [g0, g1] = gapAround(list, cursor, ws, we);
    const x0 = Math.max(scrollX, pxAt(g0, ws) + 3);
    const x1 = Math.min(scrollX + TIMELINE_W, pxAt(g1, ws) - 3);
    if (x1 > x0) gap = [x0, x1];
  }
  // What is not under the cursor says it too, on the part of it that is seen.
  const free = gapsIn(cells, scrollX, scrollX + TIMELINE_W).filter(([a, b]) => !gap || b <= gap[0] || a >= gap[1]);
  // While the row is read, a quiet bar where its programmes go, so the grid never opens on empty rows (2.5.2).
  if (reading && list.length === 0) {
    return (
      <div class={`gd-row${lit ? " lit" : ""}`} style={{ top: `${top}px` }}>
        <div class="gd-skel" style={{ left: `${scrollX}px`, width: `${TIMELINE_W}px` }} />
      </div>
    );
  }
  return (
    <div class={`gd-row${lit ? " lit" : ""}`} style={{ top: `${top}px` }}>
      {gap ? (
        <div class="gd-cell cur gap" style={{ left: `${gap[0]}px`, width: `${gap[1] - gap[0]}px` }}><span class="gd-none">{t("guideGap")}</span></div>
      ) : null}
      {free.map(([a, b], i) => (
        <div class="gd-cell empty" key={`-${i}`} style={{ left: `${a}px`, width: `${b - a}px` }} onClick={() => onCell(index, null, timeAt(a, ws))}>
          <span class="gd-none">{t("guideGap")}</span>
        </div>
      ))}
      {cells.map(({ p, x, w }) => {
        const focused = focusOn === p;
        const isNow = p.start <= now && now < p.stop;
        const past = !focused && p.stop <= now;
        const vx = x - scrollX;
        const tx = Math.max(vx, 0);
        // The title keeps to what is seen of its programme, on the right as on the left.
        const over = Math.max(0, vx + w - TIMELINE_W);
        const textW = (vx < TIMELINE_W ? vx + w - over - tx : w) - 40; // one still to come has its words ready
        const pad = tx > vx || over > 0 ? { paddingLeft: `${16 + tx - vx}px`, right: `${16 + over}px` } : undefined;
        const bell = p.start > now && reminded(channel, p);
        return (
          <div
            key={p.start} class={`gd-cell${focused ? " cur" : isNow ? " now" : ""}${past ? " past" : ""}`}
            style={{ left: `${x}px`, width: `${w}px` }} onClick={() => onCell(index, p, p.start)} {...holdProps(() => onMenu(index, p))}
            onContextMenu={(e) => { e.preventDefault(); e.stopPropagation(); onMenu(index, p); }}
          >
            {textW > 44 ? (
              <div class="gd-in" style={pad}>
                <div class="gd-t">
                  {bell ? <Icon name="bell" size={18} /> : null}
                  <Marquee class="gd-tt" text={p.title} on={focused} />
                </div>
              </div>
            ) : w > 8 ? <i class="gd-dot" /> : null}
          </div>
        );
      })}
    </div>
  );
});

/**
 * Hold OK on the grid: the programme menu (`GuideProgrammeMenu`, TV-box: centred, 560 wide), or the channel's when
 * nothing is on at the cursor (`GuideChannelMenu`). Recording and the EPG matching items are not in the web app.
 */
function GuideMenu(p: {
  menu: { channel: Channel; programme: Programme | null }; number: number | undefined; now: number; favorite: boolean; reminded: boolean;
  lead: number;
  onWatch: () => void; onFromStart: (() => void) | null; onRemind: (() => void) | null; onFav: (() => void) | null; onGroups: () => void; onClose: () => void;
}) {
  const wrap = useRef<HTMLDivElement>(null);
  useOwnBack(wrap, p.onClose);
  const { channel, programme } = p.menu;
  const name = [p.number, channel.name].filter((x) => x !== undefined && x !== "").join(" ");
  useEffect(() => { focusFirst(wrap.current ?? document, programme && p.onRemind ? "gm-remind" : "gm-watch"); }, []);
  const lead = p.lead === 0 ? t("gssRemindAtStart") : t("gssRemindBefore", { d: t("gssMinutes", { n: p.lead }) });
  return (
    <div ref={wrap}>
      <Menu
        width={560} onClose={p.onClose}
        title={programme ? programme.title : name.replace(" ", " · ")}
        subtitle={programme ? `${t("gssTimeRange", { a: clock(programme.start), b: clock(programme.stop) })} · ${name}` : t("gssNoProgramme")}
      >
        {programme ? (
          <>
            <div class="st-menu-group">{t("gssGroupNew")}</div>
            <MenuItem id="gm-remind" icon="bell" text={t(p.reminded ? "gssReminderSet" : "gssRemindMe")} value={p.reminded ? undefined : lead}
              checked={p.reminded} disabled={!p.onRemind} onClick={() => p.onRemind?.()} />
          </>
        ) : null}
        <div class="st-menu-group">{t("gssGroupWatch")}</div>
        <MenuItem id="gm-watch" icon="live_tv" text={t("gssWatchChannel")} onClick={p.onWatch} />
        {programme ? (
          <MenuItem id="gm-start" icon="rewind" text={t("gssWatchStart")} disabled={!p.onFromStart}
            value={!p.onFromStart && programme.start > p.now ? t("gssAfterTime", { t: clock(programme.start) }) : undefined}
            onClick={() => p.onFromStart?.()} />
        ) : null}
        <div class="st-menu-group">{t("gssGroupChannel")}</div>
        {p.onFav ? <MenuItem id="gm-fav" icon="favorite" text={t(p.favorite ? "gssRemoveFav" : "gssAddFav")} onClick={() => p.onFav?.()} /> : null}
        <MenuItem id="gm-groups" icon="list" text={t("homeCategories")} onClick={p.onGroups} />
      </Menu>
    </div>
  );
}

/** The name of the programme under the cursor has two lines over the grid: the longer it is, the smaller it is written. */
export const titleSize = (title: string): string => (title.length > 90 ? " small" : title.length > 44 ? " long" : "");

/** The groups of the guide's channels, from the button over the grid (Back closes it); the chosen one is ticked. */
function GroupMenu(p: { every: readonly Channel[]; group: string | null; favorites: boolean; onPick: (g: string | null) => void; onClose: () => void }) {
  const wrap = useRef<HTMLDivElement>(null);
  useOwnBack(wrap, p.onClose);
  const groups = useMemo(() => guideGroups(p.every), [p.every]);
  useEffect(() => { focusFirst(wrap.current ?? document, `gg-${p.group ?? ""}`); }, []);
  return (
    <div ref={wrap}>
      <Menu title={t("homeCategories")} width={520} onClose={p.onClose}>
        <MenuItem id="gg-" text={t("homeAll")} checked={p.group === null} onClick={() => p.onPick(null)} />
        {p.favorites ? <MenuItem id={`gg-${FAVORITE_ROWS}`} text={t("favorites")} checked={p.group === FAVORITE_ROWS} onClick={() => p.onPick(FAVORITE_ROWS)} /> : null}
        {groups.map((g) => <MenuItem key={g} id={`gg-${g}`} text={g} checked={p.group === g} onClick={() => p.onPick(g)} />)}
      </Menu>
    </div>
  );
}

export { channelKey };
