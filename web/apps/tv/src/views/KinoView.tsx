import type { ComponentChildren } from "preact";
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { focusFirst, Icon, isBack, memoRow, Menu, MenuItem, runGate, useLayout, useOwnBack } from "@skmate/ui";
import { t } from "../i18n";
import { countryName, lookedAt } from "../state/filmFacts";
import { FAVS, choices, isClip, isKnownClip, isPicked, kindOf, kinoHall, kinoNews, lengthOf, NO_PICK, onHall, OURS, ownFilms, picked, rowsOf, shelfHere, bigStill, stillOf, tubeAll, tubeHere, tubeMore, useKinoOff, type KinoHall, type KinoItem, type KinoOrder, type KinoPick, type KinoRow, type KinoTile, type KinoTiles, type KinoTube } from "../state/kino";
import { lookTube } from "../state/rutube";
import type { VodSource } from "../state/library";
import type { Progress } from "../state/progress";
import { LoadingState } from "./Spinner";
import { isLite, weakDevice } from "../platform/look";
import { SearchEntry } from "./EntryRow";
import { RunName } from "./RunName";
import { Poster } from "./VodView";
import { createRowKeeper } from "../state/rowKeeper";
import { createIdlePictures, createPictureTurn, PictureTurnContext } from "../state/pictureTurn";
import { whenNear, whileNear } from "../state/whenNear";
import { useGatedImage } from "./gatedImage";
import { KinoGrid } from "./KinoGrid";
import { kinoKeys, MAKE } from "./kinoKeys";
import { kinoWords } from "./kinoWords";
import "./kino.css";

const LOOK = { poster: "kn-v", wide: "kn-w", top: "kn-t", big: "kn-b", studio: "kn-s", tile: "kn-c", fan: "kn-f" } as const;
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
type Asked = "from" | "cat" | "type" | "genre" | "decade" | "country" | "order";
/** Where the hall was left: a film opened from it returns there. */
const stood: { pick: KinoPick; query: string; focus: string | null; top: number; left: Record<string, number>; /** The rows that stood in the window as the library was left. */ rows: string[]; /** The tile the open studio, collection or channel was entered by. */ from: { focus: string; top: number } | null; /** The row a phone shows in the light look. */ shelf: string | null } = { pick: NO_PICK, query: "", focus: null, top: 0, left: {}, rows: [], from: null, shelf: null };

/** "52:46", "1:03:10". */
/** "2026-12" as "декабрь 2026"; of an old video only the year is known. */
function monthOf(at: string): string {
  if (at.length < 7) return at;
  try { return new Date(`${at}-15T12:00:00Z`).toLocaleDateString(document.documentElement.lang || "ru", { month: "long", year: "numeric" }).replace(/\s*г\.$/, ""); } catch { return at.slice(0, 4); }
}

function Card(p: { it: KinoItem; id: string; look: KinoRow["look"]; place?: number; onOpen: (it: KinoItem) => void }) {
  const f = p.it.kino, sub = f.at !== undefined ? monthOf(f.at) : [f.y || "", f.g[0] ?? ""].filter(Boolean).join(", ");
  const ahead = () => { if (!f.a && f.t === undefined) lookedAt(p.it, f.k === "m" ? "movie" : "tv"); };
  return (
    <button class={`kn-card ${LOOK[p.look]}${p.look !== "top" ? "" : p.place === 1 ? " one" : p.place === 10 ? " ten" : ""}`} data-focus={p.id} onClick={() => p.onOpen(p.it)} onFocus={ahead} onPointerEnter={ahead}>
      {p.look === "top" ? <span class="kn-place" data-n={p.place} aria-hidden="true">{p.place}</span> : null}
      <span class="kn-pic">
        <Poster src={f.t !== undefined ? p.it.poster : p.look === "wide" ? stillOf(p.it, "w500") : p.look === "big" ? stillOf(p.it, bigStill()) : p.it.poster} name={p.it.name} />
        {f.r ? <span class="kn-rate">{f.r.toFixed(1)}</span> : null}
        {f.t ? <span class="kn-time">{lengthOf(f.t)}</span> : null}
        {p.look === "big" ? <span class="kn-over"><RunName class="kn-name" text={p.it.name} /><span class="kn-sub">{sub}</span></span> : null}
      </span>
      {p.look === "big" ? null : <><RunName class="kn-name" text={p.it.name} /><span class="kn-sub">{sub}</span></>}
    </button>
  );
}

/** A picture of a tile, by whichever address gives it (tmdbVia.ts); nothing stands in its place meanwhile. */
function Pic(p: { src: string | undefined; class?: string; onBad?: () => void }) {
  const pic = useGatedImage(p.src, true);
  useEffect(() => { if (pic.failed) p.onBad?.(); }, [pic.failed]);
  return pic.ready && !pic.failed ? <img class={p.class} src={pic.from} alt="" decoding="async" onLoad={() => pic.finish(true)} onError={() => pic.finish(false)} /> : null;
}

