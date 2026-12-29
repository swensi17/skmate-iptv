import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { focusFirst, Icon, Menu, MenuItem, useLayout, useOwnBack } from "@skmate/ui";
import { t } from "../i18n";
import { countryName } from "../state/filmFacts";
import { choices, isPicked, kindOf, kinoFilms, NO_PICK, picked, rowsOf, stillOf, type KinoItem, type KinoOrder, type KinoPick, type KinoRow } from "../state/kino";
import type { Progress } from "../state/progress";
import { LoadingState } from "./Spinner";
import { SearchEntry } from "./EntryRow";
import { Poster } from "./VodView";
import { W } from "./kinoWords";
import "./kino.css";

const LOOK = { poster: "kn-v", wide: "kn-w", top: "kn-t" } as const;
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
type Asked = "type" | "genre" | "decade" | "country" | "order";
/** Where the hall was left: a film opened from it returns there. */
const stood: { pick: KinoPick; focus: string | null; top: number; left: Record<string, number> } = { pick: NO_PICK, focus: null, top: 0, left: {} };

function Card(p: { it: KinoItem; id: string; look: KinoRow["look"]; place?: number; onOpen: (it: KinoItem) => void }) {
  const f = p.it.kino;
  return (
    <button class={`kn-card ${LOOK[p.look]}`} data-focus={p.id} onClick={() => p.onOpen(p.it)}>
      {p.look === "top" ? <span class="kn-place" aria-hidden="true">{p.place}</span> : null}
      <span class="kn-pic">
        <Poster src={p.look === "wide" ? stillOf(p.it) : p.it.poster} name={p.it.name} />
        {f.r ? <span class="kn-rate">{f.r.toFixed(1)}</span> : null}
      </span>
      <span class="kn-name">{p.it.name}</span>
      <span class="kn-sub">{f.y}{f.g[0] ? `, ${f.g[0]}` : ""}</span>
    </button>
  );
}

/** One row: its cards are made once it is near the window, and go with it. */
function Row(p: { row: KinoRow; near: boolean; onOpen: (it: KinoItem) => void }) {
  const box = useRef<HTMLDivElement>(null), strip = useRef<HTMLDivElement>(null);
  const [near, setNear] = useState(p.near);
  const [ends, setEnds] = useState({ left: false, right: false });
  useEffect(() => {
    const el = box.current;
    if (!el || near) return;
    const seen = new IntersectionObserver((e) => { if (e.some((x) => x.isIntersecting)) setNear(true); }, { root: el.closest(".kn-page"), rootMargin: "700px 0px" });
    seen.observe(el);
    return () => seen.disconnect();
  }, [near]);
  const look = () => {
    const el = strip.current;
    if (!el) return;
    stood.left[p.row.id] = el.scrollLeft;
    const left = el.scrollLeft > 4, right = el.scrollLeft + el.clientWidth < el.scrollWidth - 4;
    setEnds((e) => (e.left === left && e.right === right ? e : { left, right }));
  };
  useLayoutEffect(() => { if (strip.current) strip.current.scrollLeft = stood.left[p.row.id] ?? 0; look(); }, [near]);
  const turn = (by: number) => strip.current?.scrollBy({ left: by * strip.current.clientWidth * 0.9, behavior: "smooth" });
  return (
    <section class={`kn-row ${LOOK[p.row.look]}`} ref={box}>
      <h3>{p.row.name}</h3>
      <div class="kn-strip" ref={strip} onScroll={look} onFocusIn={(e) => {
        const el = strip.current, on = (e.target as HTMLElement).closest<HTMLElement>(".kn-card");
        if (!el || !on) return;
        const l = on.offsetLeft - 80, r = on.offsetLeft + on.offsetWidth + 80;
        if (l < el.scrollLeft) el.scrollLeft = l; else if (r > el.scrollLeft + el.clientWidth) el.scrollLeft = r - el.clientWidth;
      }}>
        {near ? p.row.items.map((it, i) => <Card key={it.id} it={it} id={`kn-${p.row.id}-${it.id}`} look={p.row.look} place={i + 1} onOpen={p.onOpen} />) : null}
      </div>
      {ends.left ? <button type="button" class="kn-turn left" tabIndex={-1} aria-label={p.row.name} onClick={() => turn(-1)}><Icon name="chevron" size={28} /></button> : null}
      {ends.right ? <button type="button" class="kn-turn right" tabIndex={-1} aria-label={p.row.name} onClick={() => turn(1)}><Icon name="chevron" size={28} /></button> : null}
    </section>
  );
}

