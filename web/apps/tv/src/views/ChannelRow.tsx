import { markOf } from "../state/playlistMark";
import { liveTitle } from "@skmate/epg";
import { createOkHold } from "../okHold";
import { useContext, useEffect, useRef, useState } from "preact/hooks";
import type { Channel } from "@skmate/core";
import { focusFirst, Icon, isCompact, isMenuKey, memoRow, Presence, useSettled } from "@skmate/ui";
import { t } from "../i18n";
import { GuideContext } from "../state/GuideContext";
import { UiContext } from "../state/UiContext";
import { ChannelLogo } from "./ChannelLogo";
import { ChannelMenu, ChannelSchedule } from "./ChannelMenu";
import { DaysTag } from "./DaysTag";
import { leftLabel, timeLeftText } from "./Left";
import { StageIcon } from "./GroupIcon";
import { holdProps, holdSpent } from "./longPress";
import "./channel.css";
import { focusSurvivor, rowsAround } from "../state/hideFocus";

/** One object for each size: a new one at every draw was a style to compare again. */
const zooms: Record<string, { zoom: string }> = {};
export const zoomStyle = (z: number | undefined): { zoom: string } | undefined => (z && z !== 1 ? (zooms[z] ??= { zoom: String(z) }) : undefined);

const isEnter = (e: KeyboardEvent) => e.key === "Enter" || e.keyCode === 13;
/** OK held this long opens the channel's menu instead of the channel. */

/** The archive in few words: "3 дн." (the word "archive" is dropped; the clock beside it says it), the unit as the language writes it. */
function archiveShort(n: number): string {
  const s = t("archiveDays", { n });
  const at = s.search(/\d/);
  return at > 0 ? s.slice(at) : s;
}

/**
 * One channel in a list. OK opens it; OK held (or a right click) opens its menu: favourite, watch, programme.
 * The Menu key opens the same menu. Drawn again only when its own data changes (memoRow): a step in a list of
 * thousands redraws the two rows whose focus moved, not every row on the screen.
 */
