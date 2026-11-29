import { memo } from "preact/compat";
import { useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { hasArchive, type Channel } from "@skmate/core";
import type { GuideData, Programme } from "@skmate/epg";
import { focusFirst, Icon, isBack, onSwipe } from "@skmate/ui";
import { t } from "../i18n";
import { isFavorite } from "../state/favorites";
import { GuideContext } from "../state/GuideContext";
import { C_PX_PER_MIN as PPM, C_ROW_STEP, cellsScaled, guideWindow, programmeAt } from "../state/guideGrid";
import { clock } from "../time";
import type { GuideProps } from "./GuideView";
import { Ticks } from "./Spinner";
import "./guideCompact.css";

/*
 * The guide on a tablet or a phone (data-layout="compact"; the TV keeps GuideView's stage). A tablet gets the grid: channels down
 * the left (they stay while the grid is swept sideways), the time along the top (it stays while it is swept down), the blue
 * now-line, a finger scrolls both ways natively. A phone gets one channel at a time and its day as a list. A tap on a
 * programme opens a bottom sheet: watch, from the start, remind, favourite. Only the rows and cells in view exist (a
 * playlist is thousands of channels, the tablet has 1.3 GB). Only transform and opacity move. Sizes: guideCompact.css.
 */

const LABEL_W = 156;
const HEAD_H = 40;
const MIN = 60_000;
const DAY = 24 * 60 * MIN;
/** Cells are kept this far (px) beyond the view, so a sweep rarely meets an empty stretch. */
const OVERSCAN_X = 600;
const BUCKET_X = 240;
const PICK_PAGE = 60;

/** The channel the viewer last watched from: the guide reopens on it. */
let lastCh: string | null = null;

type Picked = { channel: Channel; programme: Programme } | null;

const midnight = (ms: number) => { const d = new Date(ms); d.setHours(0, 0, 0, 0); return d.getTime(); };
const lang = () => (typeof document !== "undefined" && document.documentElement.lang) || undefined;
const dayText = (ms: number, long = false) => {
  try { return new Date(ms).toLocaleDateString(lang(), long ? { weekday: "long", day: "numeric", month: "long" } : { weekday: "short", day: "numeric", month: "short" }); } catch { return new Date(ms).toDateString(); }
};
const percent = (p: Programme, now: number) => Math.round(Math.min(1, Math.max(0, (now - p.start) / Math.max(1, p.stop - p.start))) * 100);

/** The channels that are rows: those the guide has (also while a first guide arrives), the same array while nothing changed. */
function useRows(channels: Channel[], firstGuide: boolean): Channel[] {
  const { data } = useContext(GuideContext);
  const prev = useRef<Channel[]>([]);
  const rows = useMemo(() => {
    const next = channels.filter((c) => data.stored(c.id) || (firstGuide && data.links.has(c.id)));
    return next.length === prev.current.length && next.every((c, i) => c === prev.current[i]) ? prev.current : next;
  }, [channels, data, firstGuide]);
  prev.current = rows;
  return rows;
}

/** The grid needs room: 600 x 500 CSS px or more (a tablet, either way up). Anything smaller gets the channel's day as a list. */
const roomy = () => window.innerWidth >= 600 && window.innerHeight >= 500;
function useRoomy(): boolean {
  const [v, setV] = useState(roomy);
  useEffect(() => {
    let raf = 0;
    const on = () => { cancelAnimationFrame(raf); raf = requestAnimationFrame(() => setV(roomy())); };
    window.addEventListener("resize", on);
    return () => { window.removeEventListener("resize", on); cancelAnimationFrame(raf); };
  }, []);
  return v;
}

/** A channel's logo, or the TV mark. */
function CLogo({ channel, data }: { channel: Channel; data: GuideData }) {
  const [broken, setBroken] = useState<string | null>(null);
  const src = channel.logo ?? data.logoOf(channel.id);
  if (src && broken !== src) return <img src={src} alt="" decoding="async" onError={() => setBroken(src)} />;
  return <Icon name="live_tv" size={24} />;
}

export function GuideCompact(p: GuideProps) {
  const wide = useRoomy();
  const { data, now } = useContext(GuideContext);
  const syncing = p.status.kind === "syncing";
  const firstGuide = p.status.kind === "syncing" && p.status.first === true;
  const rows = useRows(p.channels, firstGuide);
  const numberOf = useMemo(() => { const m = new Map<string, number>(); p.channels.forEach((c, i) => m.set(c.id, i + 1)); return m; }, [p.channels]);
  const halfHour = Math.floor(now / (30 * MIN));
  const win = useMemo(() => {
    let last = 0;
    for (const c of rows) { const l = data.of(c.id); const s = l.length ? (l[l.length - 1] as Programme).stop : 0; if (s > last) last = s; }
    return guideWindow(now, Math.max(last, data.horizon));
  }, [rows, data, halfHour]);

  // The grid of a long playlist takes a moment: a frame of skeleton first, then the grid.
  const [ready, setReady] = useState(false);
  useEffect(() => { const f = requestAnimationFrame(() => setReady(true)); return () => cancelAnimationFrame(f); }, []);
  const grid = ready && rows.length > 0;
  const loading = !grid && (!ready || syncing || p.status.kind === "restoring");

  const [pick, setPick] = useState<Picked>(null);
  const reminded = (c: Channel, pr: Programme) => p.reminded(c, pr);
  const watch = (c: Channel) => { lastCh = c.id; p.onOpen(c, rows); };
  const close = () => setPick(null);

  return (
    <div class="screen gc">
      {grid ? (
        !wide
          ? <PhoneGuide rows={rows} win={win} now={now} data={data} numberOf={numberOf} reminded={reminded} onPick={(c, pr) => setPick({ channel: c, programme: pr })} onWatch={watch} />
          : <TabletGrid rows={rows} win={win} now={now} data={data} reminded={reminded} onPick={(c, pr) => setPick({ channel: c, programme: pr })} onWatch={watch} />
      ) : loading ? (
        <div class="gc-state" role="status" aria-label={t("guideLoading")}>
          <div class="gc-skel" aria-hidden="true">
            {Array.from({ length: 7 }, (_, k) => <div class="gc-skel-row" key={k} style={{ opacity: 1 - k * 0.11, animationDelay: `${k * 90}ms` }}><i /><b /></div>)}
          </div>
          <span class="gc-spin"><Ticks /></span>
          {syncing && p.status.kind === "syncing" && p.status.text !== t("guideLoading") ? <div class="gc-state-hint">{p.status.text}</div> : <div class="gc-state-hint">{t("guideLoading")}</div>}
        </div>
      ) : (
        <div class="gc-state">
          <div class="gc-state-title">{t("gssNoGuide")}</div>
          <div class="gc-state-body">{t("guideEmptyHint")}</div>
          <button type="button" class="gc-btn" data-focus="guide-empty-refresh" onClick={p.onRefresh}><Icon name="refresh" size={24} /><span>{t("guideRefresh")}</span></button>
        </div>
      )}
      {grid && syncing && p.status.kind === "syncing" ? <div class="gc-sync" role="status"><span class="gc-sync-spin"><Ticks /></span><span>{p.status.text}</span></div> : null}
      {pick ? (
        <ProgSheet
          channel={pick.channel} programme={pick.programme} now={now} number={numberOf.get(pick.channel.id)}
          favorite={isFavorite(p.favorites, pick.channel)} reminded={reminded(pick.channel, pick.programme)} lead={p.settings.reminderLead}
          onClose={close}
          onWatch={() => { close(); watch(pick.channel); }}
          onFromStart={hasArchive(pick.channel, pick.programme.start, pick.programme.stop, Date.now())
            ? () => { const m = pick; close(); lastCh = m.channel.id; p.onArchive(m.channel, m.programme, rows); } : null}
          onRemind={pick.programme.start > Date.now()
            ? () => { const m = pick; close(); if (p.onRemind) p.onRemind(m.channel, m.programme); else p.onUpcoming(m.channel, m.programme, rows); } : null}
          onFav={p.onFav ? () => { const m = pick; close(); p.onFav?.(m.channel); } : null}
        />
      ) : null}
    </div>
  );
}

interface BodyProps {
  rows: Channel[]; win: { start: number; end: number }; now: number; data: GuideData;
  reminded: (c: Channel, p: Programme) => boolean;
  onPick: (c: Channel, p: Programme) => void; onWatch: (c: Channel) => void;
}

// ====================================================================================================================
// Tablet: the grid
// ====================================================================================================================

function TabletGrid(p: BodyProps & { }) {
  const { rows, win, now, data } = p;
  const box = useRef<HTMLDivElement>(null);
  const raf = useRef(0);
  const prevStart = useRef(0);
  const [size, setSize] = useState({ w: 0, h: 0 });
  const [view, setView] = useState({ r: 0, xb: 0, day: midnight(now) });
  const timeW = ((win.end - win.start) / MIN) * PPM;
  const canvasW = LABEL_W + timeW;
  const bodyH = rows.length * C_ROW_STEP;
  const nowPx = ((now - win.start) / MIN) * PPM;

  const measure = () => {
    const el = box.current;
    if (!el) return;
    const w = el.clientWidth, h = el.clientHeight;
    setSize((s) => (s.w === w && s.h === h ? s : { w, h }));
    const r = Math.max(0, Math.floor(el.scrollTop / C_ROW_STEP) - 2);
    const xb = Math.floor(el.scrollLeft / BUCKET_X);
    const at = win.start + ((el.scrollLeft + Math.max(0, w - LABEL_W) * 0.3) / PPM) * MIN;
    const day = midnight(at);
    setView((v) => (v.r === r && v.xb === xb && v.day === day ? v : { r, xb, day }));
  };
  const onScroll = () => { if (raf.current) return; raf.current = requestAnimationFrame(() => { raf.current = 0; measure(); }); };
  useEffect(() => () => cancelAnimationFrame(raf.current), []);
  useEffect(() => {
    const on = () => measure();
    window.addEventListener("resize", on);
    return () => window.removeEventListener("resize", on);
  }, [win.start]);

  const toNow = () => {
    const el = box.current;
    if (el) el.scrollLeft = Math.max(0, nowPx - Math.max(0, el.clientWidth - LABEL_W) * 0.3);
  };
  // Opens with "now" a third of the way across and the row last watched from in view.
  useLayoutEffect(() => {
    const el = box.current;
    if (!el) return;
    toNow();
    const at = lastCh ? rows.findIndex((c) => c.id === lastCh) : -1;
    if (at > 0) el.scrollTop = Math.max(0, at * C_ROW_STEP - C_ROW_STEP * 2);
    measure();
  }, []);
  // The window moves by half an hour: the same moment stays where it was under the finger.
  useLayoutEffect(() => {
    const el = box.current;
    if (el && prevStart.current && prevStart.current !== win.start) el.scrollLeft = Math.max(0, el.scrollLeft - ((win.start - prevStart.current) / MIN) * PPM);
    prevStart.current = win.start;
    measure();
  }, [win.start, rows.length]);

  // The hours in view (and a margin) are asked of the guide: a later day is read in from storage as it comes near.
  const x0 = view.xb * BUCKET_X - OVERSCAN_X;
  const x1 = (view.xb + 1) * BUCKET_X + size.w + OVERSCAN_X;
  const hour = 3_600_000;
  const fromH = Math.floor((win.start + (x0 / PPM) * MIN) / hour);
  const toH = Math.ceil((win.start + (x1 / PPM) * MIN) / hour);
  useEffect(() => { data.need(fromH * hour, toH * hour); }, [fromH, toH, data]);

  const r0 = view.r;
  const r1 = Math.min(rows.length - 1, r0 + Math.ceil(size.h / C_ROW_STEP) + 5);

  // The rows get callbacks that never change, so `memo` skips every row whose own props did not move.
  const latest = useRef(p);
  latest.current = p;
  const stable = useMemo(() => ({
    reminded: (c: Channel, pr: Programme) => latest.current.reminded(c, pr),
    pick: (c: Channel, pr: Programme) => latest.current.onPick(c, pr),
    watch: (c: Channel) => latest.current.onWatch(c),
  }), []);

  const slot = 30 * MIN;
  const marks: number[] = [];
  const mFrom = win.start + (Math.max(0, x0) / PPM) * MIN;
  const mTo = win.start + (x1 / PPM) * MIN;
  for (let m = Math.ceil(mFrom / slot) * slot; m < win.end && m <= mTo; m += slot) if (Math.abs(m - now) > 14 * MIN) marks.push(m);

  const shown: number[] = [];
  for (let i = r0; i <= r1; i++) shown.push(i);

  const step = (days: number) => { const el = box.current; if (el) el.scrollLeft = Math.max(0, el.scrollLeft + days * (DAY / MIN) * PPM); };

  return (
    <>
      <div class="gc-top">
        <div class="gc-title">{t("navGuide")}</div>
        <div class="gc-days">
          <button type="button" class="gc-round" data-focus="gc-prev" aria-label="‹" onClick={() => step(-1)}><span class="gc-flip"><Icon name="chevron" size={24} /></span></button>
          <span class="gc-day">{dayText(view.day)}</span>
          <button type="button" class="gc-round" data-focus="gc-next" aria-label="›" onClick={() => step(1)}><Icon name="chevron" size={24} /></button>
        </div>
        <button type="button" class="gc-btn gc-now-btn" data-focus="gc-now" onClick={toNow}><Icon name="clock" size={22} /><span>{t("guideNow")}</span></button>
      </div>
      <div class="gc-scroll" ref={box} onScroll={onScroll} data-focus="guide-grid" tabIndex={-1}>
        <div class="gc-canvas" style={{ width: `${canvasW}px` }}>
          <div class="gc-ruler">
            <span class="gc-corner" />
            {marks.map((m) => <span class="gc-mark" key={m} style={{ left: `${LABEL_W + ((m - win.start) / MIN) * PPM}px` }}>{clock(m)}</span>)}
            {now >= win.start && now <= win.end ? <span class="gc-chip" style={{ left: `${LABEL_W + nowPx}px` }}>{clock(now)}</span> : null}
          </div>
          <div class="gc-body" style={{ height: `${bodyH}px` }}>
            {now >= win.start && now <= win.end ? <div class="gc-nowline" style={{ left: `${LABEL_W + nowPx - 1}px` }} /> : null}
            {shown.map((i) => {
              const c = rows[i] as Channel;
              return (
                <GRow
                  key={c.id} index={i} channel={c} data={data} list={data.of(c.id)} ws={win.start} we={win.end} now={now}
                  x0={x0} x1={x1} reading={!data.stored(c.id)} reminded={stable.reminded} onCell={stable.pick} onLabel={stable.watch}
                />
              );
            })}
          </div>
        </div>
      </div>
    </>
  );
}

interface RowProps {
  index: number; channel: Channel; data: GuideData; list: readonly Programme[]; ws: number; we: number; now: number; x0: number; x1: number; reading: boolean;
  reminded: (c: Channel, p: Programme) => boolean; onCell: (c: Channel, p: Programme) => void; onLabel: (c: Channel) => void;
}

/** One channel: its label (it stays at the left edge) and its programmes as cells (their titles stay at the left edge too). */
const GRow = memo(function GRow({ index, channel, data, list, ws, we, now, x0, x1, reading, reminded, onCell, onLabel }: RowProps) {
  const cells = cellsScaled(list, ws, we, x0, x1, PPM);
  return (
    <div class="gc-row" style={{ top: `${index * C_ROW_STEP}px` }}>
      <div class="gc-label" role="button" tabIndex={-1} data-focus={`gc-ch-${index}`} onClick={() => onLabel(channel)}>
        <span class="gc-plate"><CLogo channel={channel} data={data} /></span>
        <span class="gc-name">{channel.name}</span>
      </div>
      {reading && list.length === 0 ? <div class="gc-reading" style={{ left: `${LABEL_W + 2}px` }} /> : null}
      {cells.map(({ p, x, w }) => {
        const isNow = p.start <= now && now < p.stop;
        const past = p.stop <= now;
        const bell = p.start > now && reminded(channel, p);
        const arch = hasArchive(channel, p.start, p.stop, now);
        return (
          <div
            key={p.start} class={`gc-cell${isNow ? " now" : ""}${past ? " past" : ""}`} role="button" tabIndex={-1} data-focus={`gc-${index}-${p.start}`}
            style={{ left: `${LABEL_W + x}px`, width: `${w}px` }} onClick={() => onCell(channel, p)}
          >
            {w > 56 ? (
              <div class="gc-in" style={{ maxWidth: `${Math.max(24, Math.min(w - 16, 260))}px` }}>
                <div class="gc-t">{p.title}</div>
                <div class="gc-s">
                  {bell ? <Icon name="bell" size={14} /> : null}
                  {arch ? <Icon name="rewind" size={14} /> : null}
                  <span>{clock(p.start)}</span>
                </div>
              </div>
            ) : <i class="gc-dot" />}
            {isNow ? <i class="gc-fill" style={{ width: `${percent(p, now)}%` }} /> : null}
          </div>
        );
      })}
    </div>
  );
});

// ====================================================================================================================
// Phone: one channel, its day as a list
// ====================================================================================================================

function PhoneGuide(p: BodyProps & { numberOf: Map<string, number> }) {
  const { rows, win, now, data } = p;
  const start = Math.max(0, lastCh ? rows.findIndex((c) => c.id === lastCh) : 0);
  const [at, setAt] = useState(start);
  const [day, setDay] = useState(() => midnight(now));
  const [picking, setPicking] = useState(false);
  const list = useRef<HTMLDivElement>(null);
  const idx = Math.min(at, rows.length - 1);
  const channel = rows[idx] as Channel;
  const items = data.of(channel.id);

  // Days from the window's first to its last (a fortnight at most).
  const days = useMemo(() => {
    const out: number[] = [];
    for (let d = midnight(win.start); d < win.end && out.length < 14; d += DAY) out.push(d);
    return out.length ? out : [midnight(now)];
  }, [win.start, win.end]);
  const dayNow = midnight(now);

  useEffect(() => { data.need(day, day + DAY); }, [day, channel.id, data]);
  const shown = useMemo(() => items.filter((x) => x.stop > day && x.start < day + DAY), [items, day]);
  const first = shown.findIndex((x) => x.stop > now);

  // A new channel or day: the list starts at what is on now (today) or at the top.
  useLayoutEffect(() => {
    const el = list.current;
    if (!el) return;
    const live = day === dayNow ? el.querySelector<HTMLElement>(".gp-row.on, .gp-row.next") : null;
    const bar = el.querySelector<HTMLElement>(".gp-days");
    const pinned = !!bar && getComputedStyle(bar).position === "sticky";
    el.scrollTop = live ? Math.max(0, live.offsetTop - (pinned && bar ? bar.offsetHeight : 0) - 8) : 0;
  }, [channel.id, day, shown.length > 0]);

  const go = (d: number) => setAt((i) => Math.min(rows.length - 1, Math.max(0, i + d)));
  // A quick sideways swipe on the list steps to the next / previous channel.
  useEffect(() => {
    const el = list.current;
    return el ? onSwipe(el, (s) => { if (s.dir === "left") go(1); else if (s.dir === "right" && !s.fromEdge) go(-1); }) : undefined;
  }, [rows.length]);
  const num = p.numberOf.get(channel.id);

  return (
    <>
      <div class="gp-head">
        <button type="button" class="gc-round gp-step" data-focus="gp-prev" aria-label="‹" disabled={idx <= 0} onClick={() => go(-1)}><span class="gc-flip"><Icon name="chevron" size={24} /></span></button>
        <button type="button" class="gp-chan" data-focus="gp-chan" onClick={() => setPicking(true)}>
          <span class="gc-plate"><CLogo channel={channel} data={data} /></span>
          <span class="gp-chan-t"><span class="gp-chan-n">{channel.name}</span><span class="gp-chan-s">{num ?? ""}{num ? " · " : ""}{dayText(day)}</span></span>
          <span class="gp-down"><Icon name="chevron" size={22} /></span>
        </button>
        <button type="button" class="gc-round gp-step" data-focus="gp-next" aria-label="›" disabled={idx >= rows.length - 1} onClick={() => go(1)}><Icon name="chevron" size={24} /></button>
        <button type="button" class="gc-round" data-focus="gp-watch" aria-label={t("gssWatchChannel")} onClick={() => p.onWatch(channel)}><Icon name="live_tv" size={24} /></button>
      </div>
      <div class="gp-list" ref={list}>
        <div class="gp-days" role="tablist">
          {days.map((d) => (
            <button type="button" key={d} class={`gp-dayb${d === day ? " on" : ""}`} data-focus={`gp-day-${d}`} role="tab" aria-selected={d === day} onClick={() => setDay(d)}>{dayText(d)}</button>
          ))}
        </div>
        {shown.length === 0 ? (
          <div class="gp-none">{t("gssNoProgramme")}</div>
        ) : shown.map((x, i) => {
          const on = x.start <= now && now < x.stop;
          const past = x.stop <= now;
          const bell = x.start > now && p.reminded(channel, x);
          const arch = hasArchive(channel, x.start, x.stop, now);
          return (
            <button
              type="button" key={x.start} data-focus={`gp-${x.start}`} onClick={() => p.onPick(channel, x)}
              class={`gp-row${on ? " on" : past ? " past" : ""}${i === first && !on ? " next" : ""}`}
            >
              <span class="gp-at">{clock(x.start)}</span>
              <span class="gp-mid">
                <span class="gp-t">{x.title}</span>
                {on ? <span class="gp-bar"><i style={{ width: `${percent(x, now)}%` }} /></span> : <span class="gp-s">{t("gssMinutes", { n: Math.max(1, Math.round((x.stop - x.start) / MIN)) })}</span>}
              </span>
              {bell ? <span class="gp-ic"><Icon name="bell" size={20} /></span> : null}
              {arch ? <span class="gp-ic"><Icon name="rewind" size={20} /></span> : null}
            </button>
          );
        })}
      </div>
      {picking ? <ChannelPicker rows={rows} data={data} now={now} current={channel.id} numberOf={p.numberOf} onClose={() => setPicking(false)} onPick={(i) => { setAt(i); setPicking(false); }} /> : null}
    </>
  );
}

/** Every channel of the guide, with what is on: a page over the guide, drawn a page at a time as it is scrolled. */
function ChannelPicker(p: {
  rows: Channel[]; data: GuideData; now: number; current: string; numberOf: Map<string, number>; onClose: () => void; onPick: (i: number) => void;
}) {
  const at = Math.max(0, p.rows.findIndex((c) => c.id === p.current));
  const [count, setCount] = useState(Math.min(p.rows.length, Math.max(PICK_PAGE, at + 20)));
  const box = useRef<HTMLDivElement>(null);
  useBack(p.onClose);
  useLayoutEffect(() => { const row = box.current?.querySelector<HTMLElement>(".gc-pick-row.on"); if (row && box.current) box.current.scrollTop = Math.max(0, row.offsetTop - 120); }, []);
  const more = () => {
    const el = box.current;
    if (el && count < p.rows.length && el.scrollHeight - el.scrollTop - el.clientHeight < 900) setCount((n) => Math.min(p.rows.length, n + PICK_PAGE));
  };
  return (
    <div class="gc-pick" data-modal role="dialog" aria-label={t("tbChannels")}>
      <div class="gc-pick-head">
        <div class="gc-pick-title">{t("tbChannels")}</div>
        <button type="button" class="gc-round" data-focus="gc-pick-close" aria-label={t("tbClose")} onClick={p.onClose}><Icon name="close" size={24} /></button>
      </div>
      <div class="gc-pick-list" ref={box} onScroll={more}>
        {p.rows.slice(0, count).map((c, i) => {
          const nn = p.data.nowNext(c.id, p.now);
          return (
            <button type="button" key={c.id} class={`gc-pick-row${c.id === p.current ? " on" : ""}`} data-focus={`gc-pick-${i}`} onClick={() => p.onPick(i)}>
              <span class="gc-plate"><CLogo channel={c} data={p.data} /></span>
              <span class="gc-pick-t">
                <span class="gc-pick-n">{p.numberOf.get(c.id) ?? ""} {c.name}</span>
                <span class="gc-pick-s">{nn.now ? nn.now.title : t("gssNoProgramme")}</span>
              </span>
            </button>
          );
        })}
      </div>
    </div>
  );
}

/** Back (Escape, the hardware key) closes the topmost layer of this screen, once. */
function useBack(onClose: () => void) {
  const fn = useRef(onClose);
  fn.current = onClose;
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!isBack(e) || e.repeat) return;
      e.stopPropagation(); e.preventDefault(); e.stopImmediatePropagation();
      fn.current();
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, []);
}

