import { useContext, useEffect, useMemo, useRef, useState } from "preact/hooks";
import { archiveUrl, type Channel } from "@skmate/core";
import type { Programme } from "@skmate/epg";
import { Icon, isCompact, isBack, isMenuKey, memoRow } from "@skmate/ui";
import { t } from "../i18n";
import { GuideContext } from "../state/GuideContext";
import { useProgrammeArt, type ArtSettings, type ProgrammeArt } from "../state/tmdb";
import { capitalize } from "../text";
import { clock } from "../time";
import { ChannelLogo } from "./ChannelLogo";
import { daysText, timeLeftText } from "./Left";
import { PosterViewer } from "./ProgrammeArt";
import { LiveTag } from "./LiveTag";
import { Marquee } from "./ChannelRow";
import { cursorRow, type GuideCursor } from "./guideCursor";
import { archiveDays, archiveLines } from "./dayLines";

const DAY = 86_400_000;
/** Local midnight of the day [ms] falls in. */
const dayOf = (ms: number) => { const d = new Date(ms); d.setHours(0, 0, 0, 0); return d.getTime(); };
const lang = () => (typeof document !== "undefined" && document.documentElement.lang) || undefined;
/** "Today", "Yesterday", "Tomorrow" in the app's language, else the weekday; with the date under it. */
function dayTitle(day: number, today: number): { name: string; date: string } {
  const diff = Math.round((day - today) / DAY);
  const date = new Date(day);
  const dd = `${String(date.getDate()).padStart(2, "0")}.${String(date.getMonth() + 1).padStart(2, "0")}`;
  // 2.7.2: "Today", "Yesterday", "Tomorrow" in the app's own words (Tizen 5 / Chromium 63 has no RelativeTimeFormat).
  if (diff === 0) return { name: t("gsToday"), date: dd };
  if (diff === -1) return { name: t("gsYesterday"), date: dd };
  if (diff === 1) return { name: t("gsTomorrow"), date: dd };
  try {
    // Older TVs (webOS 4, Tizen 4) have no RelativeTimeFormat: the weekday stands in for "today".
    const rel = (Intl as unknown as { RelativeTimeFormat?: new (l?: string, o?: object) => { format(n: number, u: string): string } }).RelativeTimeFormat;
    if (rel && Math.abs(diff) <= 1) return { name: capitalize(new rel(lang(), { numeric: "auto" }).format(diff, "day")), date: dd };
    const full = capitalize(new Intl.DateTimeFormat(lang(), { weekday: "long" }).format(date));
    // A long weekday ("Понедельник", "Воскресенье") is cut with a dot, so every day fits the column at the same size.
    return { name: full.length > 8 ? `${full.slice(0, 5)}.` : full, date: dd };
  } catch {
    return { name: dd, date: "" };
  }
}
/** A press of OK held this long is a hold: the poster, never the programme (2.6.1). */
const HOLD_MS = 600;

interface Line { p: Programme; archive: boolean; /** An hour of the archive the guide says nothing about. */ made: boolean; /** The first of its day (a line over it). */ newDay: boolean }

/**
 * One programme of the column. Drawn again only when it changed: a step of the cursor redraws the two rows it moved
 * between, not the hundred and more of three days.
 */
const GuideLine = memoRow(function GuideLine(p: {
  i: number; x: Programme; archive: boolean; newDay: boolean; live: boolean; gone: boolean; on: boolean;
  /** The time, on the programme on air only: the others do not change with it. */
  now: number; /** Its height; 0 for its own. */ h: number; onFocus: () => void; onPlay: () => void;
}) {
  const { x, live, now } = p;
  const done = live ? Math.max(0, Math.min(1, (now - x.start) / Math.max(1, x.stop - x.start))) : 0;
  return (
    <button tabIndex={-1} data-focus={`gs-${p.i}`}
      class={`st-row gs-line${p.newDay ? " gs-newday" : ""}${live ? " gs-onair" : ""}${p.gone ? " gs-gone" : ""}${p.i === 0 ? " st-row-first" : ""}`}
      style={p.h ? { height: `${p.h}px` } : undefined} onFocus={p.onFocus} onClick={(ev) => { if ((ev as MouseEvent).detail > 0) p.onPlay(); }}>
      <span class="gs-at">{clock(x.start)}</span>
      <span class="gs-main">
        <Marquee class="gs-t" text={x.title} on={p.on} />
        {live ? <span class="gs-left">{timeLeftText(x.stop, now)}</span> : null}
        {live ? <span class="gs-bar"><i style={{ width: `${(done * 100).toFixed(1)}%` }} /></span> : null}
      </span>
      {live ? <LiveTag small /> : null}
      {p.archive ? <span class="gs-arch"><Icon name="rewind" size={18} /></span> : null}
    </button>
  );
});

