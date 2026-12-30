import { desktop } from "../state/desktop";
import { offlineNow } from "../platform/oldTv";
import { useEffect, useMemo, useRef, useState } from "preact/hooks";
import { onlyLanguage, saidLanguage, soundCodecName, trackLanguage, ZOOM_MODES, zoomLook, zoomTransform, type FailureReason, type TrackOption, type ZoomMode } from "@skmate/player";
import { Icon, Option, Popup } from "@skmate/ui";
import { t, type Key } from "../i18n";
import { languageName } from "../i18n/trackLanguages";
import { clock } from "../time";
import { MarkShapes } from "./MarkShapes";
import { SET_ICONS } from "./settingsIcons";
import { Spinner } from "./Spinner";
import "./player.css";

/*
 * Pieces shared by the live player and the film player, ported from the Android TV app:
 * the error screen (PlayerHud.kt:1041-1121 + ErrorIllustration.kt), the spinner and pause mark, the 3-2-1 ring, and the Aspect / Sleep timer dialogs (PlayerHudDialogs.kt). Classes are in player.css.
 */

/** 1:05:09 or 5:09 (Android formatTimestamp). */
export function hms(ms: number): string {
  const s = Math.max(0, Math.floor(ms / 1000));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = String(s % 60).padStart(2, "0");
  return h > 0 ? `${h}:${String(m).padStart(2, "0")}:${sec}` : `${m}:${sec}`;
}

/** "13:42:10": the landing moment of a seek run, to the second. */
export function clockSec(ms: number): string {
  const d = new Date(ms);
  return `${clock(ms)}:${String(d.getSeconds()).padStart(2, "0")}`;
}

/** "−1:20", "+0:30": minus (U+2212) is back in time (TvBoxPlayerInfo.kt signedDuration). */
export function signed(sec: number): string {
  return `${sec < 0 ? "−" : "+"}${hms(Math.abs(sec) * 1000)}`;
}

/** A clock that ticks every [ms] while [on]; the current time otherwise frozen at the last tick. */
export function useTick(ms: number, on = true): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!on) return;
    setNow(Date.now());
    const id = setInterval(() => setNow(Date.now()), ms);
    return () => clearInterval(id);
  }, [ms, on]);
  return now;
}

/** "FHD", "HD", "4K" from the picture's own height: the one stream fact a browser can read (Android's chips). */
export function resolutionChip(height: number): string | null {
  if (height >= 2000) return "4K";
  if (height >= 1000) return "FHD";
  if (height >= 700) return "HD";
  if (height > 0) return "SD";
  return null;
}

/** The phone and narrow-window layout (packages/ui layout.ts sets it on the root). */
export const compactLayout = (): boolean => typeof document !== "undefined" && document.documentElement.dataset.layout === "compact";

/** Opening: the quiet white spinner, and after 10 s of a stall the reconnect line. */
export function Loading(p: { on: boolean; stalled?: boolean }) {
  if (!p.on) return null;
  return (
    <div class="pv-loading">
      <Spinner class="on" label={t("playerLoading")} />
      {p.stalled ? <div class="pv-reconnect">{t("tbReconnecting")}</div> : null}
    </div>
  );
}

export function PauseMark() {
  return <div class="pv-paused" aria-label={t("playerPaused")}><Icon name="pause" size={79} /></div>;
}

export function RecBadge() {
  return <div class="pv-rec" role="status"><span />{t("recBadge")}</div>;
}

