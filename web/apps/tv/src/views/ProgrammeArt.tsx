import type { ComponentChildren } from "preact";
import { t } from "../i18n";
import { useEffect, useRef, useState } from "preact/hooks";
import { largePosterUrl, type ProgrammeArt } from "../state/tmdb";

/*
 * A programme's TMDB poster (Android ProgrammeArtView.kt): small in the lists and the info, fading in as it loads
 * (2.5.4), and over the whole screen from OK on it in the channel panel.
 */

/** "2008 · What it is about": the year and the description, as the info and the panel show them. */
export function aboutText(a: ProgrammeArt): string {
  return [a.year != null ? String(a.year) : null, a.overview].filter((x): x is string => !!x).join(" · ");
}

/** Posters already drawn in this run: shown at once, without the fade (2.5.4). */
const drawn = new Set<string>();

/**
 * The poster, [width] wide at the poster's own 2:3, softly rounded on a faint plate. It fades in when it arrives;
 * one already drawn in this run is there at once.
 */
export function ProgrammePoster({ url, width, class: cls }: { url: string; width: number; class?: string }) {
  const [loaded, setLoaded] = useState<string | null>(() => (drawn.has(url) ? url : null));
  return (
    <span class={`pa-poster${cls ? ` ${cls}` : ""}`} style={{ width: `${width}px`, height: `${Math.round(width * 1.5)}px` }}>
      <img
        key={url} src={url} alt="" decoding="async" class={loaded === url ? "in" : undefined}
        onLoad={() => { if (drawn.size > 300) drawn.clear(); drawn.add(url); setLoaded(url); }}
      />
    </span>
  );
}

/**
 * The poster over the whole screen, centred and 86 % of the screen high: the small one already shown appears at once
 * and the large one draws over it when it arrives, so opening never waits. A short fade and grow (transform and
 * opacity only). OK or Back closes it; the owner routes those keys (nothing behind it moves while it is open).
 */
export function PosterViewer({ art, closing }: { art: ProgrammeArt; closing?: boolean }) {
  const [big, setBig] = useState(false);
  useEffect(() => { setBig(false); }, [art.posterUrl]);
  return (
    <div class={`pa-viewer${closing ? " out" : ""}`} data-modal role="dialog" aria-label={art.title}>
      <div class="pa-viewer-frame">
        <img src={art.posterUrl} alt="" decoding="async" />
        <img src={largePosterUrl(art)} alt={art.title} decoding="async" class={big ? "in" : undefined} onLoad={() => setBig(true)} />
      </div>
    </div>
  );
}

export interface Rating { name: string; value: number }

/** "Кинопоиск: [5.7/10]", "КиноПоиск [7.9]", "IMDb: 7.8", "IMDb [7.2]" as the guides write them. */
const RATING = /(Кинопоиск|КиноПоиск|IMDb)\s*:?\s*\[?\s*(\d{1,2}(?:[.,]\d{1,2})?)\s*(?:\/\s*10)?\s*\]?/gi;

/** A guide's description without its ratings, and the ratings themselves (shown apart, coloured by value). */
export function splitRatings(text: string): { rest: string; ratings: Rating[] } {
  const ratings: Rating[] = [];
  const rest = text.replace(RATING, (_m, name: string, v: string) => {
    const value = Number(v.replace(",", "."));
    if (value > 0 && value <= 10 && !ratings.some((r) => r.name.toLowerCase() === name.toLowerCase())) {
      ratings.push({ name: /imdb/i.test(name) ? "IMDb" : "Кинопоиск", value });
    }
    return "\u0000";
  })
    // Only where a rating stood: the comma or space it leaves, never the text around elsewhere.
    .replace(/\s*\u0000[\s,;]*/g, (m, at: number, all: string) => (at + m.length >= all.length ? "" : " "))
    .replace(/\s{2,}/g, " ").trim();
  return { rest, ratings };
}

/** Green from 7, yellow from 5, red below (as rating sites colour them). */
export function ratingTone(v: number): "good" | "mid" | "bad" { return v >= 7 ? "good" : v >= 5 ? "mid" : "bad"; }

/** "Оценки: Кинопоиск 5,7 · IMDb 6,1", each value coloured; nothing when there are none. */
export function Ratings({ list }: { list: readonly Rating[] }) {
  if (list.length === 0) return null;
  const num = (v: number) => (Math.round(v * 10) / 10).toString().replace(".", ",");
  return (
    <div class="ratings">
      <b>{t("ratingsLabel")}:</b>
      {list.map((r) => <span key={r.name} class="rating">{r.name} <span class={`rv ${ratingTone(r.value)}`}>{num(r.value)}</span></span>)}
    </div>
  );
}

/** A credit of a description: its label as shown and what follows it. */
export interface Credit { label: string; text: string }

/** "Реж.: X. В ролях: A, B" as the guides write them; short ones (genre, country, year) end at the sentence. */
const CREDIT = /(^|[\s.,;])(Реж\.|Режисс[её]р[ыа]?|Продюсер[ыа]?|Сценари[йи]|В ролях|Композитор|Оператор|Ведущи[йе]|Жанр|Страна|Год)\s*:\s*/g;
const CREDIT_NAME: Record<string, string> = {
  "реж.": "Режиссёр", "режиссер": "Режиссёр", "режиссёр": "Режиссёр", "режиссеры": "Режиссёры", "режиссёры": "Режиссёры",
  "продюсер": "Продюсер", "продюсеры": "Продюсеры", "продюсера": "Продюсер", "сценарий": "Сценарий", "сценарии": "Сценарий",
  "в ролях": "В ролях", "композитор": "Композитор", "оператор": "Оператор", "ведущий": "Ведущий", "ведущие": "Ведущие",
  "жанр": "Жанр", "страна": "Страна", "год": "Год",
};
const SHORT = new Set(["Жанр", "Страна", "Год"]);
const CREDIT_ORDER = ["Жанр", "Страна", "Год", "Режиссёр", "Режиссёры", "Продюсер", "Продюсеры", "Сценарий", "В ролях", "Композитор", "Оператор", "Ведущий", "Ведущие"];