/**
 * The focused channel's programme in the list's place, ▶ on a channel, one day at a time (2.6.3, as asked in the
 * chat): the day on top with ‹ ›, the archive's depth under it, that day's programmes; aired ones the archive keeps
 * are marked, what is on marked LIVE with what is left. ▶ (or ▲ from the first programme) reaches the day, where ◀ ▶ go to
 * the day before and after (back as far as the archive reaches). OK on an aired one plays it from the archive, on
 * what is on watches the channel, on one to come asks about a reminder; held OK on one with a poster shows the
 * poster. ◀ on a programme or Back go back to the list.
 */
/**
 * The row to the middle of its own list only: scrollIntoView also moved every box around it (the whole panel jumped up).
 * By whole rows, and no further than the ends: the last programme stands at the bottom, with nothing empty under it.
 */
function centerInList(row: HTMLElement): void {
  const list = row.closest<HTMLElement>(".gs-lines");
  if (!list || !list.clientHeight) return;
  const a = row.getBoundingClientRect();
  const b = list.getBoundingClientRect();
  const scale = b.height / list.clientHeight || 1; // the stage is scaled to the screen
  const to = list.scrollTop + (a.top + a.height / 2 - (b.top + b.height / 2)) / scale;
  const h = list.hasAttribute("data-fit") ? row.offsetHeight : 0;
  list.scrollTop = h > 0 ? Math.floor(to / h + 0.1) * h : to;
}

/**
 * How the column's rows lie: a whole number of them, each a little taller so that they fill the column. With half rows
 * at the edges a held arrow showed one row more on either side than single presses did (they are hidden only once the
 * list rests, edges.ts).
 */
export function wholeList(room: number, row: number): { height: number; row: number } | null {
  if (!(row > 0) || room < row * 3) return null;
  const n = Math.floor((room + 1) / row), h = Math.max(row, Math.floor(room / n));
  return { height: n * h, row: h };
}

/** Sizes the list and its rows; the height of a row, 0 for its own. Measured again when the room or the text's size changes. */
function sizeList(list: HTMLElement): number {
  const body = list.parentElement, row = list.firstElementChild as HTMLElement | null;
  if (!body || !row || isCompact()) { list.style.height = list.style.padding = ""; list.removeAttribute("data-fit"); return 0; }
  const key = `${body.clientHeight}|${(row.firstElementChild as HTMLElement | null)?.offsetHeight ?? 0}`;
  const had = row.style.height;
  if (list.getAttribute("data-fit") === key) return parseFloat(had) || 0;
  row.style.height = "";
  const w = wholeList(body.clientHeight, row.offsetHeight);
  row.style.height = had;
  if (!w) { list.style.height = list.style.padding = ""; list.removeAttribute("data-fit"); return 0; }
  list.style.height = `${w.height}px`;
  list.style.paddingTop = list.style.paddingBottom = "0";
  list.setAttribute("data-fit", key);
  return w.row;
}

