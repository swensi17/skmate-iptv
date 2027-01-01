import { useContext, useEffect, useMemo, useRef, useState } from "preact/hooks";
import { hasArchive, type Channel } from "@skmate/core";
import type { Programme } from "@skmate/epg";
import { Button, Icon, Progress, useOwnBack } from "@skmate/ui";
import { t } from "../i18n";
import { markOf } from "../state/playlistMark";
import { UiContext } from "../state/UiContext";
import { GuideContext } from "../state/GuideContext";
import type { GuideStatus } from "../state/useGuide";
import { guideWindow, programmeAt } from "../state/guideGrid";
import type { Look } from "../state/guideLook";
import { nameIndex } from "../state/nameIndex";
import { clock } from "../time";
import { archiveDays, archiveLines } from "./dayLines";
import { ChannelLogo } from "./ChannelLogo";
import { InlineSearch } from "./InlineSearch";
import { leftLabel } from "./Left";
import { LookTools } from "./LookTools";
import { Ticks } from "./Spinner";
import "./compact.css";

/*
 * The TV Guide of a phone and a tablet: a grid of hours does not fit a narrow screen, so it is a list. Every channel
 * with its guide says what is on now and what comes next; a tap opens the channel's own day by day schedule.
 */

/** Rows are drawn in pages: the list grows as its end comes near. */
const PAGE = 40;
const DAY = 86_400_000;

interface Props {
  channels: Channel[];
  status: GuideStatus;
  onRefresh: () => void;
  onOpen: (c: Channel, list: readonly Channel[]) => void;
  onArchive: (c: Channel, p: Programme, list: readonly Channel[]) => void;
  onUpcoming: (c: Channel, p: Programme, list: readonly Channel[]) => void;
  reminded: (c: Channel, p: Programme) => boolean;
  onLook: (look: Look) => void;
}

/** The channel and day left open: back from the player, the guide is where it was. */
let saved: { channel: string | null; query: string; scroll: number; limit: number } = { channel: null, query: "", scroll: 0, limit: PAGE };

const startOfDay = (ms: number) => { const d = new Date(ms); d.setHours(0, 0, 0, 0); return d.getTime(); };
function dayName(ms: number): string {
  const lang = (typeof document !== "undefined" && document.documentElement.lang) || undefined;
  try { return new Date(ms).toLocaleDateString(lang, { weekday: "short", day: "numeric", month: "short" }); } catch { return new Date(ms).toDateString(); }
}

export function GuideCompact(p: Props) {
  const { data, now } = useContext(GuideContext);
  const { marks } = useContext(UiContext);
  const [query, setQuery] = useState(saved.query);
  const [openId, setOpenId] = useState<string | null>(saved.channel);
  const [limit, setLimit] = useState(saved.limit); // as many rows as there were: else the place far down the list is not there yet
  const list = useRef<HTMLDivElement>(null);
  const syncing = p.status.kind === "syncing";
  const rows = useMemo(() => p.channels.filter((c) => data.stored(c.id)), [p.channels, data]);
  const index = useMemo(() => nameIndex(rows), [rows]); // as the channels screen finds them: any layout, a typo
  const shown = useMemo(() => {
    return query.trim() === "" ? rows : index.search(query).map((r) => r.item);
  }, [rows, query, index]);
  const open = openId ? rows.find((c) => c.id === openId) ?? null : null;
  useEffect(() => { saved = { ...saved, channel: openId, query }; }, [openId, query]);
  useEffect(() => { if (!open && list.current) list.current.scrollTop = saved.scroll; }, [open === null]);

  if (rows.length === 0) {
    const loading = syncing || p.status.kind === "restoring";
    return (
      <div class="screen gc">
        <div class="gc-head">{t("navGuide")}<LookTools now="grid" narrow onPick={p.onLook} /></div>
        <div class="gc-state">
          {loading ? <span class="gc-spin" role="status" aria-label={t("guideLoading")}><Ticks /></span> : (
            <>
              <div class="gc-state-title">{t("gssNoGuide")}</div>
              <div class="gc-state-body">{t("guideEmptyHint")}</div>
              <Button small id="guide-empty-refresh" icon="refresh" text={t("guideRefresh")} onClick={p.onRefresh} />
            </>
          )}
        </div>
      </div>
    );
  }
  if (open) return <Day {...p} channel={open} rows={shown.length > 0 ? shown : rows} onBack={() => setOpenId(null)} />;
  return (
    <div class="screen gc">
      <div class="gc-head">
        {t("navGuide")}
        <LookTools now="grid" narrow onPick={p.onLook} />
      </div>
      <div class="gc-search">
        <InlineSearch id="guide-search" value={query} placeholder={t("filterSearch")} onChange={(v) => { setQuery(v); setLimit(PAGE); saved.scroll = 0; }} />
      </div>
      <div
        class="gc-list" ref={list}
        onScroll={(e) => {
          const el = e.currentTarget as HTMLDivElement;
          saved.scroll = el.scrollTop;
          saved.limit = limit;
          if (el.scrollTop + el.clientHeight * 2 > el.scrollHeight && limit < shown.length) setLimit((l) => l + PAGE);
        }}
      >
        {shown.length === 0 ? <div class="gc-none">{t("homeNoChannelsFound", { q: query.trim() })}</div> : null}
        {shown.slice(0, Math.max(limit, PAGE)).map((c) => {
          const all = data.of(c.id);
          const on = programmeAt(all, now);
          const next = all.find((x) => x.start > now), from = marks ? markOf(marks, c.id) : null;
          return (
            <button key={c.id} class="st-focusable gc-ch" data-focus={`gc-${c.id}`} onClick={() => setOpenId(c.id)}>
              <span class="gc-logo"><ChannelLogo channel={c} tile /></span>
              <span class="gc-body">
                <span class="gc-name">{c.name}{from ? <span class="nm-pl" style={{ color: from.color }}>{from.name}</span> : null}</span>
                <span class="gc-now">{on ? on.title : t("gssNoProgramme")}</span>
                {on ? <Progress flat value={(now - on.start) / Math.max(1, on.stop - on.start)} /> : null}
                {next ? <span class="gc-next">{clock(next.start)} {next.title}</span> : null}
              </span>
              <span class="gc-go"><Icon name="chevron" size={20} /></span>
            </button>
          );
        })}
      </div>
    </div>
  );
}

