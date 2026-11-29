import { useEffect, useMemo, useState } from "preact/hooks";
import { canResume, isWatched, seasonsOf, type Episode, type Movie, type Show } from "@skmate/core";
import { focusFirst, Icon, useLayout, useReturnFocus } from "@skmate/ui";
import { t } from "../i18n";
import type { VodSource } from "../state/library";
import type { Progress } from "../state/progress";
import { clockOf } from "./VodPlayer";
import { Poster } from "./VodView";
import { Ticks } from "./Spinner";
import "./screens.css";

export const episodeLabel = (e: Episode): string => t("vodSE", { s: e.season, e: e.episode });
const seasonName = (s: number): string => (s === 0 ? t("vodSpecials") : t("vodSeason", { n: s }));

/**
 * A film's or a show's card, as on Android: poster, year, rating, plot; Play, or Resume and Start over when it was
 * left part way. A show lists its seasons and episodes, each marked watched or with how far it got.
 */
export function VodDetails(p: {
  item: Movie | Show;
  kind: "movie" | "series";
  source: VodSource;
  progressOf: (id: string) => Progress | undefined;
  onPlayMovie: (m: Movie, startMs: number) => void;
  onPlayEpisode: (show: Show, episodes: Episode[], e: Episode, startMs: number) => void;
  onClose: () => void;
}) {
  const { compact } = useLayout();
  const [reload, setReload] = useState(0);
  const [episodes, setEpisodes] = useState<Episode[] | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const [season, setSeason] = useState<number | null>(null);
  useEffect(() => {
    if (p.kind !== "series") return;
    setEpisodes(null); setFailed(null);
    p.source.episodes(p.item as Show).then(
      (list) => { setEpisodes(list); setSeason(seasonsOf(list)[0] ?? null); },
      (e: unknown) => { setEpisodes([]); setFailed(String(e instanceof Error ? e.message : e)); },
    );
  }, [p.item.id, reload]);
  const root = useReturnFocus();
  useEffect(() => { if (!compact) focusFirst(document, "vd-play"); else focusFirst(document, "vd-back"); }, [p.item.id, episodes === null]);

  const seasons = useMemo(() => (episodes ? seasonsOf(episodes) : []), [episodes]);
  const inSeason = useMemo(() => (episodes ?? []).filter((e) => e.season === season), [episodes, season]);
  // Where Play goes in a show: the first episode not watched to the end (Android's watching order).
  const nextUp = useMemo(() => (episodes ?? []).find((e) => { const g = p.progressOf(e.id); return !g || !isWatched(g.positionMs, g.durationMs); }) ?? episodes?.[0], [episodes]);

  const movie = p.kind === "movie" ? (p.item as Movie) : null;
  const left = movie ? p.progressOf(movie.id) : nextUp ? p.progressOf(nextUp.id) : undefined;
  const resumable = left && canResume(left.positionMs, left.durationMs) ? left : undefined;
  const play = (fromMs: number) => {
    if (movie) p.onPlayMovie(movie, fromMs);
    else if (nextUp && episodes) p.onPlayEpisode(p.item as Show, episodes, nextUp, fromMs);
  };
  const meta = [p.item.year, p.item.rating ? t("vodRating", { r: p.item.rating.toFixed(1) }) : null].filter(Boolean).join(" · ");

  if (compact) {
    const actions = movie || nextUp ? (
      <div class="vdc-actions">
        {resumable ? (
          <>
            <button type="button" class="vdc-btn primary" data-focus="vd-play" onClick={() => play(resumable.positionMs)}>
              <Icon name="play" size={24} /><span>{movie ? t("vodResume") : t("vodResumeEpisode", { name: episodeLabel(nextUp as Episode) })} · {clockOf(resumable.positionMs)}</span>
            </button>
            <button type="button" class="vdc-btn" data-focus="vd-start" onClick={() => play(0)}><Icon name="rewind" size={24} /><span>{t("vodStartOver")}</span></button>
          </>
        ) : (
          <button type="button" class="vdc-btn primary" data-focus="vd-play" onClick={() => play(0)}>
            <Icon name="play" size={24} /><span>{movie ? t("vodPlay") : t("vodPlayEpisode", { name: episodeLabel(nextUp as Episode) })}</span>
          </button>
        )}
      </div>
    ) : null;
    return (
      <div class="vdc" data-modal ref={root} role="dialog" aria-label={p.item.name}>
        <div class="vdc-bar">
          <button type="button" class="vdc-back" data-focus="vd-back" aria-label={t("wzBack")} onClick={p.onClose}><Icon name="back" size={26} /></button>
          <div class="vdc-bar-t">{p.item.name}</div>
        </div>
        <div class="vdc-scroll">
          <div class="vdc-head">
            <span class="vdc-poster"><span class="vc-img"><Poster src={p.item.poster} name={p.item.name} /></span></span>
            <div class="vdc-info">
              <div class="vdc-title">{p.item.name}</div>
              {meta ? <div class="vdc-meta">{meta}</div> : null}
            </div>
          </div>
          {actions}
          {p.item.plot ? <div class="vdc-plot">{p.item.plot}</div> : null}
          {p.kind === "series" ? (
            episodes === null ? (
              <div class="vdc-wait" role="status">{Array.from({ length: 5 }, (_, k) => <div class="vdc-sk" key={k} style={{ opacity: 1 - k * 0.15, animationDelay: `${k * 90}ms` }} />)}</div>
            ) : failed ? (
              <div class="vdc-state">
                <div class="vdc-state-t">{t("vodEpisodesFailed", { error: failed })}</div>
                <button type="button" class="vdc-btn" data-focus="vd-retry" onClick={() => setReload((n) => n + 1)}><Icon name="refresh" size={24} /><span>{t("guideRefresh")}</span></button>
              </div>
            ) : episodes.length === 0 ? <div class="vdc-state"><div class="vdc-state-t">{t("vodNoEpisodes")}</div></div>
            : (
              <>
                {seasons.length > 1 ? (
                  <div class="vdc-seasons" role="tablist">
                    {seasons.map((n) => (
                      <button type="button" class="vdc-chip" key={n} data-focus={`vd-season-${n}`} role="tab" aria-selected={season === n} aria-pressed={season === n} onClick={() => setSeason(n)}>{seasonName(n)}</button>
                    ))}
                  </div>
                ) : null}
                <div class="vdc-eps">
                  {inSeason.map((e) => {
                    const g = p.progressOf(e.id);
                    const done = g ? isWatched(g.positionMs, g.durationMs) : false;
                    return (
                      <button type="button" class="vdc-ep" key={e.id} data-focus={`vd-ep-${e.id}`}
                        onClick={() => p.onPlayEpisode(p.item as Show, episodes, e, g && canResume(g.positionMs, g.durationMs) ? g.positionMs : 0)}>
                        <span class="vdc-ep-n">{e.episode}</span>
                        <span class="vdc-ep-t">{e.title || episodeLabel(e)}</span>
                        {done ? <span class="vdc-ep-d"><Icon name="check" size={22} /></span>
                          : g && g.durationMs > 0 ? <span class="vd-ep-bar"><span style={{ width: `${Math.round((g.positionMs / g.durationMs) * 100)}%` }} /></span> : null}
                      </button>
                    );
                  })}
                </div>
              </>
            )
          ) : null}
        </div>
      </div>
    );
  }

  return (
    <div class="scrim" data-modal ref={root} onClick={p.onClose}>
      <div class="dialog vod-details" role="dialog" aria-label={p.item.name} onClick={(e) => e.stopPropagation()}>
        <div class="vd-poster"><Poster src={p.item.poster} name={p.item.name} /></div>
        <div class="vd-body">
          <div class="vd-title">{p.item.name}</div>
          {meta ? <div class="vd-meta">{meta}</div> : null}
          {p.item.plot ? <div class="vd-plot">{p.item.plot}</div> : null}
          {movie || nextUp ? (
            <div class="vd-actions">
              {resumable ? (
                <>
                  <button class="btn" data-focus="vd-play" onClick={() => play(resumable.positionMs)}>
                    {movie ? t("vodResume") : t("vodResumeEpisode", { name: episodeLabel(nextUp as Episode) })} · {clockOf(resumable.positionMs)}
                  </button>
                  <button class="btn" data-focus="vd-start" onClick={() => play(0)}>{t("vodStartOver")}</button>
                </>
              ) : (
                <button class="btn" data-focus="vd-play" onClick={() => play(0)}>
                  {movie ? t("vodPlay") : t("vodPlayEpisode", { name: episodeLabel(nextUp as Episode) })}
                </button>
              )}
            </div>
          ) : null}
          {p.kind === "series" ? (
            episodes === null ? <div class="vd-loading" role="status"><span class="vd-loading-spin"><Ticks /></span>{t("playlistLoading")}</div>
            : failed ? <div class="status error vd-note">{t("vodEpisodesFailed", { error: failed })}</div>
            : episodes.length === 0 ? <div class="vd-note">{t("vodNoEpisodes")}</div>
            : (
              <>
                <div class="filters vd-seasons">
                  {seasons.map((s) => (
                    <button class="filter" key={s} data-focus={`vd-season-${s}`} aria-pressed={season === s} onClick={() => setSeason(s)}>{seasonName(s)}</button>
                  ))}
                </div>
                <div class="vd-episodes">
                  {inSeason.map((e) => {
                    const g = p.progressOf(e.id);
                    const done = g ? isWatched(g.positionMs, g.durationMs) : false;
                    return (
                      <button class="row vd-episode" key={e.id} data-focus={`vd-ep-${e.id}`}
                        onClick={() => p.onPlayEpisode(p.item as Show, episodes, e, g && canResume(g.positionMs, g.durationMs) ? g.positionMs : 0)}>
                        <span class="grow">{episodeLabel(e)}{e.title ? `  ${e.title}` : ""}</span>
                        {done ? <span class="sub">{t("vodWatched")}</span>
                          : g && g.durationMs > 0 ? <span class="vd-ep-bar"><span style={{ width: `${Math.round((g.positionMs / g.durationMs) * 100)}%` }} /></span> : null}
                      </button>
                    );
                  })}
                </div>
              </>
            )
          ) : null}
        </div>
      </div>
    </div>
  );
}