/** ErrorIllustration.kt, drawn the same way on a 100-unit grid: a dead signal, or a cloud struck through. */
export function ErrorArt(p: { kind: "signal" | "internet" }) {
  const ink = "#e8edf3", soft = "#2a3341", accent = "#4fc3f7", warn = "#ffb454";
  return (
    <svg class="pv-error-art" viewBox="0 0 100 100" aria-hidden="true" fill="none" stroke-linecap="round">
      {p.kind === "signal" ? (
        <>
          <path d="M50 22 L34 6 M50 22 L66 6" stroke={ink} stroke-width="4" />
          <rect x="8" y="22" width="84" height="62" rx="12" fill={soft} stroke={ink} stroke-width="4" />
          <circle cx="50" cy="66" r="3.5" fill={accent} />
          {[[12, 0.95], [21, 0.6], [30, 0.3]].map(([r, a]) => {
            const d = (r as number) * Math.SQRT1_2;
            return <path key={r} d={`M${50 - d} ${66 - d} A${r} ${r} 0 0 1 ${50 + d} ${66 - d}`} stroke={accent} stroke-opacity={a} stroke-width="3.4" />;
          })}
          <path d="M26 36 L74 76" stroke={warn} stroke-width="5" />
          <path d="M36 92 L64 92" stroke={ink} stroke-width="4" />
        </>
      ) : (
        <>
          <circle cx="36" cy="56" r="17" fill={soft} /><circle cx="56" cy="46" r="22" fill={soft} /><circle cx="74" cy="58" r="16" fill={soft} />
          <rect x="22" y="56" width="66" height="20" rx="10" fill={soft} />
          <path d="M23 66 A17 17 0 0 1 30 41 M38 34 A22 22 0 0 1 76 40 M77 46 A16 16 0 0 1 84 69" stroke={ink} stroke-width="4" />
          <path d="M30 76 L80 76" stroke={ink} stroke-width="4" />
          <path d="M22 18 L82 86" stroke={warn} stroke-width="5" />
        </>
      )}
    </svg>
  );
}

/** The error screen: picture, one headline saying why, Retry. [quiet]: behind an open panel, only the faded mark. */
/** The reason's sentence (Android PlayerFailureReason.messageRes). */
export const REASON_TEXT: Record<FailureReason, Key> = {
  http509: "plReason509", oneSession: "plReasonOneSession", http403: "plReason403", http401: "plReason401", http404: "plReason404",
  mixed: "plReasonMixed", http400: "plReason400", ssl: "plReasonSsl", format: "plReasonFormat", network: "plReasonNetwork",
};

export function PlayerError(p: { quiet?: boolean; onRetry: () => void; retryId: string; reason?: FailureReason | null; /** Its own words, when it is no channel. */ title?: string; frame?: { x: number; y: number; w: number; h: number } | null }) {
  const offline = offlineNow();
  const kind = offline ? "internet" : "signal";
  // 2.5.8: behind the channel panel the failure stands in the middle of the picture's window, its mark and headline.
  if (p.quiet) {
    // Sized by the window it stands in: the mark a third of its height, the headline under it, all of it inside.
    const h = p.frame?.h ?? 0;
    const at = p.frame ? {
      left: `${p.frame.x}px`, top: `${p.frame.y}px`, width: `${p.frame.w}px`, height: `${p.frame.h}px`,
      "--err-art": `${Math.round(Math.max(72, Math.min(173, h * 0.36)))}px`,
      "--err-title": `${Math.round(Math.max(20, Math.min(47, h * 0.075)))}px`,
    } : undefined;
    return (
      <div class="pv-error quiet">
        <div class={`pv-error-frame${at ? " framed" : ""}`} style={at}>
          <ErrorArt kind={kind} />
          <div class="pv-error-quiet-title">{t(offline ? "tbErrInternet" : "tbErrSignal")}</div>
        </div>
      </div>
    );
  }
  return (
    <div class="pv-error" data-modal>
      <div class="pv-error-col">
        <ErrorArt kind={kind} />
        {/* One line: the reason once it is known (a 404, a 403, no answer), else that the channel is silent. */}
        <div class="pv-error-title">{!offline && p.title ? p.title : t(offline ? "tbErrInternet" : p.reason ? REASON_TEXT[p.reason] : "tbErrSignal")}</div>
        <button class="pv-error-btn" data-focus={p.retryId} onClick={p.onRetry}>{t("tbRetry")}</button>
      </div>
    </div>
  );
}

