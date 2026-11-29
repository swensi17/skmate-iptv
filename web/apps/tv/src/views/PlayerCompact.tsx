import type { ComponentChildren } from "preact";
import { useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { groupsOf, type Channel } from "@skmate/core";
import { Icon, isBack, VirtualList, type IconName } from "@skmate/ui";
import { ZOOM_MODES, type ZoomMode } from "@skmate/player";
import { t, type Key } from "../i18n";
import { isFavorite } from "../state/favorites";
import { GuideContext } from "../state/GuideContext";
import { UiContext } from "../state/UiContext";
import { capitalize } from "../text";
import { ChannelLogo } from "./ChannelLogo";
import { TrackGlyph, useSlider, useTick } from "./PlayerChrome";
import type { PanelTab } from "./PlayerPanel";
import "./player.css";
import "./playerFormat.css";

/*
 * The player on a tablet or a phone (data-layout="compact"; the TV keeps its own HUD in PlayerView). Nothing here moves per
 * frame: the controls are drawn once per second at most, the bar only while a finger holds it, and the sheet slides by
 * transform. Sizes are in player.css under :root[data-layout="compact"].
 */

/** A tool of the player (the TV-box tiles, drawn as touch buttons). */
export interface CompactTool { id: string; icon: IconName; label: string; run: () => void; active?: boolean; glyph?: "audio" | "subtitle" }

/** The bar under the picture: the programme on air, a finger drags the moment to wind to. */
export interface CompactSeek {
  /** 0..1 of the programme now watched. */
  value: number;
  /** A finger may move it (there is an archive or a live window to wind through). */
  enabled: boolean;
  /** The words over the finger for a place on the bar. */
  bubble: (f: number) => string;
  onCommit: (f: number) => void;
  left: string;
  right: string;
  /** Behind the live edge: the dot is blue. */
  behind: boolean;
}

function Slider(p: { seek: CompactSeek; onTouch: () => void }) {
  const s = p.seek;
  const slider = useSlider({ enabled: s.enabled, onMove: p.onTouch, onCommit: s.onCommit });
  const f = slider.frac ?? s.value;
  const pct = (f * 100).toFixed(2);
  return (
    <div class={`cp-slider${slider.frac !== null ? " held" : ""}${s.enabled ? "" : " still"}${s.behind ? " behind" : ""}`} ref={slider.ref as { current: HTMLDivElement | null }}
      role="slider" aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(f * 100)} data-focus="ch-seek" tabIndex={s.enabled ? 0 : -1} {...slider.handlers}>
      <span class="cp-track"><i style={{ transform: `scaleX(${f.toFixed(4)})` }} /></span>
      <span class="cp-thumb" style={{ left: `${pct}%` }} />
      {slider.frac !== null ? <span class="cp-bubble" style={{ left: `${pct}%`, transform: `translateX(-${pct}%)` }}>{s.bubble(slider.frac)}</span> : null}
    </div>
  );
}

function ToolRow(p: { tools: CompactTool[]; onTouch: () => void }) {
  return (
    <div class="cp-tools" role="toolbar" onScroll={p.onTouch}>
      {p.tools.map((x) => (
        <button key={x.id} class={`cp-tool${x.active ? " active" : ""}`} data-focus={x.id} aria-pressed={x.active} onClick={x.run}>
          <span class="cp-tool-ico">{x.glyph ? <TrackGlyph kind={x.glyph} size={26} /> : <Icon name={x.icon} size={26} />}</span>
          <span class="cp-tool-label">{x.label}</span>
        </button>
      ))}
    </div>
  );
}

