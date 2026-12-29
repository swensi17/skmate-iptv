import { useEffect, useMemo, useRef, useState } from "preact/hooks";
import { isWatched, seasonsOf, type Episode } from "@skmate/core";
import { focusFirst, Icon, Option, Popup, VirtualList } from "@skmate/ui";
import { t } from "../i18n";
import { remoteKey } from "../platform";
import { SPEEDS } from "../state/speed";
import { useGatedImage } from "./gatedImage";
import { compactLayout } from "./PlayerChrome";
import { episodeLabel } from "./episodeLabel";

/* The film player's own windows, beside the ones it shares with the channels' (PlayerChrome). */

/** "1.25x": the same in every language. */
export const speedText = (rate: number): string => `${rate}x`;

export function SpeedDialog(p: { value: number; onPick: (rate: number) => void; onClose: () => void }) {
  useEffect(() => { setTimeout(() => focusFirst(document, `sp-${p.value}`), 30); }, []);
  return (
    <Popup title={t("vodSpeed")} width={640} onClose={p.onClose}>
      {SPEEDS.map((v) => <Option key={v} id={`sp-${v}`} title={speedText(v)} checked={v === p.value} onClick={() => p.onPick(v)} />)}
    </Popup>
  );
}

const ROWS = 6;

/** The episodes of the series on screen: its season open, the remote on the episode that plays. */
export function EpisodesDialog(p: {
  episodes: readonly Episode[]; current: string;
  /** The places reached, read once as the window opens. */
  places: () => (id: string) => { positionMs: number; durationMs: number } | undefined;
  onPick: (e: Episode) => void; onClose: () => void;
}) {
  const placeOf = useMemo(p.places, []);
  const seasons = useMemo(() => seasonsOf(p.episodes), [p.episodes]);
  const playing = p.episodes.find((e) => e.id === p.current);
  const [season, setSeason] = useState(playing?.season ?? seasons[0] ?? 1);
  const list = useMemo(() => p.episodes.filter((e) => e.season === season), [p.episodes, season]);
  const at = Math.max(0, list.findIndex((e) => e.id === p.current));
  const first = useRef(true);
  const row = useRef<HTMLDivElement>(null);
  useEffect(() => {
    first.current = false;
    // The season that plays may stand far along the row.
    const on = row.current?.querySelector<HTMLElement>(".on");
    if (row.current && on) row.current.scrollLeft = on.offsetLeft - row.current.offsetLeft - 8;
  }, []);
  const rowH = compactLayout() ? 56 : 84;
  return (
    <Popup title={t("sa_content_episodes")} width={880} onClose={p.onClose} className="vod-eps">
      {seasons.length > 1 ? (
        <div class="vod-seasons" ref={row}>
          {seasons.map((s) => (
            <button key={s} type="button" class={`st-focusable vod-season${s === season ? " on" : ""}`} data-focus={`ve-season-${s}`} aria-pressed={s === season} onClick={() => setSeason(s)}>
              {s === 0 ? t("vodSpecials") : t("vodSeason", { n: s })}
            </button>
          ))}
        </div>
      ) : null}
      <VirtualList key={season} items={list} rowHeight={rowH} height={rowH * Math.min(ROWS, list.length)} idOf={(e) => e.id} initialIndex={at} autofocus={first.current} above={seasons.length > 1}
        renderRow={(e) => {
          const g = placeOf(e.id);
          return (
            <Option id={`ve-${e.id}`} chosen={e.id === p.current} checked={!!g && isWatched(g.positionMs, g.durationMs)} onClick={() => p.onPick(e)}
              title={e.title && e.title !== String(e.episode) ? `${e.episode}. ${e.title}` : episodeLabel(e)} />
          );
        }} />
    </Popup>
  );
}

/** What the film is about: the card the channels' player has for a programme. */
export function AboutFilm(p: { title: string; line: string | null; story: string; poster?: string | undefined; onClose: () => void }) {
  useEffect(() => { const id = setTimeout(() => focusFirst(document, "about-close"), 16); return () => clearTimeout(id); }, []);
  // A text longer than the card runs under ▲ ▼; the remote stays on the close button.
  const text = useRef<HTMLDivElement>(null);
  /** On a narrow screen the words run round the poster, and all of it moves together. */
  const whole = useRef<HTMLDivElement>(null);
  // A picture that does not come leaves no hole: the words stand as they did.
  const pic = useGatedImage(p.poster, true);
  const art = p.poster && pic.ready && !pic.failed;
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const k = remoteKey(e), el = [text.current, whole.current].filter((x) => x && x.scrollHeight > x.clientHeight + 1)[0];
      if (!el || (k !== "up" && k !== "down")) return;
      e.stopPropagation(); e.preventDefault();
      el.scrollTop += (k === "down" ? 1 : -1) * Math.round(el.clientHeight * 0.6);
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, []);
  return (
    <div class="pv-about" data-modal role="dialog" aria-label={p.title} onClick={p.onClose}>
      <div class={`pv-about-card${art ? " art" : ""}`} onClick={(e) => e.stopPropagation()}>
        <div class="pv-about-in" ref={whole}>
          {art ? <img class="pv-about-poster" src={pic.from} alt="" decoding="async" onLoad={() => pic.finish(true)} onError={() => pic.finish(false)} /> : null}
          <div class="pv-about-words">
            <div class="pv-about-ch"><span class="pv-about-name">{p.line ?? t("vodAbout")}</span></div>
            <div class="pv-about-title">{p.title}</div>
            <div class="pv-about-desc" ref={text}>{p.story}</div>
          </div>
        </div>
        <button class="st-focusable pv-about-close" data-focus="about-close" aria-label={t("sa_settings_close")} onClick={p.onClose}><Icon name="close" size={22} /></button>
      </div>
    </div>
  );
}