/** A description split into its story and its credits (each a stop of the programme card, Android 2.7.2). */
export function splitCredits(text: string): { story: string; credits: Credit[] } {
  const marks: Array<{ at: number; from: number; label: string }> = [];
  CREDIT.lastIndex = 0;
  for (let m = CREDIT.exec(text); m; m = CREDIT.exec(text)) {
    const at = m.index + (m[1] as string).length;
    marks.push({ at, from: m.index + m[0].length, label: CREDIT_NAME[(m[2] as string).toLowerCase()] ?? (m[2] as string) });
  }
  if (marks.length === 0) return { story: text.trim(), credits: [] };
  const credits: Credit[] = [];
  let story = text.slice(0, marks[0]!.at);
  marks.forEach((mk, i) => {
    const end = i + 1 < marks.length ? marks[i + 1]!.at : text.length;
    let body = text.slice(mk.from, end);
    if (SHORT.has(mk.label)) {
      // "Жанр: триллер. Страна: Россия. Отец с сыном…": the short credit ends at its sentence, the story goes on.
      const dot = body.search(/\.\s/);
      if (dot >= 0) { story += " " + body.slice(dot + 1); body = body.slice(0, dot); }
    }
    body = body.trim().replace(/[\s.,;]+$/, "");
    if (body) credits.push({ label: mk.label, text: body });
  });
  credits.sort((a, b) => CREDIT_ORDER.indexOf(a.label) - CREDIT_ORDER.indexOf(b.label));
  return { story: story.replace(/\s{2,}/g, " ").trim(), credits };
}

/** Moves a text longer than its box by a part of the box, before the arrow leaves it; false when its end is in sight. */
function scrollLong(el: HTMLElement, down: boolean): boolean {
  const box = el.closest<HTMLElement>(".tp-under, .hp-pane");
  if (!box) return false;
  const a = el.getBoundingClientRect(), b = box.getBoundingClientRect(), k = box.offsetHeight ? b.height / box.offsetHeight : 1;
  const rest = (down ? a.bottom - b.bottom : b.top - a.top) / k;
  if (rest < 4) return false;
  const was = box.scrollTop;
  box.scrollTop += (down ? 1 : -1) * Math.min(rest + 8, box.clientHeight * 0.6);
  return box.scrollTop !== was;
}

/**
 * The programme card's details, one for the channels screen and the player (Android 2.7.2): the story with the poster
 * beside it, one stop; then the ratings and each credit, a stop each with a soft plate. ◀ leaves to the programme,
 * OK on the first stop opens the poster. The focused stop scrolls into view.
 */
export function ProgDetails(p: { text: string; posterUrl?: string | null; prefix: string; onLeave?: () => void; onPoster?: () => void; width?: number }) {
  const { rest, ratings } = splitRatings(p.text);
  const { story, credits } = splitCredits(rest);
  // Another programme in the card over the player: its text is read from the start.
  const root = useRef<HTMLDivElement>(null);
  useEffect(() => { const box = root.current?.closest<HTMLElement>(".tp-under"); if (box && box.scrollTop > 0) box.scrollTop = 0; }, [p.text]);
  const onKey = (first: boolean) => (e: KeyboardEvent) => {
    const down = e.key === "ArrowDown" || e.keyCode === 40;
    if ((down || e.key === "ArrowUp" || e.keyCode === 38) && scrollLong(e.currentTarget as HTMLElement, down)) { e.preventDefault(); e.stopPropagation(); return; }
    if (e.key === "ArrowLeft" || e.keyCode === 37) { e.preventDefault(); e.stopPropagation(); p.onLeave?.(); return; }
    if (first && (e.key === "Enter" || e.keyCode === 13) && p.onPoster) { e.preventDefault(); e.stopPropagation(); p.onPoster(); }
  };
  const reveal = (e: FocusEvent) => { (e.currentTarget as HTMLElement).scrollIntoView?.({ block: "nearest" }); };
  const lang = (typeof document !== "undefined" && document.documentElement.lang) || "ru";
  let n = 0;
  const stop = (body: ComponentChildren, cls: string) => {
    const i = n++;
    return (
      <button key={i} type="button" tabIndex={-1} class={`st-focusable card-stop ${cls}`} data-focus={`${p.prefix}-${i}`}
        onKeyDown={onKey(i === 0) as unknown as (e: Event) => void} onFocus={reveal as unknown as (e: Event) => void}>{body}</button>
    );
  };
  return (
    <div class="card-stops" lang={lang} ref={root}>
      {story || p.posterUrl ? stop(
        <div class="around">
          {p.posterUrl ? <div class="around-poster" style={{ width: `${p.width ?? 120}px` }}><ProgrammePoster url={p.posterUrl} width={p.width ?? 120} /></div> : null}
          {story}
        </div>, "card-story") : null}
      {ratings.length > 0 ? stop(<Ratings list={ratings} />, "card-line") : null}
      {credits.map((c) => stop(<div class="credit"><b>{c.label}:</b> {c.text}</div>, "card-line"))}
    </div>
  );
}