/** A studio's mark, or a collection's still with its name over it. */
function Tile(p: { tile: KinoTile; id: string; look: KinoTiles["look"]; onOpen: (x: KinoTile) => void }) {
  const [bad, setBad] = useState(false), none = bad || !p.tile.pic;
  if (p.look === "fan") return (
    <button class="kn-card kn-f" data-focus={p.id} onClick={() => p.onOpen(p.tile)}>
      <span class="kn-pic">{(p.tile.fan ?? []).map((x, i) => <Pic key={i} class={`f${i}`} src={x} />)}</span>
      <RunName class="kn-name" text={p.tile.name} />
      <span class="kn-sub">{(kinoWords()[!p.tile.shows ? "count" : p.tile.shows === p.tile.n ? "countShows" : "countAll"] as string).replace("{n}", String(p.tile.n ?? 0))}</span>
    </button>
  );
  return (
    <button class={`kn-card ${LOOK[p.look]}`} data-focus={p.id} aria-label={p.tile.name} onClick={() => p.onOpen(p.tile)}>
      <span class="kn-pic">
        {none ? null : <Pic src={p.tile.pic} onBad={() => setBad(true)} />}
        {p.look === "tile" || none ? <span class="kn-over"><RunName class="kn-name" text={p.tile.name} /></span> : null}
      </span>
    </button>
  );
}

/** The cards of a row, side by side. They run to the edges of the window; a mouse turns them by a button. */
function Strip(p: { id: string; name: string; full: boolean; children: ComponentChildren }) {
  const strip = useRef<HTMLDivElement>(null);
  const [ends, setEnds] = useState({ left: false, right: false });
  const look = () => {
    const el = strip.current;
    if (!el) return;
    if (p.full) stood.left[p.id] = el.scrollLeft; // an emptied row stands at its beginning: that is not where it was left
    if (document.documentElement.getAttribute("data-input") !== "mouse") return; // the buttons are the mouse's alone
    const left = el.scrollLeft > 4, right = el.scrollLeft + el.clientWidth < el.scrollWidth - 4;
    setEnds((e) => (e.left === left && e.right === right ? e : { left, right }));
  };
  // Nothing is measured as a row is made: that laid the whole page out again for each of them.
  useLayoutEffect(() => { const at = stood.left[p.id]; if (strip.current && p.full && at) strip.current.scrollLeft = at; }, [p.full]);
  const turn = (by: number) => strip.current?.scrollBy({ left: by * strip.current.clientWidth * 0.9, behavior: "smooth" });
  return (
    <>
      <div class="kn-strip" ref={strip} onScroll={look} onMouseEnter={look} onFocusIn={(e) => {
        const el = strip.current, on = (e.target as HTMLElement).closest<HTMLElement>(".kn-card");
        if (!el || !on) return;
        const l = on.offsetLeft - 80, r = on.offsetLeft + on.offsetWidth + 80;
        if (l < el.scrollLeft) el.scrollLeft = l; else if (r > el.scrollLeft + el.clientWidth) el.scrollLeft = r - el.clientWidth;
      }}>
        {p.children}
      </div>
      {ends.left ? <button type="button" class="kn-turn left" tabIndex={-1} aria-label={p.name} onClick={() => turn(-1)}><Icon name="chevron" size={28} /></button> : null}
      {ends.right ? <button type="button" class="kn-turn right" tabIndex={-1} aria-label={p.name} onClick={() => turn(1)}><Icon name="chevron" size={28} /></button> : null}
    </>
  );
}

/** The category holds more than its row shows. */
const moreInside = (row: KinoRow): boolean => { const x = row.tube; if (!x) return false; const own = new Set((x.films ?? []).map((it) => it.id)); return x.count + own.size > row.items.filter((it) => isClip(it) || own.has(it.id)).length; };

/** A row is made so far before the window comes to it. Made once it stays, up to so many: a weak TV keeps fewer (rowKeeper.ts). */
const NEAR = 700;
export const keptOf = (weak: boolean): number => (weak ? 28 : 32);
const kept = createRowKeeper(() => keptOf(weakDevice())), idle = createIdlePictures();
/** As a row comes near it gets the cards the window shows of it; the rest once ▲ ▼ are let go. */
const SHOWN = 9;
/** A row by its name alone; [of] is null for what was not watched to the end. */
interface Shelf { id: string; name: string; of: KinoRow | KinoTiles | null }
/** The shelf chosen before, or the first one when that row is empty now. */
export const shelfOf = <T extends { id: string }>(all: readonly T[], id: string | null): T | null => all.find((x) => x.id === id) ?? all[0] ?? null;
/** One row: its cards are made once it is near the window, and go when there are too many of them; its place stays as high as it was. */
/*
 * Drawn again only when it shows something else: a film opened over the library draws the whole screen, and with up to
 * 32 rows made its page waited for some 300 cards to be gone through, both ways.
 */