export const ChannelRow = memoRow(function ChannelRow(props: {
  channel: Channel; index: number; favorite: boolean;
  /** False: every channel of this list is of one playlist, so the row does not name it. */
  showPlaylist?: boolean;
  onOpen: (c: Channel) => void; onFav: (c: Channel) => void; onFocus?: (c: Channel) => void;
  /** The channel on the screen now: marked with a play sign in the player's list. */
  playing?: boolean;
  /** "Programme" in the menu: a list with a day column beside it shows it there; without this, a sheet opens. */
  onSchedule?: (c: Channel) => void;
  /** "Move" in the menu, for a list the viewer may put in their own order. */
  onMove?: (c: Channel) => void;
  /** "Move" carries it within its own category (state/moveIn.ts). */
  moveOwn?: boolean;
  canMove?: (channel: Channel) => boolean;
  /**
   * "live": Android's channel row of the channels screen (LiveStage.kt LiveStageRow, TV-box look): 92 high, the
   * number from the left, the logo plate, the name and "programme · time left", the progress bar on the focused row,
   * the blue archive tag in the top-right corner, the playing mark and the heart at the end.
   */
  variant?: "live" | "tile";
  /** The channel's number in the playlist (the "live" row shows it; others show their place in the list). */
  number?: number;
  /** "live": this channel is in the preview beside the list (the blue pause mark). */
  previewing?: boolean;
  /** The channel whose programme the column shows (three columns, list squeezed to logos). */
  opened?: boolean;
  /** The whole row drawn at this size (rowFit.ts rowZoom); 1 or none: as it is. */
  zoom?: number | undefined;
  /** Watched before (2.6.0): the history mark at the row's end. */
  watched?: boolean;
}) {
  const { channel } = props;
  const { data, now } = useContext(GuideContext);
  const ui = useContext(UiContext);
  // With every playlist shown at once each list mixes them: the row says which one the channel is from (#3455, #5676).
  const plMark = ui.marks && props.showPlaylist !== false ? markOf(ui.marks, channel.id) : null;
  // Under a held ▲ ▼ the row has all its words at once; its logo, archive tag and marks come when the list stands (see runGate).
  const settled = useSettled();
  const { now: on, progress } = ui.program ? data.nowNext(channel.id, now) : { now: null, progress: 0 };

  // OK is taken on its release: a short press opens the channel, a long one (the timer fires first) the menu.
  const [layer, setLayer] = useState<null | "menu" | "schedule">(null);
  // The "live" row: drawn as focused (its progress bar, the scrolling lines) only while it has focus.
  const [lit, setLit] = useState(false);
  const press = useRef(createOkHold()).current;
  const cancel = () => press.cancel();
  useEffect(() => cancel, []);
  const close = (refocus = true) => {
    setLayer(null);
    if (refocus) setTimeout(() => focusFirst(document, `ch-${channel.id}`), 0);
  };
  const onKeyDown = (e: KeyboardEvent) => {
    // The remote's Menu key opens the same menu as holding OK (LiveScreen.kt:999). No colour key does anything (Android has none).
    if (isMenuKey(e)) { e.preventDefault(); cancel(); setLayer("menu"); return; }
    if (!isEnter(e)) return;
    e.preventDefault(); // no click on the press: the release decides
    if (layer !== null) return;
    // Held long enough: the menu, and this press is spent (its release lands in the menu, or nowhere).
    press.down(() => setLayer("menu"), e.repeat);
  };
  const onKeyUp = (e: KeyboardEvent) => {
    if (!isEnter(e)) return;
    press.up(() => props.onOpen(channel));
  };

  const layers = (
    <>
      <Presence show={layer === "menu"}>
        {(out) => (
          <ChannelMenu
            channel={channel} favorite={props.favorite} closing={out} onClose={() => close()}
            onFav={() => {
              // Taken off inside Favourites the row goes, and the cursor with it: the next row takes it.
              const ids = rowsAround("ch-", channel.id);
              props.onFav(channel); close();
              setTimeout(() => { const on = document.activeElement; if (!on || on === document.body) focusSurvivor(ids); }, 30);
            }}
            onHide={(hide) => { const ids = rowsAround("ch-", channel.id); hide(); close(false); setTimeout(() => focusSurvivor(ids), 30); }}
            onMove={props.onMove && props.canMove?.(channel) !== false ? () => { close(false); props.onMove?.(channel); } : undefined} moveOwn={props.moveOwn}
            onWatch={() => { close(false); props.onOpen(channel); }}
            onSchedule={() => {
              if (props.onSchedule) { close(false); props.onSchedule(channel); } else setLayer("schedule");
            }}
          />
        )}
      </Presence>
      <Presence show={layer === "schedule"}>
        {(out) => (
          <ChannelSchedule channel={channel} closing={out} onClose={() => close()} onWatch={() => { close(false); props.onOpen(channel); }} />
        )}
      </Presence>
    </>
  );

  // A tile of the channels grid (Settings › channel list view: tiles): the number, the logo, the name, what is on.
  if (props.variant === "tile") {
    return (
      <>
        <button
          class={`st-focusable ltile${on ? " has-prog" : ""}${props.previewing ? " previewing" : ""}`} data-focus={`ch-${channel.id}`}
          {...holdProps(() => { cancel(); setLayer("menu"); })}
          onClick={() => { if (holdSpent()) return; props.onOpen(channel); }}
          onFocus={() => { setLit(true); props.onFocus?.(channel); }}
          onBlur={() => { setLit(false); cancel(); }}
          onKeyDown={onKeyDown as unknown as (e: Event) => void}
          onKeyUp={onKeyUp as unknown as (e: Event) => void}
          onContextMenu={(e) => { e.preventDefault(); e.stopPropagation(); setLayer("menu"); }}
        >
          {ui.numbers ? <span class="ltile-num">{props.number ?? props.index + 1}</span> : null}
          {channel.catchupDays ? <DaysTag days={channel.catchupDays} /> : null}
          <span class="ltile-logo"><ChannelLogo channel={channel} tile /></span>
          <Marquee class="ltile-name" text={channel.name} on={lit} lines />
          {on ? <Marquee class="ltile-prog" text={on.title} on={lit} lines /> : <span class="ltile-prog none">{" "}</span>}
          {settled && plMark ? <span class="ltile-pl" style={{ color: plMark.color }}>{plMark.name}</span> : null}
          <span class="ltile-bar">{on ? <i style={{ width: `${(progress * 100).toFixed(1)}%` }} /> : null}</span>
          {props.previewing ? <span class="ltile-playing"><StageIcon name="pause_fill" size={22} /></span> : props.favorite ? <span class="ltile-fav"><StageIcon name="favorite_fill" size={18} /></span> : null}
        </button>
        {layers}
      </>
    );
  }

  if (props.variant === "live") {
    const left = on ? timeLeftText(on.stop, now) : "";
    // Compact: a finger cannot focus a row to light its progress bar, so every row shows it; a held finger opens the menu.
    const compact = isCompact();
    return (
      <>
        <button
          class={`st-focusable st-row lrow${on ? " has-prog" : ""}${props.index === 0 ? " st-row-first" : ""}${props.opened ? " opened" : ""}${channel.catchupDays ? " has-days" : ""}${plMark ? " pl-marked" : ""}`} data-focus={`ch-${channel.id}`} style={zoomStyle(props.zoom)}
          {...holdProps(() => { cancel(); setLayer("menu"); })}
          onClick={() => { if (holdSpent()) return; props.onOpen(channel); }}
          onFocus={() => { setLit(true); props.onFocus?.(channel); }}
          onBlur={() => { setLit(false); cancel(); }}
          onKeyDown={onKeyDown as unknown as (e: Event) => void}
          onKeyUp={onKeyUp as unknown as (e: Event) => void}
          onContextMenu={(e) => { e.preventDefault(); e.stopPropagation(); setLayer("menu"); }}
        >
          {/* The number on the logo's top right corner (a plate of its own), or in a column left of it: Settings › channel number on the logo. */}
          {ui.numbers && ui.onLogo === false ? <span class="lrow-num left">{props.number ?? props.index + 1}</span> : null}
          <span class="lrow-logo">
            {settled ? <ChannelLogo channel={channel} tile /> : <span class="logo-tile wait" />}
            {ui.numbers && ui.onLogo !== false ? <span class="lrow-num">{props.number ?? props.index + 1}</span> : null}
          </span>
          <span class="lrow-text">
            <Marquee class="lrow-name" text={channel.name} on={lit} />
            {on ? <Marquee class="lrow-prog" text={on.title} tail={left ? ` · ${left}` : ""} on={lit} /> : null}
            {on ? <span class="lrow-bar">{lit || compact ? <i style={{ width: `${(progress * 100).toFixed(1)}%` }} /> : null}</span> : null}
          </span>
          {/* Always there and never squeezed: every row's text and bar end at the same place, with a mark or without. */}
          {settled ? <span class="lrow-end">
            {props.watched && !props.previewing ? <span class="lrow-seen"><StageIcon name="history" size={20} /></span> : null}
            {props.previewing ? <span class="lrow-playing"><StageIcon name="pause_fill" size={30} /></span> : null}
            {props.favorite && !props.previewing ? <span class="lrow-fav"><StageIcon name="favorite_fill" size={22} /></span> : null}
          </span> : <span class="lrow-end" />}
          {settled && channel.catchupDays ? <DaysTag days={channel.catchupDays} /> : null}
          {settled && plMark ? <PlaylistCorner mark={plMark} on={lit} /> : null}
          <span class="mini-num">{props.number ?? props.index + 1}</span>
          {on ? <span class="mini-bar"><i style={{ width: `${(progress * 100).toFixed(1)}%` }} /></span> : null}
        </button>
        {layers}
      </>
    );
  }

  return (
    <>
      <button
        class="row ch" data-focus={`ch-${channel.id}`}
        {...holdProps(() => { cancel(); setLayer("menu"); })}
        onClick={() => { if (holdSpent()) return; props.onOpen(channel); }}
        onFocus={() => props.onFocus?.(channel)}
        onBlur={cancel}
        onKeyDown={onKeyDown as unknown as (e: Event) => void}
        onKeyUp={onKeyUp as unknown as (e: Event) => void}
        onContextMenu={(e) => { e.preventDefault(); e.stopPropagation(); setLayer("menu"); }}
      >
        {ui.numbers ? <span class="num">{props.index + 1}</span> : null}
        {ui.logos ? <ChannelLogo channel={channel} /> : null}
        <span class="grow two">
          <span class="nm">{channel.name}{plMark ? <span class="nm-pl" style={{ color: plMark.color }}>{plMark.name}</span> : null}</span>
          {on ? (
            <>
              <span class="prog"><Title text={on.title} /><span class="left"> · {leftLabel(on.stop, now)}</span></span>
              <span class="bar"><span class="bar-fill" style={{ width: `${Math.round(progress * 100)}%` }} /></span>
            </>
          ) : null}
        </span>
        {/* The right edge: a sign that this channel is on the screen in the top corner, the archive under it. No category tag. */}
        {props.playing || props.favorite || channel.catchupDays ? (
          <span class="redge">
            <span class="rtop">
              {props.favorite ? <span class="star">★</span> : null}
              {props.playing ? <span class="now-mark" aria-hidden="true"><Icon name="play" size={22} /></span> : null}
            </span>
            {channel.catchupDays ? <span class="tag"><Icon name="history" size={18} />{archiveShort(channel.catchupDays)}</span> : null}
          </span>
        ) : null}
      </button>
      {layers}
    </>
  );
});