// ====================================================================================================================
// The programme sheet
// ====================================================================================================================

function ProgSheet(p: {
  channel: Channel; programme: Programme; now: number; number: number | undefined; favorite: boolean; reminded: boolean; lead: number;
  onClose: () => void; onWatch: () => void; onFromStart: (() => void) | null; onRemind: (() => void) | null; onFav: (() => void) | null;
}) {
  const { data } = useContext(GuideContext);
  const { channel, programme: pr, now } = p;
  const wrap = useRef<HTMLDivElement>(null);
  const [text, setText] = useState(pr.desc ?? "");
  useEffect(() => {
    setText(pr.desc ?? "");
    if (pr.desc) return undefined;
    let live = true;
    void data.describe(channel.id, pr).then((x) => { if (live && x) setText(x); });
    return () => { live = false; };
  }, [pr.start, channel.id]);
  useBack(p.onClose);
  useEffect(() => { focusFirst(wrap.current ?? document, "gc-act-main"); }, []);

  const live = pr.start <= now && now < pr.stop;
  const len = Math.max(1, Math.round((pr.stop - pr.start) / MIN));
  const meta = [live ? t("gssLiveNow") : null, t("gssTimeRange", { a: clock(pr.start), b: clock(pr.stop) }), t("gssMinutes", { n: len })].filter((x): x is string => !!x).join(" · ");
  const lead = p.lead === 0 ? t("gssRemindAtStart") : t("gssRemindBefore", { d: t("gssMinutes", { n: p.lead }) });
  // The main action is what the programme allows: watch it, watch it from its start, or be reminded of it.
  const main: "watch" | "start" | "remind" = live ? "watch" : p.onFromStart ? "start" : p.onRemind ? "remind" : "watch";
  const watchRow = <Act key="w" id={main === "watch" ? "gc-act-main" : "gc-act-watch"} icon="live_tv" text={t("gssWatchChannel")} primary={main === "watch"} onClick={p.onWatch} />;
  const startRow = p.onFromStart ? <Act key="s" id={main === "start" ? "gc-act-main" : "gc-act-start"} icon="rewind" text={t("gssWatchStart")} primary={main === "start"} onClick={p.onFromStart} /> : null;
  const remindRow = p.onRemind ? (
    <Act key="r" id={main === "remind" ? "gc-act-main" : "gc-act-remind"} icon="bell" text={t(p.reminded ? "gssReminderSet" : "gssRemindMe")} value={p.reminded ? undefined : lead}
      primary={main === "remind"} checked={p.reminded} onClick={p.onRemind} />
  ) : null;
  const order = main === "start" ? [startRow, watchRow, remindRow] : main === "remind" ? [remindRow, watchRow, startRow] : [watchRow, startRow, remindRow];

  return (
    <div class="gc-wrap" data-modal ref={wrap}>
      <div class="gc-scrim" onClick={p.onClose} aria-hidden="true" />
      <div class="gc-sheet" role="dialog" aria-label={pr.title}>
        <div class="gc-sheet-body">
          <div class="gc-sheet-chan">
            <span class="gc-plate"><CLogo channel={channel} data={data} /></span>
            <span class="gc-sheet-chan-n">{p.number ?? ""}{p.number ? " · " : ""}{channel.name}</span>
          </div>
          <div class="gc-sheet-title">{pr.title}</div>
          <div class="gc-sheet-meta">{meta}</div>
          {live ? <span class="gc-bar"><i style={{ width: `${percent(pr, now)}%` }} /></span> : null}
          {text ? <div class="gc-sheet-desc">{text}</div> : null}
        </div>
        <div class="gc-acts">
          {order}
          {p.onFav ? <Act id="gc-act-fav" icon="favorite" text={t(p.favorite ? "gssRemoveFav" : "gssAddFav")} onClick={p.onFav} /> : null}
        </div>
      </div>
    </div>
  );
}

function Act(p: { id: string; icon: "live_tv" | "rewind" | "bell" | "favorite"; text: string; value?: string; primary?: boolean; checked?: boolean; onClick: () => void }) {
  return (
    <button type="button" class={`gc-act${p.primary ? " primary" : ""}`} data-focus={p.id} onClick={p.onClick}>
      <Icon name={p.icon} size={24} />
      <span class="gc-act-t">{p.text}</span>
      {p.value ? <span class="gc-act-v">{p.value}</span> : null}
      {p.checked ? <Icon name="check" size={24} /> : null}
    </button>
  );
}