/**
 * The 3-2-1 ring (CountdownRing.kt): the arc fills over the whole count, by the wall clock. A CSS animation draws it
 * (player.css .tp-ring-arc): drawn by the page each frame, it redrew the panel 60 times a second over the picture.
 * The time already gone is a negative delay, so a ring drawn again mid-count goes on from where it was.
 */
export function CountdownRing(p: { n: number; totalMs: number; startedAt: number }) {
  const r = 14.75, c = 2 * Math.PI * r;
  const gone = Math.max(0, Math.min(p.totalMs, Date.now() - p.startedAt));
  const run = { animationDuration: `${p.totalMs}ms`, animationDelay: `${-gone}ms`, "-webkit-animation-duration": `${p.totalMs}ms`, "-webkit-animation-delay": `${-gone}ms` };
  return (
    <span class="tp-ring" aria-hidden="true">
      <svg viewBox="0 0 32 32">
        <circle cx="16" cy="16" r={r} fill="none" style={{ stroke: "rgba(var(--st-blue-rgb), .2)" }} stroke-width="2.5" />
        <circle key={p.startedAt} class="tp-ring-arc" cx="16" cy="16" r={r} fill="none" stroke-width="2.5" stroke-linecap="round"
          style={{ stroke: "var(--st-blue)", strokeDasharray: `${c}`, strokeDashoffset: `${c}`, ...run }} />
      </svg>
      <b>{p.n}</b>
    </span>
  );
}

/** The dwell rule (DwellCountdown.kt): rest [quietMs] on [key], then 3, 2, 1 a second apart, then [onFire]. */
export function useDwell(key: string | null, armed: boolean, quietMs: number, onFire: () => void): { n: number; startedAt: number } {
  const [n, setN] = useState(0);
  const [startedAt, setStartedAt] = useState(0);
  const fire = useRef(onFire);
  fire.current = onFire;
  useEffect(() => {
    setN(0);
    if (!armed || key === null) return;
    const timers: Array<ReturnType<typeof setTimeout>> = [];
    timers.push(setTimeout(() => {
      setStartedAt(Date.now());
      setN(3);
      timers.push(setTimeout(() => setN(2), 1000));
      timers.push(setTimeout(() => setN(1), 2000));
      timers.push(setTimeout(() => { setN(0); fire.current(); }, 3000));
    }, quietMs));
    return () => timers.forEach(clearTimeout);
  }, [key, armed]);
  return { n, startedAt };
}

/** The audio and subtitle marks the settings rows draw too: not in the shared icon set. */
export function TrackGlyph(p: { kind: "audio" | "subtitle"; size: number }) {
  return (
    <svg viewBox="0 0 24 24" width={p.size} height={p.size} aria-hidden="true">
      <MarkShapes shapes={SET_ICONS[p.kind === "audio" ? "AUDIO" : "SUBTITLE"]!} />
    </svg>
  );
}

/** The info's clock and date: 0 right top, 1 left top, 2 right bottom, above the info (Android InfoClockPlace). */
export type InfoClockPlace = 0 | 1 | 2;

/**
 * Where the info's clock stands, or null for none: it is off, or the permanent clock over the picture is already in the
 * same top corner (Android infoClockPlace). A value not known here is the right top.
 */
export function infoClockPlace(s: { infoClock: boolean; infoClockPlace: number; playerClock: boolean; clockCorner: number }): InfoClockPlace | null {
  if (!s.infoClock) return null;
  const place = s.infoClockPlace === 1 || s.infoClockPlace === 2 ? s.infoClockPlace : 0;
  return s.playerClock && place !== 2 && place === s.clockCorner ? null : place;
}

/**
 * PlayerCornerClock.kt (Settings › player clock and its look): the time top-right over the whole picture, ticking on
 * the minute. Sizes 20/26/36, weight 500/700, background none (a soft shadow) / black / white (dark digits) / SkMate
 * blue at 0/25/50/75 % transparency, hanging from the top edge; digits white / #FFD54F / #8CC8FF.
 */