export interface CompactHudProps {
  closing: boolean;
  portrait: boolean;
  /** "12 Первый канал" and what is on. */
  channel: string;
  title: string;
  paused: boolean;
  seek: CompactSeek | null;
  tools: CompactTool[];
  /** The live edge key: shown while behind it. */
  onLive: (() => void) | null;
  onBack: () => void;
  onPlayPause: () => void;
  onPrev: () => void;
  onNext: () => void;
  /** Wind back / forward (null: nothing to wind through). */
  onBackward: (() => void) | null;
  onForward: (() => void) | null;
  onFav: () => void;
  favorite: boolean;
  /** A finger on the controls keeps them on screen. */
  onTouch: () => void;
}

/** The controls over the picture: back and what plays, the transport in the middle, the bar and the tools below. */
export function CompactHud(p: CompactHudProps) {
  return (
    <div class={`cp-hud${p.closing ? " out" : ""}${p.portrait ? " portrait" : ""}`} onPointerDown={p.onTouch}>
      <div class="cp-shade top" />
      <div class="cp-shade bottom" />
      <div class="cp-top">
        <button class="cp-btn" data-focus="cp-back" aria-label={t("playerBack")} onClick={p.onBack}><Icon name="back" size={28} /></button>
        <div class="cp-titles">
          <div class="cp-name">{p.channel}</div>
          <div class="cp-sub">{p.title}</div>
        </div>
        <button class={`cp-btn${p.favorite ? " active" : ""}`} data-focus="cp-fav" aria-pressed={p.favorite} aria-label={t(p.favorite ? "tbFavorited" : "tbFavorite")} onClick={p.onFav}>
          <Icon name={p.favorite ? "favorite" : "star"} size={26} />
        </button>
      </div>
      <div class="cp-mid">
        <button class="cp-btn" data-focus="cp-prev" aria-label={t("sa_settings_live_key_action_previous")} onClick={p.onPrev}><Icon name="skip_previous" size={30} /></button>
        {p.onBackward ? <button class="cp-btn" data-focus="tp-back" aria-label={t("playerBack30")} onClick={p.onBackward}><Icon name="rewind" size={30} /></button> : null}
        <button class="cp-btn big" data-focus="tp-pause" aria-label={t(p.paused ? "playerPlay" : "playerPause")} onClick={p.onPlayPause}><Icon name={p.paused ? "play" : "pause"} size={40} /></button>
        {p.onForward ? <button class="cp-btn" data-focus="tp-fwd" aria-label={t("playerFwd30")} onClick={p.onForward}><Icon name="fast_forward" size={30} /></button> : null}
        <button class="cp-btn" data-focus="cp-next" aria-label={t("sa_settings_live_key_action_next")} onClick={p.onNext}><Icon name="skip_next" size={30} /></button>
      </div>
      <div class="cp-bottom">
        {p.seek ? (
          <div class="cp-seekrow">
            <span class="cp-time">{p.seek.left}</span>
            <Slider seek={p.seek} onTouch={p.onTouch} />
            <span class="cp-time end">{p.seek.right}</span>
            {p.onLive ? <button class="cp-live" data-focus="tp-live" onClick={p.onLive}><i />{t("tbGoLive")}</button> : null}
          </div>
        ) : null}
        {!p.portrait ? <ToolRow tools={p.tools} onTouch={p.onTouch} /> : null}
      </div>
    </div>
  );
}

/** Portrait: under the picture the channel and its programme, the tools, and the channel list (always there). */
export function CompactBelow(p: {
  head: ComponentChildren;
  tools: CompactTool[];
  onTouch: () => void;
  children: ComponentChildren;
}) {
  return (
    <div class="cp-below">
      <div class="cp-now">{p.head}</div>
      <ToolRow tools={p.tools} onTouch={p.onTouch} />
      <div class="cp-below-list">{p.children}</div>
    </div>
  );
}

