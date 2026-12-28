import { useEffect, useMemo, useState } from "preact/hooks";
import { canResume, isWatched, seasonsOf, type Episode, type Movie, type Show } from "@skmate/core";
import { focusFirst, Icon, useLayout, useReturnFocus } from "@skmate/ui";
import { t } from "../i18n";
import type { VodSource } from "../state/library";
import type { Progress } from "../state/progress";
import { clockOf } from "./VodPlayer";
import { Poster } from "./VodView";
import { Ticks } from "./Spinner";
import { episodeLabel } from "./episodeLabel";
import "./screens.css";

const seasonName = (s: number): string => (s === 0 ? t("vodSpecials") : t("vodSeason", { n: s }));

/** The first episode not watched to the end; all of them watched: the first one. */
export function upNext(list: readonly Episode[], progressOf: (id: string) => Pick<Progress, "positionMs" | "durationMs"> | undefined): Episode | undefined {
  return list.find((e) => { const g = progressOf(e.id); return !g || !isWatched(g.positionMs, g.durationMs); }) ?? list[0];
}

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
  const [episodes, setEpisodes] = useState<Episode[] | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const [season, setSeason] = useState<number | null>(null);
  const [round, setRound] = useState(0);
  useEffect(() => {
    if (p.kind !== "series") return;
    let live = true;
    setEpisodes(null); setFailed(null); setSeason(null);
    p.source.episodes(p.item as Show).then(
      (list) => { if (live) { setEpisodes(list); setSeason(upNext(list, p.progressOf)?.season ?? null); } }, // the season being watched, not the first
      (e: unknown) => { if (live) { setEpisodes([]); setFailed(String(e instanceof Error ? e.message : e)); } },
    );
    return () => { live = false; };
  }, [p.item.id, round]);
  const { compact } = useLayout();
  const root = useReturnFocus();
  useEffect(() => { focusFirst(document, "vd-play"); }, [p.item.id, episodes === null, failed]);

  const seasons = useMemo(() => (episodes ? seasonsOf(episodes) : []), [episodes]);
  const inSeason = useMemo(() => (episodes ?? []).filter((e) => e.season === season), [episodes, season]);
  // Where Play goes in a show: the first episode not watched to the end (Android's watching order).
  const nextUp = useMemo(() => upNext(episodes ?? [], p.progressOf), [episodes]);

  const movie = p.kind === "movie" ? (p.item as Movie) : null;
  const left = movie ? p.progressOf(movie.id) : nextUp ? p.progressOf(nextUp.id) : undefined;
  const resumable = left && canResume(left.positionMs, left.durationMs) ? left : undefined;
  const play = (fromMs: number) => {
    if (movie) p.onPlayMovie(movie, fromMs);
    else if (nextUp && episodes) p.onPlayEpisode(p.item as Show, episodes, nextUp, fromMs);
  };
  const meta = [p.item.year, p.item.rating ? t("vodRating", { r: p.item.rating.toFixed(1) }) : null].filter(Boolean).join(" · ");

  return (
    <div class="scrim" data-modal ref={root} onClick={p.onClose}>
      <div class="dialog vod-details" role="dialog" aria-label={p.item.name} onClick={(e) => e.stopPropagation()}>
        {compact ? <button type="button" class="vd-x" aria-label={t("sa_settings_close")} onClick={p.onClose}><Icon name="close" size={22} /></button> : null}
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
          ) : (
            // Nothing to play (yet): the card still holds the cursor, or the arrows moved the posters behind it.
            <div class="vd-actions">
              {failed ? <button class="btn" data-focus="vd-play" onClick={() => setRound((n) => n + 1)}>{t("playerRetry")}</button> : null}
              <button class="btn" data-focus={failed ? "vd-close" : "vd-play"} onClick={p.onClose}>{t("sa_settings_close")}</button>
            </div>
          )}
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