export function GuideSide(p: {
  channel: Channel;
  /** The channel's recording plays at this moment: the column opens on it, not on what is on now. */
  at?: number | null;
  art: ArtSettings;
  /** Back: the column goes away. */
  onClose: () => void;
  /** ▶ from the days: into the programme card beside (Android 2.7.2); absent: ▶ stays. */
  onRight?: () => void;
  /** ◀ from the programmes: focus back to the channels, the column staying (2.6.7). */
  onLeave: () => void;
  /** The column has the focus; when it follows the list it must not take it. */
  active: boolean;
  /** In the player's channel panel (2.7.1): no description opens in the line (the card beside shows it), and the
   *  days show only while the column has the focus. */
  compact?: boolean;
  /** The programme the column's focus is on (null when it has none), for the card beside. */
  onLine?: (prog: Programme | null) => void;
  onWatch: (c: Channel) => void;
  onArchive: (c: Channel, prog: Programme) => void;
  onUpcoming?: (c: Channel, prog: Programme) => void;
}) {
  const { data, now } = useContext(GuideContext);
  const ch = p.channel;
  const depth = archiveDays(ch);
  const today = dayOf(now);
  const items = data.of(ch.id);
  // The days: back as far as the archive reaches, on to the last day the guide has.
  // Not only what is in memory (a day or so round the one shown): the whole stored guide, up to the days kept (Settings).
  const lastDay = Math.max(today, items.length > 0 ? dayOf((items[items.length - 1] as Programme).start) : today, data.horizon > 0 ? dayOf(data.horizon - 1) : today);
  const firstDay = dayOf(today - depth * DAY + DAY / 2); // by the middle of the day: one of 23 or 25 hours must not shift the rest
  /** The day the column opens on: today, or the one of the recording that plays. */
  const home = p.at != null ? Math.max(firstDay, Math.min(lastDay, dayOf(p.at))) : today;
  const [day, setDay] = useState(home);
  // One list across the days: the day before, the day and the one after. Scrolling over a day's edge moves `day` on
  // (the date column follows) and the window with it, so the list never ends at midnight.
  const winFrom = Math.max(firstDay, day - DAY);
  const winTo = Math.min(lastDay + DAY, day + 2 * DAY);
  // The hours the archive has and the guide does not are listed by the hour, once the guide has been read for them.
  const recorded = t("gsRecorded");
  const lines = useMemo<Line[]>(() => {
    const n = Date.now();
    const known = new Set(items);
    const all = archiveLines(ch, items, winFrom, winTo, n, (a, b) => data.loaded(a, b), recorded);
    return all.map((x, i) => ({
      p: x, archive: x.stop <= n && archiveUrl(ch, x.start, x.stop) !== null, made: !known.has(x),
      newDay: i > 0 && dayOf(x.start) !== dayOf((all[i - 1] as Programme).start),
    }));
  }, [ch.id, items, data, recorded, winFrom, winTo, Math.floor(now / 60_000)]);
  // Days not in memory yet are read in from the stored guide.
  // Also of a guide that came meanwhile: a new one starts with only the hours around now.
  useEffect(() => { data.need(winFrom - 3_600_000, winTo + 3_600_000); }, [winFrom, winTo, ch.id, data]);

  // Where focus starts: what is on today; a channel with only its archive, the last aired programme (2.6.1).
  const startAt = (ls: Line[], ref: number = p.at ?? now) => {
    const on = ls.findIndex((l) => l.p.start <= ref && ref < l.p.stop);
    if (on >= 0) return on;
    const next = ls.findIndex((l) => l.p.start > ref);
    return next >= 0 ? next : Math.max(0, ls.length - 1);
  };
  const cursorAt = (ls: Line[], i: number): GuideCursor => ({ i, start: ls[i]?.p.start ?? null });
  const [cursor, setCursor] = useState<GuideCursor>(() => cursorAt(lines, startAt(lines)));
  const starts = useMemo(() => lines.map((l) => l.p.start), [lines]);
  const at = cursorRow(starts, cursor);
  const [onHead, setOnHead] = useState(false);
  const [big, setBig] = useState<ProgrammeArt | null>(null);
  useEffect(() => { setDay(home); setOnHead(false); }, [ch.id]);
  useEffect(() => { if (p.active) setOnHead(false); }, [p.active]);
  // Until the viewer moves, the focus keeps to what is on today (or a day's start), also while the day's programmes
  // are still being read in from the stored guide.
  const moved = useRef(false);
  /** The day was changed by the cursor walking over midnight, not picked: the cursor stays where it is. */
  const walked = useRef(false);
  useEffect(() => { walked.current = false; moved.current = false; }, [ch.id]);
  useEffect(() => { if (!walked.current) moved.current = false; walked.current = false; }, [day]);
  useEffect(() => {
    if (moved.current) return;
    if (day === home || day === today) { setCursor(cursorAt(lines, startAt(lines, day === home ? p.at ?? now : now))); return; }
    const first = lines.findIndex((l) => l.p.start >= day);
    setCursor(cursorAt(lines, first >= 0 ? first : 0));
  }, [ch.id, day, lines]);
  // Midnight passed with the column open: while the viewer has not moved, it goes on with today, on what is on.
  const wasToday = useRef(today);
  useEffect(() => {
    const was = wasToday.current;
    wasToday.current = today;
    if (was !== today && day === was && !moved.current) setDay(today);
  }, [today]);
  /** Focus to line [i]; over a day's edge the date column goes with it. */
  const moveTo = (i: number) => {
    moved.current = true;
    const l = lines[i];
    if (l) {
      const d = Math.max(firstDay, Math.min(lastDay, dayOf(l.p.start)));
      if (d !== day) { walked.current = true; setDay(d); }
    }
    setCursor(cursorAt(lines, i));
  };
  const line = lines[Math.min(at, Math.max(0, lines.length - 1))];
  const art = useProgrammeArt(line?.p.title ?? null, p.art);
  const box = useRef<HTMLDivElement>(null);
  const [rowH, setRowH] = useState(0);
  const head = onHead || lines.length === 0;
  useEffect(() => { p.onLine?.(p.active && line ? line.p : null); }, [line?.p.start, p.active, ch.id]);
  useEffect(() => {
    if (big) return;
    const line = box.current?.querySelector<HTMLElement>(`[data-focus="gs-${at}"]`);
    if (line) {
      const list = line.parentElement as HTMLElement, h = sizeList(list);
      // At once, not a frame later; the state gives it to the rows that come with another day.
      for (let i = 0; i < list.children.length; i++) (list.children[i] as HTMLElement).style.height = h ? `${h}px` : "";
      setRowH(h);
      centerInList(line);
    }
    if (!p.active) return;
    const el = head ? box.current?.querySelector<HTMLElement>(`[data-focus="gs-day-${day}"]`) : line;
    el?.focus({ preventScroll: true }); // it is in its place already: the browser must not move the page after it
  }, [at, head, big, day, p.active, lines.length]);
  // Compact: the days are a strip swept sideways; the one shown stays in view.
  useEffect(() => {
    if (!isCompact()) return;
    const el = box.current?.querySelector<HTMLElement>(`[data-focus="gs-day-${day}"]`);
    const strip = el?.parentElement;
    if (el && strip) strip.scrollLeft = el.offsetLeft - (strip.clientWidth - el.offsetWidth) / 2;
  }, [day, p.active, ch.id]);

  const pressAt = useRef(0);
  const held = useRef(false);
  const holdTimer = useRef<ReturnType<typeof setTimeout>>();
  useEffect(() => () => clearTimeout(holdTimer.current), []);
  /** A short line at the column's foot: why OK did nothing (a programme that is over on a channel without an archive). */
  const [note, setNote] = useState<string | null>(null);
  useEffect(() => { if (note === null) return; const id = setTimeout(() => setNote(null), 3000); return () => clearTimeout(id); }, [note]);
  const play = (l: Line) => {
    const n = Date.now();
    if (l.archive) p.onArchive(ch, l.p);
    else if (l.p.start <= n && n < l.p.stop) p.onWatch(ch);
    else if (l.p.start > n) p.onUpcoming?.(ch, l.p);
    else setNote(t("gsNoArchive")); // over, and no recording: said, not silently ignored (#1685)
  };
  const days = useMemo(() => { const out: number[] = []; for (let d = firstDay; d <= lastDay; d = dayOf(d + DAY * 1.5)) out.push(d); return out; }, [firstDay, lastDay]);
  const go = (d: number) => setDay((x) => Math.max(firstDay, Math.min(lastDay, dayOf(x + d * DAY + DAY / 2))));

  const onKey = (e: KeyboardEvent) => {
    const stop = () => { e.preventDefault(); e.stopPropagation(); };
    if (big) { if (isBack(e) || e.key === "Enter") { stop(); if (!e.repeat) setBig(null); } return; }
    if (isBack(e)) { stop(); p.onClose(); return; }
    // The Menu key shows the poster, as holding OK does (LiveGuideSide.kt:448).
    if (isMenuKey(e)) { stop(); if (art) setBig(art); return; }
    const k = e.key;
    if (head) {
      // The days, right of the programmes: ▲ ▼ go to the day before and after, ◀ or OK back to the programmes.
      if (k === "ArrowUp") { stop(); if (day > firstDay) go(-1); return; }
      if (k === "ArrowDown") { stop(); if (day < lastDay) go(1); return; }
      if (k === "ArrowLeft" || k === "Enter") { stop(); if (lines.length > 0) setOnHead(false); else p.onLeave(); return; }
      if (k === "ArrowRight") { stop(); p.onRight?.(); }
      return;
    }
    if (k === "ArrowUp") { stop(); if (at > 0) moveTo(at - 1); return; } // the ends are walls
    if (k === "ArrowDown") { stop(); if (at < lines.length - 1) moveTo(at + 1); return; }
    if (k === "ArrowLeft") { stop(); p.onLeave(); return; }
    if (k === "ArrowRight") { stop(); setOnHead(true); return; } // ▶ the days beside
    if (k === "PageUp" || k === "PageDown") { stop(); go(k === "PageUp" ? -1 : 1); return; }
    if (k === "Enter") {
      stop();
      if (e.repeat) return;
      pressAt.current = Date.now();
      held.current = false;
      clearTimeout(holdTimer.current);
      holdTimer.current = setTimeout(() => { held.current = true; if (art) setBig(art); }, HOLD_MS);
    }
  };
  const onKeyUp = (e: KeyboardEvent) => {
    if (e.key !== "Enter" || pressAt.current === 0) return;
    e.preventDefault();
    e.stopPropagation();
    clearTimeout(holdTimer.current);
    const wasHeld = held.current || Date.now() - pressAt.current >= HOLD_MS;
    pressAt.current = 0;
    // A held OK never plays the line on release, poster or not (2.6.1).
    if (!wasHeld && line) play(line);
  };

  return (
    <div class="gs" ref={box} onKeyDown={onKey as unknown as (e: Event) => void} onKeyUp={onKeyUp as unknown as (e: Event) => void}>
      <div class="gs-head">
        <span class="gs-logo"><ChannelLogo channel={ch} /></span>
        <span class="gs-name">{ch.name}</span>
        {/* Compact: a finger has no Back key; the column is closed with this. */}
        {isCompact() ? <button class="st-focusable gs-close" data-focus="gs-close" aria-label={t("sa_settings_close")} onClick={() => p.onClose()}><Icon name="close" size={24} /></button> : null}
      </div>
      {depth > 0 ? <div class="gs-depth">{t("groupArchive")} · {daysText(depth)}{line?.made ? ` · ${t("tbNoGuideShort")}` : ""}</div> : null}
      <div class="gs-body">
      {lines.length === 0 ? (
        // No guide for the day: a picture and one line in the middle (2.6.0).
        <div class="gs-none">
          <Icon name="epg" size={64} />
          <div>{t("tbNoGuideShort")}</div>
        </div>
      ) : (
        <div class="gs-lines">
          {lines.map((l, i) => {
            const live = l.p.start <= now && now < l.p.stop;
            return (
              <GuideLine key={l.p.start} i={i} x={l.p} archive={l.archive} newDay={l.newDay} live={live} gone={l.p.stop <= now && !l.archive}
                on={p.active && !onHead && i === at} now={live ? now : 0} h={rowH}
                onFocus={() => { if (at !== i) { moveTo(i); setOnHead(false); } }} onPlay={() => play(l)} />
            );
          })}
        </div>
      )}
      {p.compact && !p.active ? null : <div class="gs-days">
        {days.map((d) => {
          const tt = dayTitle(d, today);
          return (
            <button key={d} tabIndex={-1} data-focus={`gs-day-${d}`} class={`gs-day${d === day ? " on" : ""}${d === today ? " today" : ""}`}
              // Focus on a day (by any way) makes it the day shown: the plate and the focus never part.
              onFocus={() => { if (d !== day) setDay(d); if (!onHead) setOnHead(true); }}
              onClick={(ev) => { if ((ev as MouseEvent).detail > 0) setDay(d); }}>
              <span class="gs-day-name">{tt.name}</span>
              <span class="gs-day-date">{tt.date}</span>
            </button>
          );
        })}
      </div>}
      </div>
      {big ? <PosterViewer art={big} /> : null}
      {note ? <div class="gs-note" role="status">{note}</div> : null}
    </div>
  );
}