const Row = memoRow(function Row(p: { row: KinoRow | KinoTiles; near: boolean; /** Of the words. */ lang: string; onOpen: (it: KinoItem) => void; onTile: (x: KinoTile) => void; onTube: (x: KinoTube) => void }) {
  const box = useRef<HTMLDivElement>(null);
  const [near, setNear] = useState(p.near);
  const [whole, setWhole] = useState(p.near);
  const high = useRef(0);
  const turn = useMemo(() => createPictureTurn(undefined, idle.asked), []);
  useEffect(() => (near && !whole ? runGate.wait(() => setWhole(true)) : undefined), [near, whole]);
  const upTo = <T,>(all: readonly T[]) => (whole ? all : all.slice(0, SHOWN));
  useEffect(() => {
    const el = box.current;
    if (!el) return;
    const page = el.closest<HTMLElement>(".kn-page");
    if (!near) {
      const make = () => { setWhole(!!stood.left[p.row.id]); setNear(true); }, stop = whenNear(el, page, NEAR, make);
      el.addEventListener(MAKE, make);
      return () => { stop(); el.removeEventListener(MAKE, make); };
    }
    const off = whileNear(el, page, NEAR, turn.set), out = page ? kept.add(el, page, () => { if (el.contains(document.activeElement) || !el.offsetHeight) return false; high.current = el.offsetHeight; setNear(false); return true; }) : undefined, gone = page ? idle.add(el, page, turn) : undefined;
    return () => { off(); out?.(); gone?.(); };
  }, [near]);
  return (
    <section class={`kn-row ${LOOK[p.row.look]}`} data-row={p.row.id} ref={box} style={near || !high.current ? undefined : { height: `${high.current}px` }}>
      <h3>{p.row.name}</h3>
      <PictureTurnContext.Provider value={turn}><Strip id={p.row.id} name={p.row.name} full={near}>
        {!near ? null : "tiles" in p.row ? upTo(p.row.tiles).map((x) => <Tile key={x.id} tile={x} id={`kn-${p.row.id}-${x.id}`} look={(p.row as KinoTiles).look} onOpen={p.onTile} />)
          : upTo(p.row.items).map((it, i) => <Card key={it.id} it={it} id={`kn-${p.row.id}-${it.id}`} look={(p.row as KinoRow).look} place={i + 1} onOpen={p.onOpen} />)}
        {near && whole && "tube" in p.row && p.row.tube && moreInside(p.row) ? (
          <button class="kn-card kn-w kn-all" data-focus={`kn-${p.row.id}-all`} onClick={() => p.onTube((p.row as KinoRow).tube as KinoTube)}>
            <span class="kn-pic">
              <span class="kn-veil"><b>{p.row.tube.count > 0 ? kinoWords().clips : kinoWords().all}</b><span>{p.row.tube.count + (p.row.tube.films?.length ?? 0)}</span></span>
            </span>
          </button>
        ) : null}
      </Strip></PictureTurnContext.Provider>
    </section>
  );
});

function Choice(p: { title: string; options: Array<{ v: string | number | null; name: string }>; now: string | number | null; onPick: (v: string | number | null) => void; onClose: () => void }) {
  const box = useRef<HTMLDivElement>(null);
  useOwnBack(box, p.onClose);
  useEffect(() => { setTimeout(() => focusFirst(document, `kn-opt-${p.now ?? "any"}`), 0); }, []);
  return (
    <div ref={box}>
      <Menu title={p.title} width={760} className="kn-choice" onClose={p.onClose}>
        {p.options.map((o) => <MenuItem key={String(o.v)} id={`kn-opt-${o.v ?? "any"}`} text={o.name} checked={o.v === p.now} onClick={() => p.onPick(o.v)} />)}
      </Menu>
    </div>
  );
}