/** Landscape: the channel list as a sheet sliding in from the right edge, over the picture that keeps playing. */
export function CompactSheet(p: { closing: boolean; title: string; onClose: () => void; children: ComponentChildren }) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!isBack(e) || e.repeat) return; // a held Back is counted by installDpad
      e.stopPropagation(); e.preventDefault();
      p.onClose();
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, [p.onClose]);
  return (
    <div class={`cp-sheet-wrap${p.closing ? " out" : ""}`}>
      <div class="cp-scrim" onClick={p.onClose} aria-hidden="true" />
      <aside class="cp-sheet" role="dialog" aria-label={p.title}>
        <div class="cp-sheet-head">
          <div class="cp-sheet-title">{p.title}</div>
          <button class="cp-btn" data-focus="cp-sheet-close" aria-label={t("sa_settings_close")} onClick={p.onClose}><Icon name="close" size={26} /></button>
        </div>
        <div class="cp-sheet-body">{p.children}</div>
      </aside>
    </div>
  );
}

interface CatItem { key: string; label: string; channels: readonly Channel[] }

/** The playing channel's list, by category chips: what the channel panel of the TV-box shows, for a finger. */
export function CompactList(p: {
  kind: PanelTab;
  channels: readonly Channel[];
  catalog: readonly Channel[];
  playing: Channel;
  recents: readonly Channel[];
  favorites: ReadonlySet<string>;
  onPick: (c: Channel, list: readonly Channel[]) => void;
}) {
  const ui = useContext(UiContext);
  const { data } = useContext(GuideContext);
  const now = useTick(30_000);
  const cats = useMemo<CatItem[]>(() => {
    const favs = p.catalog.filter((c) => isFavorite(p.favorites, c));
    const archive = p.catalog.filter((c) => (c.catchupDays ?? 0) > 0);
    return [
      // The list the player steps through now is the first chip when it is not the whole playlist (a category, the favourites).
      ...(favs.length > 0 ? [{ key: "~fav", label: t("favorites"), channels: favs }] : []),
      ...(p.recents.length > 0 ? [{ key: "~recent", label: t("groupRecent"), channels: p.recents }] : []),
      ...(archive.length > 0 ? [{ key: "~archive", label: t("groupArchive"), channels: archive }] : []),
      { key: "~all", label: t("allChannels"), channels: p.catalog },
      ...groupsOf(p.catalog).map((g) => ({ key: g.name, label: capitalize(g.name) || "—", channels: g.channels })),
    ];
  }, [p.catalog, p.favorites, p.recents]);
  const initial = useMemo(() => {
    if (p.kind === "history" && p.recents.length > 0) return "~recent";
    const has = (key: string) => cats.some((c) => c.key === key && c.channels.some((x) => x.id === p.playing.id));
    if (p.channels.length === p.catalog.length) return "~all";
    return has(p.playing.group) ? p.playing.group : "~all";
  }, []);
  const [key, setKey] = useState(initial);
  const list = cats.find((c) => c.key === key)?.channels ?? p.channels;

  // The list is as tall as the room it has (the window changes with a turn and the soft keyboard).
  const box = useRef<HTMLDivElement>(null);
  const chips = useRef<HTMLDivElement>(null);
  const [h, setH] = useState(0);
  useLayoutEffect(() => {
    let late: ReturnType<typeof setTimeout> | undefined;
    const measure = () => { const n = box.current?.clientHeight ?? 0; if (n > 0) setH((cur) => (cur === n ? cur : n)); };
    const on = () => { measure(); clearTimeout(late); late = setTimeout(measure, 150); };
    on();
    window.addEventListener("resize", on);
    return () => { window.removeEventListener("resize", on); clearTimeout(late); };
  }, []);
  useEffect(() => {
    const c = chips.current;
    const el = c ? (Array.from(c.children) as HTMLElement[]).find((x) => x.dataset.key === key) : undefined;
    if (c && el) c.scrollLeft = Math.max(0, el.offsetLeft - (c.clientWidth - el.offsetWidth) / 2);
  }, [key]);
  // Focus on a row that sticks out must not scroll the clipped list by itself (the virtual list has its own offset).
  const keepTop = (e: Event) => { const el = e.target as HTMLElement; if (el.scrollTop !== 0 && el.classList.contains("vlist")) el.scrollTop = 0; };
  const start = Math.max(0, list.findIndex((c) => c.id === p.playing.id));
  return (
    <div class="cp-list">
      <div class="cp-chips" ref={chips} role="tablist">
        {cats.map((c) => (
          <button key={c.key} class={`cp-chip${c.key === key ? " sel" : ""}`} data-key={c.key} data-focus={`cc:${c.key}`} role="tab" aria-selected={c.key === key} onClick={() => setKey(c.key)}>
            <span>{c.label}</span>
          </button>
        ))}
      </div>
      <div class="cp-rows" ref={box} onScrollCapture={keepTop as unknown as (e: Event) => void}>
        {list.length === 0 ? <div class="cp-none">{t("recentEmpty")}</div> : h > 0 ? (
          <VirtualList
            key={`${key}|${h}`} items={list} rowHeight={64} height={h} paging={false} initialIndex={start}
            idOf={(c) => `pc-${c.id}`}
            renderRow={(c, i) => {
              const on = ui.program ? data.nowNext(c.id, now) : { now: null, progress: 0 };
              const playing = c.id === p.playing.id;
              return (
                <button class={`cp-row${playing ? " playing" : ""}`} data-focus={`pc-${c.id}`} onClick={() => p.onPick(c, list)}>
                  {ui.logos ? <span class="cp-row-logo"><ChannelLogo channel={c} /></span> : null}
                  <span class="cp-row-text">
                    <span class="cp-row-name">{ui.numbers ? <span class="n">{i + 1}</span> : null}<span class="t">{c.name}</span>{(c.catchupDays ?? 0) > 0 ? <span class="cp-row-arch"><Icon name="rewind" size={16} /></span> : null}</span>
                    {on.now ? (
                      <>
                        <span class="cp-row-prog">{on.now.title}</span>
                        <span class="cp-row-bar"><i style={{ width: `${Math.round(on.progress * 100)}%` }} /></span>
                      </>
                    ) : <span class="cp-row-prog">{t("tbNoGuideShort")}</span>}
                  </span>
                  {playing ? <span class="cp-row-end" aria-label={t("tbLive")}><Icon name="play" size={20} /></span> : null}
                </button>
              );
            }}
          />
        ) : null}
      </div>
    </div>
  );
}

