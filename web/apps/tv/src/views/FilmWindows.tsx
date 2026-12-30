import { useEffect, useMemo, useRef, useState } from "preact/hooks";
import { isWatched, seasonsOf, type Episode } from "@skmate/core";
import { focusFirst, Icon, Option, Popup, VirtualList } from "@skmate/ui";
import { t } from "../i18n";
import { SPEEDS } from "../state/speed";
import type { Settings } from "../state/settings";
import { kinoWords } from "./kinoWords";
import { skipChoices } from "./skipChoices";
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

export function SkipDialog(p: { value: Settings["skipParts"]; onPick: (v: Settings["skipParts"]) => void; onClose: () => void }) {
  useEffect(() => { setTimeout(() => focusFirst(document, `sk-${p.value}`), 30); }, []);
  return (
    <Popup title={kinoWords().skipSet as string} width={640} onClose={p.onClose}>
      {skipChoices().map((x) => <Option key={x.v} id={`sk-${x.v}`} title={x.name} checked={x.v === p.value} onClick={() => p.onPick(x.v)} />)}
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
