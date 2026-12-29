import { mount, type DrmApp, type DrmBox } from "@skmate/drm";
import type { Channel } from "@skmate/core";
import type { Programme } from "@skmate/epg";
import { render } from "preact";
import { useContext, useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { detectPlatform } from "../platform";
import { EditsContext } from "../state/EditsContext";
import { usePictures } from "../state/logoPictures";
import type { WebState } from "./data";
import { DrmPicture } from "./DrmPicture";
import { drmPlace, loadDrmPrefs, saveDrmPrefs } from "./store";
import { makeWebHost, openMoment, type Picture, type WebActions } from "./webHost";
import { previewSizeOf } from "../views/previewSize";

export interface DrmViewProps extends Omit<WebState, "rev"> {
  playing: { list: readonly Channel[]; index: number; archive?: { programme: Programme; url: string } } | null;
  playlistId: string;
  /** The moment on the ordinary player's picture when the design was switched: a recording goes on from it. */
  from: number | null;
  /** May the design open the last channel by itself; false when the app's own startup does it. */
  startsLast: () => boolean;
  /** A window of the app is open over the design. */
  suspended: boolean;
  now: number;
  act: Pick<WebActions, "play" | "archive" | "live" | "favorite" | "playlist" | "reload" | "settings" | "leave" | "exit" | "ready" | "failed">;
}

/** The page's own rules while the design is on: the app's stage stays over it, seen through, only for its windows. */
const PAGE_CSS = `#app{background:transparent!important;z-index:2;pointer-events:none}#app>*{pointer-events:auto}
.drm-stage{position:absolute!important;left:0;top:0;z-index:1;overflow:hidden;background:#000;animation:none!important}`;

/** The DRM design over the app's own state: nothing here is kept apart from what the ordinary design uses. */
export function DrmView(p: DrmViewProps) {
  const [arranged, setRev] = useState(0);
  const rev = arranged + usePictures(); // logos that came are drawn too
  const now = useRef({ ...p, rev });
  now.current = { ...p, rev };
  const edits = useContext(EditsContext);
  const editing = useRef(edits);
  editing.current = edits;
  const stage = useRef<HTMLDivElement | null>(null);
  const picture = useRef<Picture | null>(null);
  const category = useRef("~all");
  const app = useRef<DrmApp | null>(null);
  const emit = useRef<ReturnType<typeof makeWebHost>["emit"]>(() => undefined);
  const programmes = useRef<ReturnType<typeof makeWebHost>["programmes"]>(() => []);
  const [box, setBox] = useState<DrmBox | null>(null);

  useLayoutEffect(() => {
    const css = document.createElement("style");
    css.textContent = PAGE_CSS;
    document.head.appendChild(css);
    const outer = document.createElement("div");
    outer.className = "drm-stage player"; // "player": see-through over the picture (ui.css), and Back has something to close (webBack)
    const film = document.createElement("div");
    outer.appendChild(film);
    document.body.appendChild(outer);
    const fit = (): void => { outer.style.width = `${window.innerWidth}px`; outer.style.height = `${window.innerHeight}px`; };
    fit();
    window.addEventListener("resize", fit, true);
    stage.current = film as HTMLDivElement;
    const s = now.current;
    const kept = drmPlace.load(s.playlistId);
    const on = s.playing ? s.playing.list[s.playing.index] : undefined;
    if (kept && (!on || on.id === kept.id)) category.current = kept.category;
    const act: WebActions = {
      ...s.act,
      play: (c, list, key) => { category.current = key; drmPlace.save(now.current.playlistId, { id: c.id, category: key }); now.current.act.play(c, list, key); },
      archive: (c, programme, url) => now.current.act.archive(c, programme, url),
      live: () => now.current.act.live(), favorite: (c) => now.current.act.favorite(c), hide: (c) => editing.current?.edit(c, { hidden: true }), arranged: () => setRev((n) => n + 1), playlist: (id) => now.current.act.playlist(id),
      reload: () => now.current.act.reload(), settings: (page) => now.current.act.settings(page), exit: () => now.current.act.exit(),
      ready: () => now.current.act.ready(), failed: (m) => now.current.act.failed(m),
      leave: () => {
        // A recording goes on in the ordinary player from the moment left here.
        const pic = picture.current;
        const id = pic && pic.play.archive ? pic.play.id : null;
        if (pic && id) made.host.openAt(id, pic.moment(), true);
        now.current.act.leave();
      },
      last: () => {
        const v = now.current;
        const c = v.recents[0];
        if (!c || !v.startsLast()) return null;
        const at = drmPlace.load(v.playlistId);
        return { channel: c, category: at && at.id === c.id ? at.category : "~all" };
      },
      box: (b) => setBox((had) => (had === b || (had && b && had.x === b.x && had.y === b.y && had.w === b.w && had.h === b.h) ? had : b)),
      loadPrefs: loadDrmPrefs, savePrefs: saveDrmPrefs,
      text: () => now.current.settings.fontSize / 100,
      popup: () => (now.current.settings.popupFontSize / 100) * (now.current.settings.popupSize / 100),
      window: () => previewSizeOf(now.current.settings),
      rows: () => now.current.settings.channelRows ?? 0,
      language: () => document.documentElement.lang || "en",
      colours: detectPlatform() !== "tizen", // a Samsung remote has had none since 2016: they are named once one is pressed
    };
    const made = makeWebHost(() => now.current, () => picture.current, () => category.current, act);
    emit.current = made.emit;
    programmes.current = made.programmes;
    app.current = mount(outer, made.host);
    app.current.suspend(now.current.suspended);
    const pic = s.playing && s.playing.archive && s.from !== null && on ? { id: on.id, at: s.from } : null;
    if (pic) made.host.openAt(pic.id, pic.at, true);
    return () => {
      app.current?.stop();
      app.current = null;
      render(null, film);
      stage.current = null;
      window.removeEventListener("resize", fit, true);
      if (outer.parentNode) outer.parentNode.removeChild(outer);
      if (css.parentNode) css.parentNode.removeChild(css);
    };
  }, []);

  const on = p.playing ? p.playing.list[p.playing.index] ?? null : null;
  useLayoutEffect(() => {
    const film = stage.current;
    if (!film) return;
    if (!on || !p.playing) { render(null, film); return; }
    const list = p.playing.list;
    render(
      <DrmPicture
        channel={on} next={list.length > 1 ? list[(p.playing.index + 1) % list.length] ?? null : null} catalog={p.channels}
        archive={p.playing.archive ?? null} settings={p.settings} playlistId={p.playlistId} box={box} put={picture}
        changed={() => emit.current("play")} openAt={(at) => reopen.current(on.id, at)}
      />, film);
  }, [on, p.playing, p.channels, p.settings, p.playlistId, box]);
  // A recording that ran to the end of its piece, or lost its place: the archive from that moment, live at the edge.
  const reopen = useRef((_id: string, _at: number): boolean => false);
  reopen.current = (id, at) => {
    const v = now.current;
    if (at >= Date.now() - 30_000) { v.act.live(); return true; }
    const c = v.channels.find((x) => x.id === id);
    return !!c && openMoment(c, programmes.current(id), at, v.act.archive);
  };

  useEffect(() => { emit.current("data"); }, [p.channels, p.favorites, p.recents, p.playlists, p.activeId, p.loading, p.error, p.settings, rev]);
  useEffect(() => { emit.current("look"); }, [p.settings.fontSize, p.settings.popupFontSize, p.settings.popupSize, p.settings.previewSize, p.settings.channelRows]);
  useEffect(() => { emit.current("guide"); }, [p.guide, p.now]);
  useEffect(() => { app.current?.suspend(p.suspended); }, [p.suspended]);
  // The design draws outside #app. The shell of the TV packages looks into #app after 20 seconds and takes an empty
  // one for an app that did not start: it covers the screen with a note about it.
  return <i hidden />;
}