export function CornerClock(p: { size: number; weight: number; bg: number; color: number; alpha: number; corner?: number }) {
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    let id: ReturnType<typeof setTimeout>;
    const step = () => { setNow(Date.now()); id = setTimeout(step, 60_000 - (Date.now() % 60_000)); };
    id = setTimeout(step, 60_000 - (Date.now() % 60_000));
    return () => clearTimeout(id);
  }, []);
  const bg = p.bg >= 0 && p.bg <= 3 ? p.bg : 1;
  const opaque = 1 - ([0, 25, 50, 75][p.alpha] ?? 25) / 100;
  const fill = bg === 0 ? null : bg === 2 ? `rgba(255, 255, 255, ${opaque})` : bg === 3 ? `rgba(var(--st-blue-rgb), ${opaque})` : `rgba(0, 0, 0, ${opaque})`;
  const ink = bg === 2 ? "#15181c" : (["#ffffff", "#ffd54f", "#8cc8ff"][p.color] ?? "#ffffff");
  const style = {
    fontSize: `${[20, 26, 36][p.size] ?? 26}px`, fontWeight: p.weight === 0 ? 500 : 700, color: ink,
    ...(fill ? { background: fill } : { textShadow: "0 0 8px rgba(0, 0, 0, .45)" }),
  };
  return <div class={`pv-clock${fill ? " plate" : ""}${p.corner === 1 || p.corner === 3 ? " left" : ""}${(p.corner ?? 0) >= 2 ? " bottom" : ""}`} style={style} aria-hidden="true">{clock(now)}</div>;
}

/* ---------- Dialogs (PlayerHudDialogs.kt): a 640-wide StagePopup list, a check on the chosen row ---------- */

export type Aspect = ZoomMode;

/** The six zoom modes' names (OwnTVPlayer.kt ZoomMode labels). */
export const ZOOM_LABELS: Record<ZoomMode, Key> = {
  fit: "sa_player_zoom_fit_screen", crop: "sa_player_zoom_fill_crop", "135": "zoom135", stretch: "sa_player_zoom_stretch",
  original: "sa_player_zoom_original", "16_9": "sa_player_zoom_force_16_9", "4_3": "sa_player_zoom_force_4_3", "2_39": "sa_player_zoom_force_2_39",
};

/** Zoom (PlayerHudDialogs.kt ZoomDialog): the six modes in Android's order, the current one ticked and focused. */
export function AspectDialog(p: { value: Aspect; onPick: (a: Aspect) => void; onClose: () => void }) {
  useEffect(() => { setTimeout(() => (document.querySelector<HTMLElement>(`[data-focus="za-${p.value}"]`))?.focus(), 30); }, []);
  return (
    <Popup title={t("tbZoom")} width={640} onClose={p.onClose}>
      {ZOOM_MODES.map((v) => <Option key={v} id={`za-${v}`} title={t(ZOOM_LABELS[v])} checked={v === p.value} onClick={() => p.onPick(v)} />)}
    </Popup>
  );
}

/**
 * The <video> style of a zoom mode: `object-fit` and, for Fill/Crop, 1:1 and the forced shapes, one static scale.
 * Measured only when the mode, the picture's size or the window changes (never per frame, no layout of its own).
 */
/** A window seldom has the shape of the picture: thin bands (a sixteenth of the side at most) go under its edges. */
const EDGE = 1.125;
export function edgeZoom(video: { w: number; h: number }, box: { w: number; h: number }): number {
  if (!(video.w > 0 && video.h > 0 && box.w > 0 && box.h > 0)) return 1;
  const by = (box.w * video.h) / (box.h * video.w), k = Math.max(by, 1 / by);
  return k > 1.001 && k <= EDGE ? Math.ceil(k * 1000) / 1000 : 1;
}