/** Android's basicMarquee speed (MarqueeDefaults.Velocity, 30 dp/s = 54 design px/s) and FocusMarquee's delays. */
const MARQUEE_PX_S = 54;
const MARQUEE_DELAY_MS = 900;

/**
 * One line of a focused row (ui/components/FocusMarquee.kt): cut with "…" at rest; while [on], a line that does not fit
 * scrolls to its end after 900 ms, the text repeated a third of the box apart, and again after each 900 ms pause.
 * Only a transform moves (the Web Animations API, Chromium 36+). [tail] is drawn in the same line at 60% (the time left).
 */
/**
 * Which playlist a row comes from (Android StagePlaylistCorner): the playlist's whole name in its colour and outline,
 * in the row's bottom-right corner, the same width on every row so the lines stop at one place; a longer name scrolls
 * inside it on the focused row alone: a list full of them moving is too much for an old TV.
 */
export function PlaylistCorner(p: { mark: { name: string; color: string }; on: boolean }) {
  return (
    <span class="pl-corner" style={{ color: p.mark.color }}>
      <Marquee class="pl-corner-t" text={p.mark.name} on={p.on} />
    </span>
  );
}

/** The same walk by a CSS transition, for the engines without Element.animate (Tizen 2.4): the line stood there cut. */
function slide(el: HTMLElement, d: number, move: number, rest: number): () => void {
  let timer: ReturnType<typeof setTimeout>;
  const put = (how: string, to: string) => { const s = el.style as unknown as Record<string, string>; s.webkitTransition = s.transition = how; s.webkitTransform = s.transform = to; };
  const go = () => {
    put("none", "translateX(0)");
    void el.offsetWidth; // the start is drawn before the walk
    const s = el.style as unknown as Record<string, string>;
    s.webkitTransition = `-webkit-transform ${move}ms linear`; s.transition = `transform ${move}ms linear`;
    s.webkitTransform = s.transform = `translateX(${-d}px)`;
    timer = setTimeout(go, move + rest);
  };
  go();
  return () => { clearTimeout(timer); put("none", ""); };
}

