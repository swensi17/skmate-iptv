import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { clipGrow } from "../state/clipBars";
import { desktop } from "../state/desktop";
import { tubeClosed } from "../state/rutube";

const HOST = "https://www.youtube-nocookie.com";
/** A page only passed through loads nothing. */
const SETTLE_MS = 1_200;
/** The name of the clip lies over its first seconds: it is shown after them. */
const LEAD_S = 3.2;
/** After a stop YouTube keeps its pause sign in the middle for some three seconds. */
const AGAIN_S = 4;
/** The first seconds come small and grow sharp: so long the still waits for a sharp picture. */
const SHARP_MS = 14_000;
/** Closed or silent here: the still stays. */
const GIVE_UP_MS = 12_000;
/** YouTube lays cards with other clips over the last seconds: the trailer leaves before them. */
const CARDS_S = 21;
const SHARP = ["hd720", "hd1080", "hd1440", "hd2160", "highres"];
/** The player's own width, in the pixels of the screen: a full HD picture, never more; on a TV's one decoder 720 lines. */
const widest = (): number => (desktop() ? 1728 : 1280);

interface Info { playerState?: number; currentTime?: number; duration?: number; playbackQuality?: string }

/** Where a clip of [duration] seconds is left: before the cards, but not before most of it was seen. */
export const leaveAt = (duration: number): number => (duration > 0 ? Math.max(duration * 0.7, duration - CARDS_S) : Infinity);

/**
 * The film's trailer behind its page, without sound, in YouTube's own player. Shown only while it runs and is sharp, so
 * nothing of YouTube's is ever seen over the page; it stands still while the page is read further down or the window is
 * hidden, and is taken away before its end.
 */
export function FilmTrailer(p: { keys: readonly string[]; hold: boolean }) {
  const [n, setN] = useState(-1);
  const [on, setOn] = useState(false);
  const [grow, setGrow] = useState<{ key: string; by: number } | null>(null);
  const [fit, setFit] = useState(1);
  const box = useRef<HTMLDivElement>(null);
  const frame = useRef<HTMLIFrameElement>(null);
  const width = Math.round(widest() / Math.max(1, window.devicePixelRatio || 1)), height = Math.round((width * 9) / 16);
  const say = (o: object) => frame.current?.contentWindow?.postMessage(JSON.stringify({ ...o, id: 1, channel: "widget" }), HOST);
  const tell = (func: string, args: unknown[] = []) => say({ event: "command", func, args });
  useEffect(() => { if (tubeClosed()) return; const id = setTimeout(() => setN(0), SETTLE_MS); return () => clearTimeout(id); }, []);
  const key = p.keys[n];
  const ready = !!key && grow?.key === key;
  useEffect(() => {
    if (!key) return;
    let live = true;
    void clipGrow(key).then((by) => { if (live) setGrow({ key, by }); });
    return () => { live = false; };
  }, [key]);
  // The picture covers the page whatever the window's shape.
  useLayoutEffect(() => {
    const el = box.current;
    if (!el) return;
    const measure = () => setFit(Math.max(el.clientWidth / width, el.clientHeight / height));
    measure();
    const seen = new ResizeObserver(measure);
    seen.observe(el);
    return () => seen.disconnect();
  }, [ready, width]);
  useEffect(() => {
    if (!ready) return;
    setOn(false);
    const next = () => { setOn(false); setN((i) => i + 1); };
    const gone = () => { setOn(false); setTimeout(() => setN(p.keys.length), 800); };
    let late = setTimeout(next, GIVE_UP_MS), heard = false, over = false;
    let state = -1, from = 0, at = 0, ends = Infinity, sharp = false, shown = false;
    const hear = (e: MessageEvent) => {
      if (over || e.source !== frame.current?.contentWindow || typeof e.data !== "string") return;
      let d: { event?: string; info?: Info | number | null };
      try { d = JSON.parse(e.data); } catch { return; }
      if (d.event === "onError") { over = true; clearTimeout(late); next(); return; }
      const info = d.info && typeof d.info === "object" ? d.info : null;
      if (!info) return;
      if (typeof info.currentTime === "number") at = info.currentTime;
      if (info.duration) ends = leaveAt(info.duration);
      if (info.playbackQuality) sharp = SHARP.indexOf(info.playbackQuality) >= 0;
      if (info.playerState !== undefined && info.playerState !== state) {
        state = info.playerState;
        if (state === 1) {
          from = at;
          if (!heard) { heard = true; clearTimeout(late); late = setTimeout(() => { if (!shown && !sharp) { over = true; next(); } }, SHARP_MS); }
        } else setOn(false);
      }
      if (state === 0 || at >= ends) { over = true; clearTimeout(late); gone(); return; }
      if (state === 1 && (sharp || shown) && at >= LEAD_S && at - from >= (shown ? AGAIN_S : LEAD_S)) { shown = true; setOn(true); }
    };
    window.addEventListener("message", hear);
    return () => { clearTimeout(late); window.removeEventListener("message", hear); };
  }, [key, ready]);
  useEffect(() => {
    if (!ready) return;
    const look = () => tell(p.hold || document.hidden ? "pauseVideo" : "playVideo");
    look();
    document.addEventListener("visibilitychange", look);
    return () => document.removeEventListener("visibilitychange", look);
  }, [key, ready, p.hold]);
  const runs = !!key && ready && on && !p.hold;
  // The still leaves while the clip runs; said on the parent, which an older engine cannot ask by `:has`.
  useLayoutEffect(() => {
    const art = box.current?.parentElement;
    if (!art || !runs) return;
    art.classList.add("running");
    return () => art.classList.remove("running");
  }, [runs]);
  if (!key || !ready) return null;
  const ask = `autoplay=1&mute=1&controls=0&playsinline=1&rel=0&iv_load_policy=3&disablekb=1&fs=0&enablejsapi=1&origin=${encodeURIComponent(location.origin)}`;
  return (
    <div class={`film-clip${runs ? " on" : ""}`} ref={box}>
      <iframe key={key} ref={frame} src={`${HOST}/embed/${key}?${ask}`} allow="autoplay; encrypted-media" referrerpolicy="strict-origin-when-cross-origin" tabIndex={-1} title=""
        style={{ width: `${width}px`, height: `${height}px`, transform: `translate(-50%, -50%) scale(${Math.round(fit * (grow?.by ?? 1) * 1000) / 1000})` }}
        onLoad={() => { say({ event: "listening" }); tell("addEventListener", ["onError"]); }} />
    </div>
  );
}
