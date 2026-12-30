import { useState } from "preact/hooks";
import { Icon, type IconName } from "@skmate/ui";
import { t } from "../i18n";
import { desktop } from "../state/desktop";
import { Marquee } from "./ChannelRow";
import { compactLayout, hms, type InfoClockPlace, TrackGlyph } from "./PlayerChrome";
import { SeekTimeline } from "./SeekTimeline";
import { StreamCorner } from "./StreamCorner";
import { PIN } from "./pinMark";
import { TransportIcon } from "./TransportIcon";

export interface FilmTile { id: string; icon: IconName | "audio" | "subtitle" | "skip" | "pin"; label: string; active?: boolean; run: () => void }

const PinMark = () => (
  <svg width="32" height="32" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d={PIN} /></svg>
);

/** A triangle against a line, drawn as the menus' marks are. */
const SkipMark = () => (
  <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 5.9v12.2c0 1.1 1.2 1.7 2.1 1.1l8.6-6.1c.8-.5.8-1.7 0-2.2L7.1 4.8C6.2 4.2 5 4.8 5 5.9ZM19.5 5v14" /></svg>
);

/**
 * A film's controls, in the channels' look: the title and the line under it, the timeline, the keys, the tiles. Every
 * part of it is in reach at once: the arrows walk them, ◀ ▶ on the timeline wind.
 */
export function FilmHud(p: {
  title: string;
  subtitle: string | null;
  position: number;
  duration: number;
  paused: boolean;
  /** Where the clock stands (Settings › Clock position), null for none. */
  clock: InfoClockPlace | null;
  textSize: number;
  tiles: readonly FilmTile[];
  onBack: () => void;
  onPlayPause: () => void;
  onWind: (forward: boolean) => void;
  /** A place picked on the timeline with a pointer, in ms. */
  onPick: (ms: number) => void;
  prev: { label: string; run: () => void } | null;
  next: { label: string; run: () => void } | null;
  /** A channel's video: the keys go to the videos beside it, ◀ ▶ on the timeline still wind. */
  inList?: boolean;
  onStartOver: () => void;
  /** Fading out. */
  out: boolean;
}) {
  const [drag, setDrag] = useState<number | null>(null);
  const known = p.duration > 0;
  const at = drag !== null ? drag * p.duration : p.position;
  const fracOf = (e: PointerEvent) => {
    const b = (e.currentTarget as HTMLElement).getBoundingClientRect();
    return Math.max(0, Math.min(1, (e.clientX - b.left) / Math.max(1, b.width)));
  };
  const key = (id: string, icon: string, label: string, run: (() => void) | undefined) => (
    <button class="tp-key" data-focus={id} aria-label={label} disabled={!run} onClick={run}><TransportIcon name={icon} /></button>
  );
  const place = known ? `${hms(at)} / ${hms(p.duration)}` : null;
  // A phone has no room beside the keys: there the place reached stands in the line under the title.
  const phone = compactLayout();
  const beside = phone ? place : known ? t("tbMinutes", { n: Math.round(p.duration / 60_000) }) : null;
  return (
    <div class={`tb-hud tiles${p.out ? " out" : ""}`}>
      <div class="tb-shade" />
      <div class="tb-top">
        <button class="tb-back" aria-label={t("wzBack")} onClick={p.onBack}><Icon name="back" size={24} /></button>
        {p.clock === 0 || p.clock === 1 ? <StreamCorner place={p.clock} /> : null}
      </div>
      <div class="tb-col" data-text={String(p.textSize)}>
        {p.clock === 2 ? <StreamCorner place={2} /> : null}
        <Marquee class="tb-title" text={p.title} on={!p.out} endless />
        {p.subtitle || beside ? (
          <div class="tb-line">
            {p.subtitle ? <span class="tb-ch"><span class="tb-ch-name">{p.subtitle}</span></span> : null}
            {beside ? <span>{beside}</span> : null}
          </div>
        ) : null}
        {known ? (
          <SeekTimeline dot={Math.max(0, Math.min(1, at / p.duration))} marks={[]} seeking behind={false} touchable dragging={drag !== null} peek={null}
            counter={drag !== null ? hms(at) : null}
            onPointerDown={(e) => { try { (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId); } catch { /* old engines */ } setDrag(fracOf(e)); }}
            onPointerMove={(e) => { if (drag !== null) setDrag(fracOf(e)); }}
            onPointerUp={(e) => { if (drag !== null) { setDrag(null); p.onPick(fracOf(e) * p.duration); } }}
            onPointerCancel={() => setDrag(null)} />
        ) : null}
        <div class="tp-row tp-row3" role="toolbar">
          <span class="tpk-side">{place && !phone ? (
            // A step left of the keys; OK there lights the dot of the timeline, and the arrows move it.
            <button class="tp-time" data-focus="vod-time" aria-label={place} onClick={(e) => ((e.currentTarget as HTMLElement).closest(".tb-col")?.querySelector("[data-focus=tp-bar]") as HTMLElement | null)?.focus()}>{hms(at)}<i>/ {hms(p.duration)}</i></button>
          ) : null}</span>
          <span class="tpk-mid">
            {p.prev || p.inList ? key("vod-prev", "prev", p.prev?.label ?? "", p.prev?.run) : null}
            {p.inList ? null : key("vod-back", "back", "◀◀", () => p.onWind(false))}
            {key("vod-play", p.paused ? "play" : "pause", t(p.paused ? "playerPlay" : "playerPause"), p.onPlayPause)}
            {p.inList ? null : key("vod-fwd", "fwd", "▶▶", () => p.onWind(true))}
            {p.next || p.inList ? key("vod-next", "next", p.next?.label ?? "", p.next?.run) : null}
          </span>
          {/* Where the channels' player has it for a recording: at the right end, its words under it while it is chosen. A phone
              has no room for it beside five keys: there the timeline is drawn to its start. */}
          <span class="tpk-side end">
            {known && !phone ? (
              <button class="tp-key named" data-focus="vod-restart" aria-label={t("playerStartOver")} onClick={p.onStartOver}>
                <TransportIcon name="restart" /><span class="tp-key-name">{t("playerStartOver")}</span>
              </button>
            ) : null}
          </span>
        </div>
        <div class="tb-tiles vod-tiles" role="toolbar">
          {/* A mouse has no Back key: on a computer the way out of the film stands first in the row. */}
          {desktop() ? (
            <button class="tb-tile" data-focus="vod-out" onClick={p.onBack}>
              <span class="tb-disc"><Icon name="back" size={32} /></span>
              <span class="tb-tile-label">{t("wzBack")}</span>
            </button>
          ) : null}
          {p.tiles.map((x) => (
            <button key={x.id} class={`tb-tile${x.active ? " active" : ""}`} data-focus={x.id} aria-pressed={x.active} onClick={x.run}>
              <span class="tb-disc">{x.icon === "audio" || x.icon === "subtitle" ? <TrackGlyph kind={x.icon} size={32} /> : x.icon === "skip" ? <SkipMark /> : x.icon === "pin" ? <PinMark /> : <Icon name={x.icon} size={32} />}</span>
              <span class="tb-tile-label">{x.label}</span>
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