/** [endless]: the line goes round without a stop, as the player's title does. [lines]: it may stand in two lines, and runs when they do not hold it. */
export function Marquee(p: { class: string; text: string; tail?: string; on: boolean; endless?: boolean; lines?: boolean }) {
  // A live broadcast's title (#950): its invisible mark drawn as a red dot before the text.
  const live = liveTitle(p.text);
  const box = useRef<HTMLSpanElement>(null);
  const [run, setRun] = useState<number | null>(null); // the gap between the copies, once the line is known not to fit
  useEffect(() => {
    setRun(null);
    if (!p.on) return;
    const id = setTimeout(() => {
      const el = box.current;
      if (el && (el.scrollWidth > el.clientWidth + 1 || (p.lines && el.scrollHeight > el.clientHeight + 8))) setRun(p.endless ? 72 : Math.round(el.clientWidth / 3));
    }, MARQUEE_DELAY_MS);
    return () => clearTimeout(id);
  }, [p.on, p.text, p.tail]);
  const inner = useRef<HTMLSpanElement>(null);
  useEffect(() => {
    const el = inner.current;
    if (run === null || !el) return;
    const first = el.firstElementChild as HTMLElement | null;
    const d = (first?.offsetWidth ?? 0) + run;
    const move = (d / MARQUEE_PX_S) * 1000;
    const total = move + MARQUEE_DELAY_MS;
    if (typeof el.animate !== "function") return slide(el, d, move, p.endless ? 0 : MARQUEE_DELAY_MS);
    const anim = p.endless ? el.animate([{ transform: "translateX(0)" }, { transform: `translateX(${-d}px)` }], { duration: move, iterations: Infinity, easing: "linear" }) : el.animate(
      [{ transform: "translateX(0)" }, { transform: `translateX(${-d}px)`, offset: move / total }, { transform: `translateX(${-d}px)` }],
      { duration: total, iterations: Infinity, easing: "linear" },
    );
    return () => anim.cancel();
  }, [run]);
  const content = <>{live.live ? <i class="live-mark" /> : null}{live.text}{p.tail ? <span class="mq-tail">{p.tail}</span> : null}</>;
  return (
    <span class={`${p.class}${run !== null ? " mq-run" : ""}`} ref={box}>
      {run === null ? content : (
        <span class="mq-in" ref={inner}><span class="mq-copy">{content}</span><span class="mq-copy" style={{ marginLeft: `${run}px` }}>{content}</span></span>
      )}
    </span>
  );
}

/** A programme title; a live broadcast's (#950) with the red dot before it. */
export function Title({ text }: { text: string }) {
  const l = liveTitle(text);
  return <>{l.live ? <i class="live-mark" /> : null}{l.text}</>;
}
