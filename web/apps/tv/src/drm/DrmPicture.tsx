import { earlierArchiveUrls, flussonicCopies, flussonicRecordingUrl, pickMirrors, timeshiftPhpAlternate, type Channel } from "@skmate/core";
import type { DrmBox } from "@skmate/drm";
import type { Programme } from "@skmate/epg";
import { pictureMoved, ZOOM_MODES, type ZoomMode } from "@skmate/player";
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { t } from "../i18n";
import { detectPlatform } from "../platform";
import { keepArchivePlace, SCRUB_FROM } from "../state/archiveResume";
import { channelKey } from "../state/favorites";
import { channelZoom, keepChannelZoom } from "../state/channelZoom";
import { historyKey } from "../state/history";
import type { Settings } from "../state/settings";
import { playerFor } from "../state/soundPlayer";
import { usePlayback } from "../state/usePlayback";
import { warmNext, warmOnly } from "../state/warmNext";
import { openedAt, pieceAfter } from "../views/archiveSeek";
import { REASON_TEXT, trackLabels, useZoomStyle, ZOOM_LABELS } from "../views/PlayerChrome";
import { loadWords } from "../views/loadWords";
import type { Picture } from "./webHost";

interface Props {
  channel: Channel;
  next: Channel | null;
  catalog: readonly Channel[];
  archive: { programme: Programme; url: string } | null;
  settings: Settings;
  playlistId: string;
  box: DrmBox | null;
  /** The app reads the picture from here. */
  put: { current: Picture | null };
  changed: () => void;
  /** The archive of this channel from a moment; false when there is none. */
  openAt: (at: number) => boolean;
}

const LONG_PAUSE_MS = 15_000;
const onTv = (): boolean => { const p = detectPlatform(); return p === "tizen" || p === "webos"; };

/** The copies of a recording's address to try when it does not open, as the app's own player has them (PlayerView). */
function useCopies(channel: Channel, catalog: readonly Channel[], archive: Props["archive"]): { target: Channel; mirrors: Channel[] } {
  return useMemo(() => {
    if (!archive) return { target: channel, mirrors: pickMirrors(channel, catalog) as Channel[] };
    const as = (url: string): Channel => ({ ...channel, url });
    const end = archive.programme.stop + (channel.catchupCorrectionMin ?? 0) * 60_000;
    const closed = onTv() ? flussonicRecordingUrl(archive.url, channel.url, end) : null;
    const php = timeshiftPhpAlternate(archive.url);
    return { target: as(closed ?? archive.url), mirrors: [...(closed ? [as(archive.url)] : []), ...flussonicCopies(archive.url, channel.url, end, onTv()).map(as), ...(php ? [as(php)] : []), ...earlierArchiveUrls(archive.url).map(as)] };
  }, [channel, catalog, archive?.url]);
}