function Day(p: Props & { channel: Channel; rows: readonly Channel[]; onBack: () => void }) {
  const { data, now } = useContext(GuideContext);
  const c = p.channel;
  const wrap = useRef<HTMLDivElement>(null);
  const days = useRef<HTMLDivElement>(null);
  useOwnBack(wrap, p.onBack);
  const all = data.of(c.id);
  const today = startOfDay(now);
  const options = useMemo(() => {
    const last = all.length ? (all[all.length - 1] as Programme).stop : 0;
    const win = guideWindow(Date.now(), Math.max(last, data.horizon));
    const out: number[] = [];
    // Back as far as the channel's archive reaches. Noon steps over a clock change: every step lands in the next day.
    for (let d = Math.min(startOfDay(win.start), startOfDay(today - archiveDays(c) * DAY + DAY / 2)); d < win.end; d = startOfDay(d + DAY * 1.5)) out.push(d);
    return out;
  }, [c.id, data, today]);
  const recorded = t("gsRecorded");
  const [day, setDay] = useState(today);
  const end = startOfDay(day + DAY * 1.5);
  useEffect(() => { data.need(day, end); }, [day, data]);
  const items = useMemo(() => archiveLines(c, all, day, end, now, (a, b) => data.loaded(a, b), recorded), [c.id, all, day, end, now, data, recorded]);
  const list = useRef<HTMLDivElement>(null);
  // Today opens on what is on now; another day at its start. The day comes in parts: placed again until a finger moves it.
  const placed = useRef<number | null>(null);
  useEffect(() => {
    const el = list.current;
    if (!el || placed.current === day) return;
    const onAir = el.querySelector<HTMLElement>(".gc-item.on");
    el.scrollTop = onAir ? Math.max(0, onAir.offsetTop - el.offsetTop - 56) : 0;
    const box = days.current;
    const chip = box?.querySelector<HTMLElement>(".gc-day.on");
    if (box && chip) box.scrollLeft = Math.max(0, chip.offsetLeft - (box.clientWidth - chip.offsetWidth) / 2);
  }, [day, items.length]);

  const play = (x: Programme) => {
    if (x.start > Date.now()) p.onUpcoming(c, x, p.rows);
    else if (x.stop <= Date.now() && hasArchive(c, x.start, x.stop, Date.now())) p.onArchive(c, x, p.rows);
    else p.onOpen(c, p.rows);
  };
  return (
    <div class="screen gc" ref={wrap}>
      <div class="gc-top">
        <button class="st-focusable gc-back" data-focus="gc-back" aria-label={t("navGuide")} onClick={p.onBack}><Icon name="chevron" size={24} /></button>
        <span class="gc-logo"><ChannelLogo channel={c} tile /></span>
        <span class="gc-title">{c.name}</span>
        <button class="st-focusable gc-watch" data-focus="gc-watch" aria-label={t("gssWatchChannel")} onClick={() => p.onOpen(c, p.rows)}><Icon name="live_tv" size={24} /></button>
      </div>
      <div class="gc-days" ref={days}>
        {options.map((d) => (
          <button key={d} class={`st-focusable gc-day${d === day ? " on" : ""}`} data-focus={`gc-day-${d}`} aria-pressed={d === day} onClick={() => setDay(d)}>{dayName(d)}</button>
        ))}
      </div>
      <div class="gc-list" ref={list} onTouchStart={() => { placed.current = day; }} onWheel={() => { placed.current = day; }}>
        {items.length === 0 ? <div class="gc-none">{t("gssNoProgramme")}</div> : null}
        {items.map((x) => {
          const on = x.start <= now && now < x.stop;
          const past = x.stop <= now;
          const arch = past && hasArchive(c, x.start, x.stop, now);
          return (
            <button key={x.start} class={`st-focusable gc-item${on ? " on" : ""}${past && !arch ? " past" : ""}`} data-focus={`gc-p-${x.start}`} onClick={() => play(x)}>
              <span class="gc-time">{clock(x.start)}</span>
              <span class="gc-body">
                <span class="gc-pt">{x.title}</span>
                {on ? <><Progress flat value={(now - x.start) / Math.max(1, x.stop - x.start)} /><span class="gc-next">{leftLabel(x.stop, now)}</span></> : null}
              </span>
              {arch ? <Icon name="rewind" size={18} /> : p.reminded(c, x) && x.start > now ? <Icon name="bell" size={18} /> : null}
            </button>
          );
        })}
      </div>
    </div>
  );
}
