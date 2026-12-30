import type { RefObject } from "preact";
import { useEffect, useState } from "preact/hooks";
import type { Movie, Show } from "@skmate/core";
import { t } from "../i18n";
import { desktop } from "../state/desktop";
import { logoUrl, lookupFacts, stillUrl, type FactsSettings, type FilmFacts } from "../state/filmFacts";
import { loadPicture } from "../state/tmdbVia";
import "./film.css";

/** A logo that is not here by then: the name in letters. */
const LOGO_MS = 900;

/** The drawn name of [item] and its still for the wait before the film; [ready]: it is known what to show. */
export function useFilmLogo(item: Movie | Show | null | undefined, kind: "movie" | "series" | undefined, s: FactsSettings): { logo: string | null; still: string | null; ready: boolean } {
  const [got, setGot] = useState<{ logo: string | null; still: string | null; ready: boolean }>({ logo: null, still: null, ready: !item });
  useEffect(() => {
    if (!item) return;
    let live = true;
    const late = setTimeout(() => { live = false; setGot((g) => ({ ...g, ready: true })); }, LOGO_MS);
    const tell = (x: Partial<typeof got>) => { if (live) setGot((g) => ({ ...g, ...x })); };
    void lookupFacts(item, kind === "movie" || (item as { film?: boolean }).film ? "movie" : "tv", s).then((f: FilmFacts | null | undefined) => {
      if (f?.backdrop) void loadPicture(stillUrl(f.backdrop, false)).then((still) => tell({ still }));
      if (!f?.logo) { tell({ ready: true }); return; }
      void loadPicture(logoUrl(f.logo)).then((logo) => tell({ logo, ready: true }));
    });
    return () => { live = false; clearTimeout(late); };
  }, [item?.id]);
  return got;
}

/** Seconds of film in hand that count as a full opening. */
const ENOUGH_S = 4;

/** How far the opening of [video] has come, 0 to 1, by what the player itself says; null on a computer, whose player says nothing of it. */
export function useCome(video: RefObject<HTMLVideoElement>): number | null {
  const [come, setCome] = useState(.06);
  useEffect(() => {
    const el = video.current;
    if (!el || desktop()) return;
    const to = (x: number) => setCome((c) => Math.max(c, x));
    const steps: Record<string, (e: Event) => void> = {
      loadstart: () => to(.15), durationchange: () => to(.35), loadedmetadata: () => to(.5), loadeddata: () => to(.7), canplay: () => to(.94),
      progress: () => { try { const b = el.buffered; if (b.length > 0) to(.5 + Math.min(1, Math.max(0, b.end(b.length - 1) - Math.max(el.currentTime, b.start(b.length - 1))) / ENOUGH_S) * .4); } catch { /* nothing in hand yet */ } },
      // Samsung's own player tells the percent (avplay.ts).
      "skmate-come": (e) => to(.1 + Math.min(100, Number((e as CustomEvent).detail) || 0) * .0085),
    };
    const all = Object.keys(steps);
    all.forEach((n) => el.addEventListener(n, steps[n] as (e: Event) => void));
    return () => all.forEach((n) => el.removeEventListener(n, steps[n] as (e: Event) => void));
  }, []);
  return desktop() ? null : come;
}

/** The name fills up and leaves once the film is there. */
const OUT_MS = 420;

/**
 * The wait before a film: its own drawn name, pale, filling with light from the left as far as the opening has come
 * ([done]; null: not told, it fills by the clock). A film without one has its name in letters.
 */
export function FilmWait(p: { name: string; logo: string | null; still: string | null; ready: boolean; subtitle?: string | null | undefined; done: number | null; over: boolean }) {
  const [gone, setGone] = useState(p.over);
  useEffect(() => { if (!p.over) { setGone(false); return; } const id = setTimeout(() => setGone(true), OUT_MS); return () => clearTimeout(id); }, [p.over]);
  if (gone) return null;
  const left = p.over ? 0 : p.done === null ? null : Math.round((1 - Math.min(1, p.done)) * 100);
  const at = (sign: string) => (left === null ? undefined : { transform: `translateX(${sign}${left}%)` });
  const mark = p.logo ? <img src={p.logo} alt="" /> : <b>{p.name}</b>;
  return (
    <div class={`fw${p.over ? " out" : ""}${left === null ? " clock" : ""}`} role="status" aria-label={`${t("playerLoading")}: ${p.name}`}>
      {p.still ? <img class="fw-still" src={p.still} alt="" /> : null}
      {p.ready ? (
        <div class="fw-in">
          <div class="fw-mark" aria-hidden="true">
            <div class="fw-pale">{mark}</div>
            <div class="fw-cut" style={at("-")}><div class="fw-full" style={at("")}>{mark}</div></div>
          </div>
          {p.subtitle ? <span class="fw-sub">{p.subtitle}</span> : null}
        </div>
      ) : null}
    </div>
  );
}