/**
 * The video's look for [mode]. A look that only makes the picture smaller (16:9, 4:3, 2.39:1 on a wider or taller
 * stream) is the element's own box, centred, not a CSS transform: a TV draws a 4K or native picture on a hardware plane
 * placed by the element's box, which ignores transforms, so 2.39:1 changed nothing there (Tizen 10, #1670). Growing
 * looks (crop, original) stay a transform.
 */
export function useZoomStyle(video: { current: HTMLVideoElement | null }, mode: ZoomMode, edges = false): { objectFit: "contain" | "fill"; transform?: string; left?: string; top?: string; width?: string; height?: string } {
  const [size, setSize] = useState<{ w: number; h: number } | null>(null);
  const [win, setWin] = useState(0);
  useEffect(() => {
    const el = video.current;
    if (!el) return;
    const read = () => {
      const w = el.videoWidth, h = el.videoHeight;
      setSize((cur) => (w > 0 && h > 0 ? (cur && cur.w === w && cur.h === h ? cur : { w, h }) : null));
    };
    const onWin = () => setWin((n) => n + 1);
    ["loadedmetadata", "resize", "emptied"].forEach((e) => el.addEventListener(e, read));
    window.addEventListener("resize", onWin);
    read();
    return () => { ["loadedmetadata", "resize", "emptied"].forEach((e) => el.removeEventListener(e, read)); window.removeEventListener("resize", onWin); };
  }, []);
  return useMemo(() => {
    if (mode === "fit") {
      const host = edges && desktop() ? video.current?.parentElement : null;
      const k = host && size ? edgeZoom(size, { w: host.offsetWidth, h: host.offsetHeight }) : 1;
      return k > 1 ? { objectFit: "contain", transform: `scale(${k})` } : { objectFit: "contain" };
    }
    if (mode === "stretch") return { objectFit: "fill" };
    // The full-screen box is the player's own (the element may still sit in the docked corner while this runs).
    const host = video.current?.parentElement;
    if (!host) return { objectFit: "contain" };
    const box = { w: host.offsetWidth, h: host.offsetHeight };
    const devicePerCss = box.w > 0 ? (host.getBoundingClientRect().width / box.w) * (window.devicePixelRatio || 1) : 1;
    const look = zoomLook(mode, size, box, devicePerCss);
    const transform = zoomTransform(look);
    if (transform === "none") return { objectFit: look.objectFit };
    if (look.scaleX <= 1 && look.scaleY <= 1) {
      const w = box.w * look.scaleX, h = box.h * look.scaleY;
      const px = (n: number) => `${Math.round(n * 100) / 100}px`;
      return { objectFit: look.objectFit, left: px((box.w - w) / 2), top: px((box.h - h) / 2), width: px(w), height: px(h) };
    }
    return { objectFit: look.objectFit, transform };
  }, [mode, size?.w, size?.h, win, edges]);
}

/** TrackOptionText.kt displayLabel: the stream's label, else the language's name, else "Audio N" / "Subtitle N". */
export function trackLabel(x: TrackOption, kind: "audio" | "subtitle", index: number): string {
  const label = x.label.trim();
  if (kind === "audio") {
    // The language first, in the app's words, and what the stream adds to it (#6017): "Русский, Дубляж".
    const said = trackLanguage(x), lang = said ? languageName(said.length > 3 || said.length < 2 ? x.lang : said) : "";
    const more = !onlyLanguage(label);
    if (!lang) return more ? label : t("pfAudioN", { n: index + 1 });
    return !more ? lang : label.toLowerCase().indexOf(lang.toLowerCase()) >= 0 ? label : `${lang}, ${label}`;
  }
  // "3" (a track with nothing but its place) and "rus" (its code in the place of a name) say less than what follows.
  const bare = /^\d+$/.test(label) || (label !== "" && label.toLowerCase() === x.lang.trim().toLowerCase());
  return (bare ? "" : label) || languageName(saidLanguage(x.lang)) || t("pfSubtitleN", { n: index + 1 });
}

