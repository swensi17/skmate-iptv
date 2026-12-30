import type { Movie, Show } from "@skmate/core";
import { Icon, isBack } from "@skmate/ui";
import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { t } from "../i18n";
import { desktop } from "../state/desktop";
import { frameUrl } from "../state/useSite";
import type { FactsSettings } from "../state/filmFacts";
import { spareOf, talkOf } from "./clips";
import { FilmWait, useFilmLogo } from "./FilmWait";
import { clockOf } from "./VodPlayer";

/** A clip that has not begun by then: the next one. */
const START_MS = 15_000;
/** Sound refused without a touch on the picture itself: it begins without it. */
const QUIET_MS = 3_500;
const HUD_MS = 3_000;
const STEP_S = 10;
const SEEN_MS = 2_500;
const PLAY = [13, 32, 415, 19, 179, 10252];

/**
 * A film's trailer over its page, or a whole film, in the player of the site it stands on with our keys: OK stops and goes on, ◀ ▶ step ten seconds,
 * Back returns to the film. The frame takes no focus and no clicks, so nothing in it leads out of the app.
 */
export function TrailerPlayer(p: { keys: readonly string[]; name: string; still: string | null; /** Its drawn name; undefined while it is looked for. */ logo: string | null | undefined; onClose: () => void; subtitle?: string | undefined }) {
  const [n, setN] = useState(0);
  const [begun, setBegun] = useState(false);
  const [paused, setPaused] = useState(false);
  const [come, setCome] = useState(.06);
  const nearer = (to: number | "more") => setCome((c) => (to === "more" ? c + (.96 - c) * .15 : Math.max(c, to)));
  const [quiet, setQuiet] = useState(false);
  const [at, setAt] = useState(0);
  const [length, setLength] = useState(0);
  const [hud, setHud] = useState(true);
  const root = useRef<HTMLDivElement>(null);
  const frame = useRef<HTMLIFrameElement>(null);
  const [box, setBox] = useState({ w: 0, h: 0 });
  const key = p.keys[n];
  // On a TV 720 lines, one decoder for everything; the picture is then only drawn larger.
  const width = Math.round((desktop() ? 1920 : 1280) / Math.max(1, window.devicePixelRatio || 1)), height = Math.round((width * 9) / 16);
  const fit = Math.min(box.w / width, box.h / height) || 0;
  const talk = key ? talkOf(key) : null, plain = !!key && !talk;
  const say = (o: object | undefined) => { if (o) frame.current?.contentWindow?.postMessage(JSON.stringify(o), "*"); };
  const [ad, setAd] = useState(false);
  const speech = useRef(talk);
  speech.current = talk;
  const now = useRef({ at: 0, length: 0, paused: false, seeked: 0, words: false, loud: false });
  const hiding = useRef<ReturnType<typeof setTimeout>>();
  const show = () => {
    setHud(true);
    clearTimeout(hiding.current);
    hiding.current = setTimeout(() => { if (!now.current.paused) setHud(false); }, HUD_MS);
  };
  const close = useRef(p.onClose);
  close.current = p.onClose;
  const toggle = () => { say(now.current.paused ? speech.current?.play : speech.current?.pause); show(); };
  const seek = (to: number) => {
    const s = now.current;
    if (!s.length) return;
    s.at = Math.max(0, Math.min(s.length - 1, to));
    s.seeked = Date.now();
    setAt(s.at);
    say(speech.current?.seek(s.at));
    show();
  };
  const sound = () => { say(speech.current?.loud); setQuiet(false); show(); };

  useLayoutEffect(() => {
    const el = root.current;
    if (!el) return;
    el.focus();
    // The clock over every screen steps aside, as it does for the player.
    document.documentElement.setAttribute("data-trailer", "");
    const measure = () => setBox({ w: el.clientWidth, h: el.clientHeight });
    measure();
    window.addEventListener("resize", measure);
    return () => { document.documentElement.removeAttribute("data-trailer"); window.removeEventListener("resize", measure); clearTimeout(hiding.current); };
  }, []);

  useEffect(() => {
    if (!key) return;
    const talk = talkOf(key);
    setAd(false); setBegun(false); setCome(.06); setAt(0); setLength(0); setQuiet(false);
    now.current = { at: 0, length: 0, paused: false, seeked: 0, words: false, loud: false };
    let on = false, over = false;
    const next = () => { if (over) return; over = true; setN((i) => i + 1); };
    if (!talk) { const wait = setTimeout(() => setBegun(true), QUIET_MS); return () => clearTimeout(wait); }
    const late = setTimeout(() => { if (!on) next(); }, START_MS);
    const mute = setTimeout(() => { if (!on) { say(talk.hush); say(talk.play); setQuiet(true); } }, QUIET_MS);
    const hear = (e: MessageEvent) => {
      if (over || e.source !== frame.current?.contentWindow || typeof e.data !== "string") return;
      let d: any;
      try { d = JSON.parse(e.data); } catch { return; }
      if (d && (d.type === "player:ready" || d.event === "ready")) { for (const x of talk.hello) say(x); say(talk.play); }
      const info = talk.hear(d ?? {}), s = now.current;
      if (info.step && !on) nearer(info.step);
      if (info.state === "error") { next(); return; }
      if (info.quiet !== undefined) { setQuiet(info.quiet); if (info.quiet && !s.loud) { s.loud = true; say(talk.loud); } return; }
      // The site's advertisement is its own: nothing of ours stands over it.
      if (info.state === "ad" || info.state === "on") { setAd(info.state === "ad"); if (info.state === "ad" && !on) { clearTimeout(late); clearTimeout(mute); setBegun(true); } return; }
      if (info.length && info.length !== s.length) { s.length = info.length; setLength(info.length); }
      // The player still says the old place for a moment after a step.
      if (typeof info.at === "number" && Date.now() - s.seeked > SEEN_MS / 5) {
        if (Math.floor(info.at) !== Math.floor(s.at)) setAt(info.at);
        s.at = info.at;
      }
      if (info.state === "play" && !s.words) { s.words = true; for (const x of talk.begun) say(x); }
      if (info.state && info.state !== "play") s.words = false;
      if (info.state === "play" && (!on || s.paused)) { if (!on) { on = true; clearTimeout(late); clearTimeout(mute); setBegun(true); } s.paused = false; setPaused(false); show(); }
      else if (info.state === "pause") { if (!s.paused) for (const x of talk.begun) say(x); s.paused = true; setPaused(true); setHud(true); }
      else if (info.state === "end" && on) { over = true; close.current(); }
    };
    window.addEventListener("message", hear);
    return () => { over = true; clearTimeout(late); clearTimeout(mute); window.removeEventListener("message", hear); };
  }, [key]);

  // Hidden, the clip waits.
  useEffect(() => {
    const look = () => { if (document.hidden) say(speech.current?.pause); };
    document.addEventListener("visibilitychange", look);
    return () => document.removeEventListener("visibilitychange", look);
  }, []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const c = e.keyCode, back = isBack(e) || c === 413;
      if (!back && !(c >= 37 && c <= 40) && PLAY.indexOf(c) < 0 && c !== 412 && c !== 417) return;
      e.preventDefault(); e.stopImmediatePropagation();
      if (back) { if (!e.repeat) close.current(); return; }
      if (c === 37 || c === 412) seek(now.current.at - STEP_S);
      else if (c === 39 || c === 417) seek(now.current.at + STEP_S);
      else if (c === 38 || c === 40) show();
      else if (!e.repeat) toggle();
    };
    const onContext = (e: MouseEvent) => { e.preventDefault(); e.stopImmediatePropagation(); close.current(); };
    window.addEventListener("keydown", onKey, true);
    window.addEventListener("contextmenu", onContext, true);
    return () => { window.removeEventListener("keydown", onKey, true); window.removeEventListener("contextmenu", onContext, true); };
  }, []);

  // A click inside the site's player takes the keys away from us: they are taken back.
  useEffect(() => {
    if (!plain) return;
    const back = () => { setTimeout(() => { window.focus(); root.current?.focus(); }, 300); };
    window.addEventListener("blur", back);
    return () => window.removeEventListener("blur", back);
  }, [plain]);

  const done = length > 0 ? Math.min(100, (at / length) * 100) : 0;
  return (
    <div class={`trl${plain ? " plain hud" : (hud || paused || !begun) && !ad ? " hud" : ""}`} data-modal="" ref={root} tabIndex={-1} role="dialog" aria-label={`${t("filmTrailerPlay")}: ${p.name}`} onMouseMove={show} onClick={() => (begun ? toggle() : undefined)}>
      {key && fit > 0 ? (
        <div class="cut" style={{ width: `${width}px`, height: `${height}px`, transform: `translate(-50%, -50%) scale(${Math.round(fit * 1000) / 1000})` }}>
        <iframe key={key} ref={frame} src={frameUrl(key)} allow="autoplay; encrypted-media; fullscreen" referrerpolicy="strict-origin-when-cross-origin" tabIndex={-1} title=""
          style={{ width: `${width}px`, height: `${height + 2 * spareOf(key)}px`, top: `${-spareOf(key)}px` }}
          allowFullScreen={plain}
          onLoad={() => { nearer(.2); if (!talk) setBegun(true); else for (const x of talk.hello) say(x); }} />
        </div>
      ) : null}
      {key && !ad ? <FilmWait over={begun} done={come} name={p.name} logo={p.logo ?? null} still={p.still} ready={p.logo !== undefined} subtitle={p.subtitle} /> : null}
      {!key ? <div class="trl-wait"><div class="trl-none" role="status">{t("filmTrailerBlocked")}</div></div> : null}
      <div class="trl-top">
        {quiet && begun ? <button type="button" class="trl-btn" aria-label={t("pfAudio")} onClick={(e) => { e.stopPropagation(); sound(); }}><Icon name="volume_mute" size={30} /></button> : null}
        <button type="button" class="trl-btn" aria-label={t("sa_settings_close")} onClick={(e) => { e.stopPropagation(); p.onClose(); }}><Icon name="close" size={30} /></button>
      </div>
      {begun && !plain ? (
        <div class="trl-low">
          <Icon name={paused ? "play" : "pause"} size={34} />
          <div class="trl-line" onClick={(e) => { e.stopPropagation(); const r = (e.currentTarget as HTMLElement).getBoundingClientRect(); seek(((e.clientX - r.left) / r.width) * now.current.length); }}><i><b style={{ width: `${done.toFixed(1)}%` }} /></i></div>
          <span class="trl-time">{clockOf(at * 1000)} / {clockOf(length * 1000)}</span>
        </div>
      ) : null}
    </div>
  );
}

/** [TrailerPlayer] for a film the app knows: the wait shows the film's drawn name. */
export function FilmClip(p: { item: Movie | Show; kind: "movie" | "series"; settings: FactsSettings } & Omit<Parameters<typeof TrailerPlayer>[0], "logo">) {
  const { item, kind, settings, ...rest } = p;
  const got = useFilmLogo(item, kind, settings);
  return <TrailerPlayer {...rest} still={rest.still ?? got.still} logo={got.ready ? got.logo : undefined} />;
}