/** The video of the DRM design: the app's own playback (engines, copies, restarts), with nothing drawn over it. */
export function DrmPicture(p: Props) {
  const { channel, archive, settings } = p;
  const video = useRef<HTMLVideoElement>(null);
  const { target, mirrors } = useCopies(channel, p.catalog, archive);
  const key = channelKey(channel);
  const from = archive ? SCRUB_FROM.get(archive.url) ?? openedAt(archive.url, archive.programme.start) : 0;
  const openAt = useRef(p.openAt);
  openAt.current = p.openAt;
  const play = usePlayback(video, target, {
    userAgent: settings.userAgent, engine: playerFor(key, !archive) ?? settings.engine, openTimeoutMs: settings.openTimeout * 1000, autoRestart: settings.autoRestart,
    bufferSeconds: archive ? settings.vodBuffer : settings.buffer,
    tuneBudgetMs: archive ? 0 : Math.max(0, settings.tuneTimeoutPerPlaylist[p.playlistId] ?? settings.tuneTimeout) * 1000,
    log: settings.playbackLog, trackKey: key, explain: true, live: !archive, small: p.box !== null, keeps: true,
    onLostPlace: (s) => { openAt.current(from + s * 1000); },
  }, mirrors);
  const [zoom, setZoom] = useState<ZoomMode>("fit");
  useEffect(() => { setZoom(channelZoom(channel, settings)); }, [historyKey(channel), settings.zoomMode, settings.aspect]);
  const look = useZoomStyle(video, p.box ? "fit" : zoom);
  const [size, setSize] = useState("");
  useEffect(() => {
    const el = video.current;
    if (!el) return;
    const read = (): void => setSize(el.videoWidth > 0 ? `${el.videoWidth}x${el.videoHeight}` : "");
    const on = ["loadedmetadata", "resize", "emptied"];
    on.forEach((e) => el.addEventListener(e, read));
    return () => on.forEach((e) => el.removeEventListener(e, read));
  }, []);
  // How far behind the broadcast a pause has left the picture.
  const behind = useRef(0);
  const pausedAt = useRef(0);
  useEffect(() => { behind.current = 0; pausedAt.current = 0; }, [channel.id, archive?.url]);
  const now = useRef(play);
  now.current = play;

  p.put.current = {
    play: {
      phase: play.state, id: channel.id, paused: play.paused, size,
      archive: archive ? { start: archive.programme.start, stop: archive.programme.stop, title: archive.programme.title, archive: true } : null,
      error: play.state === "failed" && play.reason ? (play.reason === "library" ? loadWords().player : t(REASON_TEXT[play.reason])) : undefined,
    },
    url: archive ? archive.url : null,
    moment: () => (archive ? from + (video.current?.currentTime ?? 0) * 1000 : pausedAt.current > 0 ? pausedAt.current : Date.now() - behind.current),
    wind(to) {
      const el = video.current;
      const s = Math.max(0, (to - from) / 1000);
      if (!el || !archive) return false;
      for (let i = 0; i < el.seekable.length; i++) if (s >= el.seekable.start(i) && s <= el.seekable.end(i)) { el.currentTime = s; return true; }
      return false;
    },
    pause(on) {
      if (now.current.paused === on) return;
      if (on) pausedAt.current = Date.now() - behind.current;
      else if (pausedAt.current > 0) {
        // A live picture that stood long is gone from the stream: the archive goes on from there (as in the app's player).
        const at = pausedAt.current, el = video.current;
        if (!archive && Date.now() - at > LONG_PAUSE_MS && (channel.catchupDays ?? 0) > 0 && !(el && el.seekable.length > 0) && openAt.current(at)) return;
        behind.current = Date.now() - at;
        pausedAt.current = 0;
      }
      now.current.togglePause();
    },
    restart: () => { behind.current = 0; pausedAt.current = 0; now.current.retry(true); },
    zoom() {
      const z = ZOOM_MODES[(ZOOM_MODES.indexOf(zoom) + 1) % ZOOM_MODES.length] as ZoomMode;
      setZoom(z);
      keepChannelZoom(channel, z);
      return t(ZOOM_LABELS[z]);
    },
    tracks: (kind) => {
      const list = kind === "audio" ? now.current.tracks.audio : now.current.tracks.subs, names = trackLabels(list, kind === "audio" ? "audio" : "subtitle");
      return list.map((x, i) => ({ id: String(x.id), label: names[i] as string, on: x.selected }));
    },
    pickTrack(kind, id) {
      const list = kind === "audio" ? now.current.tracks.audio : now.current.tracks.subs;
      const track = list.filter((x) => String(x.id) === id)[0] ?? null;
      if (kind === "subs") now.current.selectSubtitle(track); else if (track) now.current.selectAudio(track);
    },
  };
  useEffect(() => p.changed(), [channel.id, archive?.url, play.state, play.paused, play.reason, size]);
  useEffect(() => () => { p.put.current = null; p.changed(); }, []);
  useEffect(() => {
    if (!archive) return;
    const id = setInterval(() => { if (now.current.state === "playing" && video.current) keepArchivePlace(channel.id, from + video.current.currentTime * 1000); }, 30_000);
    return () => clearInterval(id);
  }, [channel.id, archive?.url]);
  // A piece of the archive ran out: the next one, from where it ended.
  useEffect(() => {
    const el = video.current;
    if (!el || !archive) return;
    const ended = (): void => { openAt.current(pieceAfter(from + el.currentTime * 1000, archive.programme.stop)); };
    el.addEventListener("ended", ended);
    return () => el.removeEventListener("ended", ended);
  }, [channel.id, archive?.url]);
  // The next channel made ready while this one plays, as in the app's player.
  useEffect(() => { warmOnly(target.url); return () => warmOnly(null); }, [target.url]);
  useEffect(() => (play.state === "playing" && !archive && p.next ? warmNext(p.next, channel, settings.engine) : undefined), [play.state, p.next?.id, channel.id, archive?.url]);

  const b = p.box;
  // Into its window and out of it: the TV's plane follows with the same draw, not at its next look.
  useLayoutEffect(() => { pictureMoved(); }, [b?.x, b?.y, b?.w, b?.h]);
  const place = b ? { left: `${b.x}px`, top: `${b.y}px`, width: `${b.w}px`, height: `${b.h}px` } : { left: "0", top: "0", width: "100%", height: "100%" };
  return (
    <div style={{ position: "fixed", overflow: "hidden", zIndex: 50, ...place }}>
      <video ref={video} playsInline style={{ position: "absolute", left: 0, top: 0, width: "100%", height: "100%", ...look }} />
    </div>
  );
}