/** The names of a whole list. Alike: subtitles by the language, sound by the codec where every one has its own, else by a number (#6017). */
export function trackLabels(list: readonly TrackOption[], kind: "audio" | "subtitle"): string[] {
  const plain = list.map((x, i) => trackLabel(x, kind, i));
  const alike = (names: readonly string[], i: number) => names.map((n, j) => (n === names[i] ? j : -1)).filter((j) => j >= 0);
  const told = plain.map((n, i) => {
    const group = alike(plain, i);
    if (group.length < 2) return n;
    if (kind === "subtitle") { const lang = languageName(saidLanguage((list[i] as TrackOption).lang)); return lang && lang !== n ? `${lang}, ${n}` : n; }
    const codecs = group.map((j) => soundCodecName(list[j]?.codec));
    return codecs.every((c, j) => c !== "" && codecs.indexOf(c) === j) ? `${n}, ${soundCodecName(list[i]?.codec)}` : n;
  });
  return told.map((n, i) => { const group = alike(told, i); return group.length > 1 ? `${n} ${group.indexOf(i) + 1}` : n; });
}

/**
 * Audio / Subtitles (PlayerHudDialogs.kt TrackDialog): a 640-wide list, the chosen track ticked. Subtitles begin with
 * Off. Focus starts on the chosen track, else Off, else the first. No track at all: one quiet line.
 */
export function TrackDialog(p: {
  kind: "audio" | "subtitle"; tracks: readonly TrackOption[]; onPick: (x: TrackOption | null) => void; onClose: () => void;
}) {
  const offRow = p.kind === "subtitle";
  const chosen = p.tracks.findIndex((x) => x.selected);
  const names = trackLabels(p.tracks, p.kind);
  useEffect(() => {
    const id = chosen >= 0 ? `trk-${chosen}` : offRow ? "trk-off" : "trk-0";
    setTimeout(() => (document.querySelector<HTMLElement>(`[data-focus="${id}"]`))?.focus(), 30);
  }, []);
  return (
    <Popup title={t(p.kind === "audio" ? "pfAudioTrack" : "pfSubtitlesTitle")} width={640} onClose={p.onClose}>
      {p.tracks.length === 0 && !offRow ? <div class="pv-no-tracks">{t("pfNoTracks")}</div> : null}
      {offRow ? <Option id="trk-off" title={t("tbOff")} checked={chosen < 0} onClick={() => p.onPick(null)} /> : null}
      {p.tracks.map((x, i) => <Option key={x.id} id={`trk-${i}`} title={names[i] as string} checked={x.selected} onClick={() => p.onPick(x)} />)}
    </Popup>
  );
}

export const SLEEP_MINUTES = [15, 30, 45, 60, 90];

/** Sleep timer: off (while one runs), 15–90 minutes, the end of the programme (or film) when it is known. */
export function SleepDialog(p: { leftMs: number | null; endLabel?: string | null; onPick: (minutes: number | "end" | null) => void; onClose: () => void }) {
  useEffect(() => { setTimeout(() => (document.querySelector<HTMLElement>("[data-focus^=\"sl-\"]"))?.focus(), 30); }, []);
  const title = p.leftMs !== null ? t("tbSleepLeft", { t: t("tbMinutes", { n: Math.max(1, Math.ceil(p.leftMs / 60_000)) }) }) : t("tbSleep");
  return (
    <Popup title={title} width={640} onClose={p.onClose}>
      {p.leftMs !== null ? <Option id="sl-off" title={t("tbOff")} onClick={() => p.onPick(null)} /> : null}
      {SLEEP_MINUTES.map((m) => <Option key={m} id={`sl-${m}`} title={t("tbMinutes", { n: m })} onClick={() => p.onPick(m)} />)}
      {p.endLabel ? <Option id="sl-end" title={p.endLabel} onClick={() => p.onPick("end")} /> : null}
    </Popup>
  );
}