/** An arrow against the upper line, two arrows to the middle one, an arrow against the lower line. */
const JUMP = { toTop: "M5 4h14M12 20V9M7.5 13.5 12 9l4.5 4.5", toMiddle: "M5 12h14M12 2.5v5.5M9.5 5.5 12 8l2.5-2.5M12 21.5V16M9.5 18.5 12 16l2.5 2.5", toEnd: "M5 20h14M12 4v11M7.5 10.5 12 15l4.5-4.5" } as const;
/** From so many cards the list is long enough to be jumped through. */
const LONG = 40;
const ASK_MS = 30_000, SET_UP = "+";
/** The film hall: the ten, rows by genre, and the filters that turn the page into one grid. */
export function KinoView(p: { /** Marked as a favourite on its page. */ marked: (it: KinoItem) => boolean; anyMarked: boolean; /** The viewer's libraries that are on, and what they are called. */ own: VodSource | null; lists: ReadonlyArray<{ id: string; name: string }>; onSources: () => void; continued: readonly Progress[]; onOpen: (it: KinoItem, kind: "movie" | "series") => void; onContinue: (r: Progress) => void }) {
  const W = kinoWords(), lang = document.documentElement.lang || "ru";
  const [hall, setHall] = useState<KinoHall | null>(null);
  const [mine, setMine] = useState<{ of: VodSource; films: KinoItem[] } | null>(null);
  const off = useKinoOff();
  const [failed, setFailed] = useState(false);
  const [pick, setPickState] = useState<KinoPick>(stood.pick);
  const [asked, setAsked] = useState<Asked | null>(null);
  const [query, setQueryState] = useState(stood.query);
  const [, setShelf] = useState(stood.shelf);
  const setQuery = (v: string) => { if (v === stood.query) return; stood.query = v; setQueryState(v); if (root.current) root.current.scrollTop = 0; stood.top = 0; };
  /** The channel opened whole, and a mark that changes with every page of it. */
  const [tubeRound, setTubeRound] = useState(0), [tubeFailed, setTubeFailed] = useState(false);
  const tube = pick.tube ? hall?.tubes?.find((x) => x.id === pick.tube) ?? null : null;
  const root = useRef<HTMLDivElement>(null);
  // Told by a mark on the root, not by `:has()`: that one was looked for again at every card that came into the page.
  useLayoutEffect(() => { document.documentElement.setAttribute("data-kino", ""); return () => {
    document.documentElement.removeAttribute("data-kino");
    const page = root.current, at = page?.getBoundingClientRect();
    stood.rows = Array.from(page?.querySelectorAll<HTMLElement>("[data-row]") ?? []).filter((x) => { const r = x.getBoundingClientRect(); return !!at && r.top < at.bottom && r.bottom > at.top; }).map((x) => x.dataset.row!);
  }; }, []);
  const compact = useLayout().layout === "compact";
  const flat = useRef(compact);
  flat.current = compact;
  const keys = useMemo(() => kinoKeys(() => root.current, () => flat.current), []);
  const load = () => { setFailed(false); kinoHall().then(setHall, () => setFailed(true)); };
  /** "Retry" goes from the page once pressed: the remote stands on the filters, not on nothing. */
  const again = () => { load(); setTimeout(() => focusFirst(root.current?.closest(".kino") ?? document, "kn-f-from"), 0); };
  useEffect(load, []);
  /** The list as it is on the server now: asked on the way in and while the page is looked at. */
  useEffect(() => {
    let live = true;
    const take = (fresh: KinoHall | null) => {
        if (!live || !fresh) return;
        const on = document.activeElement as HTMLElement | null, inRoot = !!on && !!root.current?.contains(on), was = inRoot ? on.getBoundingClientRect() : null;
        // Under the cursor a film may go: the one beside it takes its place.
        const ids = inRoot ? [on, on?.nextElementSibling, on?.previousElementSibling].map((x) => (x as HTMLElement | null)?.dataset?.focus) : [];
        setFailed(false);
        setHall(fresh);
        // Rows and cards that came or went before it do not move the one under the cursor.
        if (inRoot && was) setTimeout(() => {
          const page = root.current, strip = on.closest<HTMLElement>(".kn-strip"), at = gridNow.current?.findIndex((it) => `kn-g-${it.id}` === ids[0]) ?? -1;
          if (!live || !page) return;
          if (page.contains(on)) { const r = on.getBoundingClientRect(); page.scrollTop += r.top - was.top; if (strip) strip.scrollLeft += r.left - was.left; return; }
          const cards = Array.from(page.querySelectorAll<HTMLElement>(".kn-grid .kn-card")), first = cards[0], cols = first ? cards.filter((x) => x.offsetTop === first.offsetTop).length : 0, under = cards[cols];
          if (at >= 0 && first && under) page.scrollTop += page.querySelector(".kn-grid")!.previousElementSibling!.getBoundingClientRect().top - was.top + Math.floor(at / cols) * (under.offsetTop - first.offsetTop);
        }, 0);
        if (inRoot) setTimeout(() => {
          if (!live || (document.activeElement && document.activeElement !== document.body)) return;
          const all = Array.from(root.current?.querySelectorAll<HTMLElement>("[data-focus]") ?? []);
          for (const id of [...ids, "kn-f-from"]) { const to = id && all.find((x) => x.dataset.focus === id); if (to) { to.focus(); return; } }
        }, 80);
    };
    const ask = () => {
      if (document.hidden) return;
      kinoNews().then(take, () => { /* asked again */ });
      void lookTube(kinoNews);
    };
    // YouTube closed here or opened again: the same list without what cannot be played, or whole.
    const off = onHall(() => { kinoHall().then(take, () => undefined); });
    ask();
    const timer = setInterval(ask, ASK_MS);
    document.addEventListener("visibilitychange", ask);
    return () => { live = false; off(); clearInterval(timer); document.removeEventListener("visibilitychange", ask); };
  }, []);
  useEffect(() => {
    const own = p.own;
    if (!own || mine?.of === own) return;
    let live = true;
    ownFilms(own).then((films) => { if (live) setMine({ of: own, films }); }, () => { if (live) setMine({ of: own, films: [] }); });
    return () => { live = false; };
  }, [p.own]);
  const ours = OURS.filter((x) => off.indexOf(x) < 0);
  const owned = p.own && mine?.of === p.own ? mine.films : null;
  /** The hall's own films are there at once, a viewer's library joins them when it is read; alone, it is waited for. */
  const films = useMemo(() => {
    const own = owned ?? [], us = ours.length > 0 ? hall && hall.films.filter((it) => off.indexOf(it.kino.s) < 0) : [];
    if (!us) return failed && own.length > 0 ? own : null;
    if (ours.length === 0 && p.own && !owned) return null;
    return own.length > 0 ? us.concat(own) : us;
  }, [hall, failed, owned, off, p.own]);
  const set = (x: Partial<KinoPick>) => { stood.pick = { ...pick, ...x }; setPickState(stood.pick); stood.top = 0; if (root.current) root.current.scrollTop = 0; };
  const rows = useMemo(() => (films ? rowsOf(films, W, hall ? { ...hall, tubes: off.indexOf("studios") < 0 ? hall.tubes ?? [] : [], top: (hall.top ?? []).filter((it) => off.indexOf(it.kino.s) < 0) } : undefined) : []), [films, hall, off, W]);
  const favs = useMemo<KinoRow | null>(() => {
    const items = films && p.anyMarked ? films.filter((it) => !it.kino.a && p.marked(it)).slice(0, 20) : [];
    return items.length > 0 ? { id: "favs", name: t("favorites"), look: "poster", items } : null;
  }, [films, p.marked, lang]);
  /** The providers' categories, those with the most in them first. */
  const cats = useMemo(() => (films ? choices(films, (it) => (it.kino.f && (pick.from === null || it.kino.s === pick.from) ? [it.kino.f] : []), 1) : []), [films, pick.from]);
  /** The films with the newest videos of the channels: a genre or a type looks through both. */
  const pool = useMemo(() => (films && hall?.tubes && off.indexOf("studios") < 0 ? films.filter((it) => !(it.kino.w === "mine" && isKnownClip(hall, it))).concat(...hall.tubes.map((x) => tubeHere(x) as KinoItem[])) : films), [films, hall, off, tubeRound]);
  const q = query.trim().toLowerCase().replace(/ё/g, "е");
  const grid = useMemo(() => (tube ? shelfHere(tube).filter((it) => !q || it.name.toLowerCase().replace(/ё/g, "е").indexOf(q) >= 0) : pool && (isPicked({ ...pick, tube: null }) || q) ? picked(pool, pick, p.marked).filter((it) => !q || it.name.toLowerCase().replace(/ё/g, "е").indexOf(q) >= 0) : null), [pool, pick, q, pick.cat === FAVS ? p.marked : null, tube, tubeRound]);
  const gridNow = useRef(grid);
  gridNow.current = grid;
  /** A page of the channel, read as its end comes near; a search looks through all of it. */
  const more = () => {
    if (!tube) return;
    const x = tube;
    if (q) { tubeAll(x).then(() => { setTubeFailed(false); setTubeRound((n) => n + 1); }, () => setTubeFailed(true)); return; }
    tubeMore(x).then((rest) => { setTubeFailed(false); setTubeRound((n) => n + 1); if (rest) wantMore.current?.(); }, () => setTubeFailed(true));
  };
  const wantMore = useRef<(() => void) | null>(null);
  wantMore.current = () => { const el = root.current; if (!q && (el && el.scrollTop + el.clientHeight * 3 > el.scrollHeight)) more(); };
  useEffect(() => { if (tube) more(); }, [tube, q]);
  /** Mostly videos: their pictures lie, a film among them shows its still. */
  const wide = !!tube || (!!grid && grid.filter(isClip).length * 2 > grid.length);
  /** To the beginning, the middle or the end of a long list; a channel is read whole for that first. */
  const jump = (part: 0 | 0.5 | 1) => {
    const go = () => {
      const el = root.current;
      if (!el) return;
      el.scrollTop = (el.scrollHeight - el.clientHeight) * part;
      if (document.documentElement.getAttribute("data-input") === "touch") return;
      setTimeout(() => {
        const box = el.getBoundingClientRect(), cards = Array.from(el.querySelectorAll<HTMLElement>(".kn-grid .kn-card"));
        const seen = cards.filter((x) => { const r = x.getBoundingClientRect(); return r.top >= box.top - 4 && r.bottom <= box.bottom + 4; });
        (part === 1 ? cards[cards.length - 1] : seen[0])?.focus();
      }, 120);
    };
    if (part > 0 && tube && !q) { tubeAll(tube).then(() => { setTubeFailed(false); setTubeRound((n) => n + 1); setTimeout(go, 60); }, () => setTubeFailed(true)); return; }
    go();
  };
  const country = (code: string) => (W[`land-${code}`] ?? countryName({ code, name: code }, lang));
  const open = (it: KinoItem) => { stood.focus = (document.activeElement as HTMLElement | null)?.dataset?.focus ?? null; stood.top = root.current?.scrollTop ?? 0; p.onOpen(it, kindOf(it)); };
  /** A studio or a collection opened from its tile: Back returns to that tile. */
  const inside = pick.studio !== null || pick.set !== null || !!tube;
  const enterTube = (x: KinoTube) => {
    stood.from = { focus: (document.activeElement as HTMLElement | null)?.dataset?.focus ?? "", top: root.current?.scrollTop ?? 0 };
    set({ ...NO_PICK, tube: x.id });
    setTimeout(() => root.current?.querySelector<HTMLElement>(".kn-grid .kn-card")?.focus(), 60);
  };
  const enter = (x: KinoTile) => {
    stood.from = { focus: (document.activeElement as HTMLElement | null)?.dataset?.focus ?? "", top: root.current?.scrollTop ?? 0 };
    set(x.of === "studio" ? { studio: x.id, set: null } : { set: x.id, studio: null });
    setTimeout(() => root.current?.querySelector<HTMLElement>(".kn-grid .kn-card")?.focus(), 60);
  };
  const leave = () => {
    const was = stood.from;
    stood.from = null;
    // The row of that tile is made at once: far down it waited to be come near to, and the focus had nothing to go to.
    const to = stood.focus = was?.focus || null;
    setQuery("");
    set(NO_PICK);
    setTimeout(() => { if (root.current && was) root.current.scrollTop = was.top; setTimeout(() => { focusFirst(document, to ?? "kn-f-from"); if (stood.focus === to) stood.focus = null; }, 60); }, 30);
  };
  const leaving = useRef(leave);
  leaving.current = leave;
  useEffect(() => {
    if (!inside) return;
    const mineNow = () => !document.querySelector("[data-modal], .entry-page, .vod-details, .film") && !!root.current && root.current.offsetParent !== null;
    const go = (e: Event) => { if (!mineNow()) return; e.preventDefault(); e.stopImmediatePropagation(); leaving.current(); };
    const key = (e: KeyboardEvent) => { if (isBack(e) && !(document.activeElement instanceof HTMLInputElement)) go(e); };
    window.addEventListener("keydown", key, true);
    window.addEventListener("contextmenu", go, true);
    return () => { window.removeEventListener("keydown", key, true); window.removeEventListener("contextmenu", go, true); };
  }, [inside]);
  const insideName = tube ? tube.name : pick.studio !== null ? hall?.studios.find((x) => x.id === pick.studio)?.name : pick.set !== null ? hall?.sets.find((x) => x.id === pick.set)?.name : undefined;
  /** Once, on the way back: a list that came anew must not move a page that is being looked at. */
  const back = useRef(false);
  useLayoutEffect(() => {
    if (!films || back.current) return;
    back.current = true;
    if (root.current) root.current.scrollTop = stood.top;
    if (stood.focus) { const id = stood.focus; stood.focus = null; setTimeout(() => focusFirst(root.current ?? document, id), 60); }
  }, [films]);
  const options = (a: Asked): Array<{ v: string | number | null; name: string }> => {
    const all = grid && inside ? picked(films ?? [], { ...NO_PICK, studio: pick.studio, set: pick.set }) : pool ?? [], any = { v: null, name: W[`any-${a}`] ?? W.any as string };
    if (a === "from") return [{ v: null, name: W.everywhere as string }, ...ours.map((v) => ({ v, name: W[`from-${v}`] as string })), ...p.lists.map((x) => ({ v: x.id, name: x.name })), { v: SET_UP, name: W.setUp as string }];
    if (a === "cat") return [{ v: null, name: W.every as string }, ...(p.anyMarked ? [{ v: FAVS, name: t("favorites") }] : []), ...cats.map((v) => ({ v, name: v }))];
    if (a === "type") return (["all", "movies", "series", "toons", ...((hall?.tubes ?? []).length > 0 && !inside ? ["clips" as const] : [])] as const).map((v) => ({ v, name: (v === "clips" ? W["type-clips"] : W[v]) as string }));
    if (a === "order") return (["known", "new", "old", "best", "az"] as const).map((v) => ({ v, name: W[v] as string }));
    if (a === "genre") return [any, ...choices(all, (it) => it.kino.g, 5).filter((g) => g !== "мультфильм").map((v) => ({ v, name: cap(v) }))];
    if (a === "decade") return [any, ...choices(all, (it) => (it.kino.y ? [Math.floor(it.kino.y / 10) * 10] : []), 1).sort((x, y) => y - x).map((v) => ({ v, name: `${v}-е` }))];
    return [any, ...choices(all, (it) => it.kino.c).map((v) => ({ v, name: country(v) }))];
  };
  const chip = (a: Asked) => {
    const v = pick[a], on = a === "type" ? v !== "all" : a === "order" ? v !== "known" : v !== null;
    const name = a === "from" ? (v === null ? W.from : W[`from-${v}`] ?? p.lists.find((x) => x.id === v)?.name ?? W.from) : a === "type" || a === "order" ? W[v === "clips" ? "type-clips" : (v as string)] : v === null ? W[a] : a === "cat" ? (v === FAVS ? t("favorites") : v) : a === "country" ? country(v as string) : a === "decade" ? `${v}-е` : cap(v as string);
    return <button key={a} class={`st-focusable kn-chip${on ? " on" : ""}`} data-focus={`kn-f-${a}`} onClick={() => setAsked(a)}><span>{name}</span><Icon name="chevron" size={18} /></button>;
  };
  const shut = () => { const a = asked; setAsked(null); setTimeout(() => focusFirst(document, `kn-f-${a}`), 0); };
  /** On a phone it stays at the top while the page goes under it. */
  const jumps = grid && grid.length > LONG ? (
          <div class="kn-jump" role="group">
            {([["toTop", 0], ["toMiddle", 0.5], ["toEnd", 1]] as const).map(([w, part]) => (
              <button key={w} class="st-focusable kn-chip" data-focus={`kn-${w}`} aria-label={W[w]} title={W[w]} onClick={() => jump(part)}>
                <svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d={JUMP[w]} /></svg>
              </button>
            ))}
          </div>
        ) : null;
  /** On a TV and a computer it stays in its place, and the clock beside it; on a phone it goes up with the page. */
  const head = (
    <>
      <h2>{insideName ?? W.title}</h2>
      <div class="kn-tools">
        <SearchEntry id="kn-search" value={query} entryTitle={W.title as string} entryHint={t("searchTitlesHint")} results=".kino .kn-grid" onDone={setQuery} />
        {compact ? null : jumps}
        <div class="kn-chips">
          {(["from", "cat", "type", "genre", "decade", "country", "order"] as const).filter((a) => !tube && (a === "cat" ? !inside && (cats.length > 0 || p.anyMarked) : a !== "from" || !inside)).map(chip)}
          {isPicked(pick) || tube ? <button class="st-focusable kn-chip clear" data-focus="kn-f-clear" aria-label={tube ? t("sa_settings_close") : W.reset} onClick={() => { if (inside) leave(); else { set(NO_PICK); setTimeout(() => focusFirst(document, "kn-f-from"), 0); } }}><Icon name="close" size={18} /><span>{tube ? t("sa_settings_close") : W.reset}</span></button> : null}
        </div>
      </div>
    </>
  );
  const contCard = (r: Progress) => (
    <button class="kn-card kn-w" key={r.itemId} data-focus={`kn-cont-${r.itemId}`} onClick={() => p.onContinue(r)}>
      <span class="kn-pic"><Poster src={stillOf(r.item as KinoItem, "w500") ?? r.poster} name={r.name} /><span class="kn-bar"><i style={{ width: `${Math.round((r.positionMs / r.durationMs) * 100)}%` }} /></span></span>
      <RunName class="kn-name" text={r.name} />
    </button>
  );
  /** A phone in the light look: the names of the rows in one line, under it the chosen row as a grid. */
  const shelves = compact && isLite() ? (p.continued.length > 0 ? [{ id: "cont", name: t("vodContinue"), of: null }] : [] as Shelf[]).concat((favs ? [favs, ...rows] : rows).map((r) => ({ id: r.id, name: r.name, of: r }))) : null;
  const shelf = shelves ? shelfOf(shelves, stood.shelf) : null;
  return (
    <div class="screen kino" onKeyDownCapture={keys.onKeyDown} onWheel={keys.onWheel} onFocusIn={keys.onFocusIn}>
      {compact ? null : head}
    <div class="kn-page" ref={root} onScroll={() => { if (root.current) stood.top = root.current.scrollTop; if (tube && grid) wantMore.current?.(); }}>
      {compact ? head : null}
      {compact ? jumps : null}
      {failed && !films ? <div class="kn-note"><p>{W.offline}</p><button class="st-focusable kn-chip" data-focus="kn-again" onClick={again}><span>{t("playerRetry")}</span></button></div>
        : !films ? <LoadingState class="vod-state" title={t("playlistLoading")} />
        : films.length === 0 ? <div class="kn-note"><p>{W.empty}</p><button class="st-focusable kn-chip" data-focus="kn-setup" onClick={p.onSources}><span>{W.setUp}</span></button></div>
        : grid ? (grid.length === 0 ? <div class="kn-note"><p>{tube ? W.clipsNone : W.none}</p></div>
          : <>
            <KinoGrid key={`${pick.tube ?? ""}|${wide}`} items={grid} wide={wide} page={root} top={stood.top} card={(it) => <Card key={it.id} it={it} id={`kn-g-${it.id}`} look={wide ? "wide" : "poster"} onOpen={open} />} />
            {tubeFailed && tube ? <div class="kn-note"><button class="st-focusable kn-chip" data-focus="kn-again" onClick={more}><span>{t("playerRetry")}</span></button></div> : null}
          </>)
        : shelves && shelf ? (
          <>
            <div class="kn-chips kn-shelves" role="tablist">
              {shelves.map((x) => <button key={x.id} role="tab" aria-selected={x === shelf} class={`st-focusable kn-chip${x === shelf ? " on" : ""}`} data-focus={`kn-sh-${x.id}`} onClick={() => { stood.shelf = x.id; setShelf(x.id); }}><span>{x.name}</span></button>)}
            </div>
            <div class="kn-shelf" key={shelf.id} onKeyDown={(e) => {
              // ▲ from the first line of the grid goes to the chosen name, not to the one that happens to stand over the card.
              const on = (e.target as HTMLElement).closest<HTMLElement>(".kn-card"), first = on?.parentElement?.querySelector<HTMLElement>(".kn-card");
              if (e.keyCode !== 38 || !on || !first || on.offsetTop !== first.offsetTop) return;
              e.preventDefault(); e.stopPropagation();
              focusFirst(root.current ?? document, `kn-sh-${shelf.id}`);
            }}>
              {!shelf.of ? <div class="kn-grid wide">{p.continued.map(contCard)}</div>
                : "tiles" in shelf.of ? <div class="kn-grid kn-tiles">{shelf.of.tiles.map((x) => <Tile key={x.id} tile={x} id={`kn-${shelf.id}-${x.id}`} look={(shelf.of as KinoTiles).look} onOpen={enter} />)}</div>
                : <KinoGrid items={shelf.of.items} wide={shelf.of.look === "wide"} page={root} top={stood.top} card={(it) => <Card key={it.id} it={it} id={`kn-${shelf.id}-${it.id}`} look={(shelf.of as KinoRow).look === "wide" ? "wide" : "poster"} onOpen={open} />} />}
              {shelf.of && "tube" in shelf.of && shelf.of.tube && moreInside(shelf.of) ? <button class="st-focusable kn-chip kn-rest" data-focus={`kn-${shelf.id}-all`} onClick={() => enterTube((shelf.of as KinoRow).tube as KinoTube)}><span>{shelf.of.tube.count > 0 ? W.clips : W.all}</span></button> : null}
            </div>
          </>
        )
        : (
          <>
            {p.continued.length > 0 ? (
              <section class="kn-row kn-w">
                <h3>{t("vodContinue")}</h3>
                <Strip id="cont" name={t("vodContinue")} full>
                  {p.continued.map(contCard)}
                </Strip>
              </section>
            ) : null}
            {favs ? <Row row={favs} near lang={lang} onOpen={open} onTile={enter} onTube={enterTube} /> : null}
            {rows.map((r, i) => <Row key={r.id} row={r} near={(stood.top > 0 ? stood.rows.indexOf(r.id) >= 0 : i < 2) || !!stood.focus && stood.focus.indexOf(`kn-${r.id}-`) === 0} lang={lang} onOpen={open} onTile={enter} onTube={enterTube} />)}
          </>
        )}
    </div>
      {asked ? <Choice title={W[asked === "type" ? "title" : asked] as string} options={options(asked)} now={pick[asked]} onClose={shut} onPick={(v) => { if (v === SET_UP) { setAsked(null); p.onSources(); return; } set({ [asked]: v } as Partial<KinoPick>); shut(); }} /> : null}
    </div>
  );
}
export type { KinoOrder };