function Choice(p: { title: string; options: Array<{ v: string | number | null; name: string }>; now: string | number | null; onPick: (v: string | number | null) => void; onClose: () => void }) {
  const box = useRef<HTMLDivElement>(null);
  useOwnBack(box, p.onClose);
  useEffect(() => { setTimeout(() => focusFirst(document, `kn-opt-${p.now ?? "any"}`), 0); }, []);
  return (
    <div ref={box}>
      <Menu title={p.title} width={460} onClose={p.onClose}>
        {p.options.map((o) => <MenuItem key={String(o.v)} id={`kn-opt-${o.v ?? "any"}`} text={o.name} checked={o.v === p.now} onClick={() => p.onPick(o.v)} />)}
      </Menu>
    </div>
  );
}

const PAGE = 48;
/** The film hall: the ten, rows by genre, and the filters that turn the page into one grid. */
export function KinoView(p: { continued: readonly Progress[]; onOpen: (it: KinoItem, kind: "movie" | "series") => void; onContinue: (r: Progress) => void }) {
  const [films, setFilms] = useState<KinoItem[] | null>(null);
  const [failed, setFailed] = useState(false);
  const [pick, setPickState] = useState<KinoPick>(stood.pick);
  const [asked, setAsked] = useState<Asked | null>(null);
  const [query, setQuery] = useState("");
  const [most, setMost] = useState(PAGE);
  const root = useRef<HTMLDivElement>(null);
  const compact = useLayout().layout === "compact";
  const load = () => { setFailed(false); kinoFilms().then(setFilms, () => setFailed(true)); };
  useEffect(load, []);
  const set = (x: Partial<KinoPick>) => { stood.pick = { ...pick, ...x }; setPickState(stood.pick); setMost(PAGE); if (root.current) root.current.scrollTop = 0; };
  const rows = useMemo(() => (films ? rowsOf(films, W) : []), [films]);
  const q = query.trim().toLowerCase().replace(/ё/g, "е");
  const grid = useMemo(() => (films && (isPicked(pick) || q) ? picked(films, pick).filter((it) => !q || it.name.toLowerCase().replace(/ё/g, "е").indexOf(q) >= 0) : null), [films, pick, q]);
  const lang = document.documentElement.lang || "ru";
  const country = (code: string) => (code === "SU" ? "СССР" : countryName({ code, name: code }, lang));
  const open = (it: KinoItem) => { stood.focus = (document.activeElement as HTMLElement | null)?.dataset?.focus ?? null; stood.top = root.current?.scrollTop ?? 0; p.onOpen(it, kindOf(it)); };
  useLayoutEffect(() => {
    if (!films) return;
    if (root.current) root.current.scrollTop = stood.top;
    if (stood.focus) { const id = stood.focus; stood.focus = null; setTimeout(() => focusFirst(root.current ?? document, id), 60); }
  }, [films]);
  const options = (a: Asked): Array<{ v: string | number | null; name: string }> => {
    const all = films ?? [], any = { v: null, name: W.any as string };
    if (a === "type") return (["all", "movies", "series", "toons"] as const).map((v) => ({ v, name: W[v] as string }));
    if (a === "order") return (["known", "new", "old", "best", "az"] as const).map((v) => ({ v, name: W[v] as string }));
    if (a === "genre") return [any, ...choices(all, (it) => it.kino.g, 5).filter((g) => g !== "мультфильм").map((v) => ({ v, name: cap(v) }))];
    if (a === "decade") return [any, ...choices(all, (it) => [Math.floor(it.kino.y / 10) * 10], 1).sort((x, y) => y - x).map((v) => ({ v, name: v >= 2000 ? `${v}-е` : `${v}-е` }))];
    return [any, ...choices(all, (it) => it.kino.c).map((v) => ({ v, name: country(v) }))];
  };
  const chip = (a: Asked) => {
    const v = pick[a], on = a === "type" ? v !== "all" : a === "order" ? v !== "known" : v !== null;
    const name = a === "type" || a === "order" ? W[v as string] : v === null ? W[a] : a === "country" ? country(v as string) : a === "decade" ? `${v}-е` : cap(v as string);
    return <button key={a} class={`st-focusable kn-chip${on ? " on" : ""}`} data-focus={`kn-f-${a}`} onClick={() => setAsked(a)}><span>{name}</span><Icon name="chevron" size={18} /></button>;
  };
  const shut = () => { const a = asked; setAsked(null); setTimeout(() => focusFirst(document, `kn-f-${a}`), 0); };
  /** On a TV and a computer it stays in its place, and the clock beside it; on a phone it goes up with the page. */
  const head = (
    <>
      <h2>{W.title}</h2>
      <div class="kn-tools">
        <SearchEntry id="kn-search" value={query} entryTitle={W.title as string} entryHint={t("searchTitlesHint")} results=".kino .kn-grid" onDone={setQuery} />
        <div class="kn-chips">
          {(["type", "genre", "decade", "country", "order"] as const).map(chip)}
          {isPicked(pick) ? <button class="st-focusable kn-chip clear" data-focus="kn-f-clear" onClick={() => { set(NO_PICK); setTimeout(() => focusFirst(document, "kn-f-type"), 0); }}><Icon name="close" size={18} /><span>{W.reset}</span></button> : null}
        </div>
      </div>
    </>
  );
  return (
    <div class="screen kino">
      {compact ? null : head}
    <div class="kn-page" ref={root} onScroll={() => { const el = root.current; if (el && grid && el.scrollTop + el.clientHeight * 2 > el.scrollHeight && most < grid.length) setMost(most + PAGE); }}>
      {compact ? head : null}
      {failed ? <div class="kn-note"><p>{W.offline}</p><button class="st-focusable kn-chip" data-focus="kn-again" onClick={load}><span>{t("playerRetry")}</span></button></div>
        : !films ? <LoadingState class="vod-state" title={t("playlistLoading")} />
        : grid ? (grid.length === 0 ? <div class="kn-note"><p>{W.none}</p></div>
          : <div class="kn-grid">{grid.slice(0, most).map((it) => <Card key={it.id} it={it} id={`kn-g-${it.id}`} look="poster" onOpen={open} />)}</div>)
        : (
          <>
            {p.continued.length > 0 ? (
              <section class="kn-row kn-w">
                <h3>{t("vodContinue")}</h3>
                <div class="kn-strip">
                  {p.continued.map((r) => (
                    <button class="kn-card kn-w" key={r.itemId} data-focus={`kn-cont-${r.itemId}`} onClick={() => p.onContinue(r)}>
                      <span class="kn-pic"><Poster src={stillOf(r.item as KinoItem) ?? r.poster} name={r.name} /><span class="kn-bar"><i style={{ width: `${Math.round((r.positionMs / r.durationMs) * 100)}%` }} /></span></span>
                      <span class="kn-name">{r.name}</span>
                    </button>
                  ))}
                </div>
              </section>
            ) : null}
            {rows.map((r, i) => <Row key={r.id} row={r} near={i < 2 || !!stood.focus && stood.focus.indexOf(`kn-${r.id}-`) === 0} onOpen={open} />)}
          </>
        )}
    </div>
      {asked ? <Choice title={W[asked === "type" ? "title" : asked] as string} options={options(asked)} now={pick[asked]} onClose={shut} onPick={(v) => { set({ [asked]: v } as Partial<KinoPick>); shut(); }} /> : null}
    </div>
  );
}
export type { KinoOrder };