// ---------------------------------------------------------------------------------------------------------------
// The picture format (zoom) for a finger
// ---------------------------------------------------------------------------------------------------------------

const FORMAT_LABEL: Record<ZoomMode, Key> = {
  fit: "sa_player_zoom_fit_screen", crop: "sa_player_zoom_fill_crop", stretch: "sa_player_zoom_stretch",
  original: "sa_player_zoom_original", "16_9": "sa_player_zoom_force_16_9", "4_3": "sa_player_zoom_force_4_3",
};

/** The six formats as a bottom sheet: one tap picks (and closes), a tap on the wash or Back closes without a change. */
export function CompactFormat(p: { value: ZoomMode; onPick: (z: ZoomMode) => void; onClose: () => void }) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!isBack(e) || e.repeat) return;
      e.stopPropagation(); e.preventDefault(); e.stopImmediatePropagation();
      p.onClose();
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, [p.onClose]);
  return (
    <div class="cf-wrap" data-modal>
      <div class="cf-scrim" onClick={p.onClose} aria-hidden="true" />
      <div class="cf-sheet" role="dialog" aria-label={t("tbZoom")}>
        <div class="cf-title">{t("tbZoom")}</div>
        <div class="cf-list">
          {ZOOM_MODES.map((z) => (
            <button key={z} class={`cf-row${z === p.value ? " on" : ""}`} data-focus={`za-${z}`} aria-pressed={z === p.value} onClick={() => p.onPick(z)}>
              <span class="cf-label">{t(FORMAT_LABEL[z])}</span>
              {z === p.value ? <span class="cf-tick"><Icon name="check" size={24} /></span> : null}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
