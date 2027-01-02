import { Title } from "./ChannelRow";
import { RunName } from "./RunName";
import { useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { flussonicCopies, flussonicRecordingUrl, type Channel } from "@skmate/core";
import type { LeftArchive } from "../state/leftArchive";
import { OLD_TV } from "../platform/oldTv";
import type { Programme } from "@skmate/epg";
import { Icon, Mark } from "@skmate/ui";
import { pictureMoved } from "@skmate/player";
import { t } from "../i18n";
import { Spinner } from "./Spinner";
import type { Settings } from "../state/settings";
import { canTake, dress } from "../state/handOver";
import { SCRUB_FROM } from "../state/archiveResume";
import { usePlayback } from "../state/usePlayback";
import { useLongLoading } from "../state/useLongLoading";
import { GuideContext } from "../state/GuideContext";
import { clock } from "../time";
import { timeLeftText } from "./Left";
import { ProgDetails, Ratings, splitRatings } from "./ProgrammeArt";
import { ChannelLogo } from "./ChannelLogo";
import { StageIcon } from "./GroupIcon";
import { detectPlatform } from "../platform";

/** "On air" as a mark: a dot with waves on both sides.
 */
const ON_AIR = [
  { cx: 12, cy: 12, r: 2.5, full: 1 },
  { d: "M8 8a5.7 5.7 0 0 0 0 8M16 8a5.7 5.7 0 0 1 0 8", line: 1.8 },
  { d: "M5 5a10 10 0 0 0 0 14M19 5a10 10 0 0 1 0 14", line: 1.8 },
];

/**
 * On a TV the preview opens only once the cursor has rested this long on one channel (on top of the list's own
 * dwell), and closes at once when the cursor moves: a TV has one hardware decoder, and a preview still opening when
 * a channel is started full screen would keep it from the player.
 */
const TV_REST_MS = detectPlatform() === "browser" ? 0 : 800;
/**
 * Tizen 2.4 draws the picture over whatever lies on it: under the settings (#3394), and just the same under a channel's
 * menu, a question or a programme's window. Whatever opened it, it takes the focus: the picture is let go meanwhile.
 */
const PICTURE_ON_TOP = OLD_TV && detectPlatform() === "tizen";
function useWindowOver(): boolean {
  const [over, setOver] = useState(false);
  useEffect(() => {
    if (!PICTURE_ON_TOP) return;
    const look = () => setOver(!!document.querySelector("[data-modal]"));
    const soon = () => { setTimeout(look, 0); };
    document.addEventListener("focusin", soon);
    return () => document.removeEventListener("focusin", soon);
  }, []);
  return over;
}

/** Room kept above and below the focused line when the pane scrolls to it. */
const PANE_EDGE = 40;
/** The text skeleton stands while a new channel's programme is looked up (LiveStage.kt: 1500 ms). */
const TEXT_WAIT_MS = 1500;
/** Next, later and more, the whole pane scrolling (2.5.6, LiveStage.kt TV_BOX_MORE_ROWS). */
const SCHEDULE_MAX = 14;

/**
 * The stage beside the channel list (Android LiveStage.kt LiveStagePane, TV-box look): the muted preview on a 16:9
 * card (radius 28) with the "ЭФИР" fact and the channel in its lower corner; under it the programme on air (42/800,
 * two lines), its time, progress and time left, the synopsis, then next and later as a short list (▶ from the list
 * enters it, ◀ goes back, OK opens the programme).
 *
 * [channel] is the channel the cursor has rested on (the list's dwell); [away] says the cursor has moved to another
 * row since: the picture plays only while it has not (the TV's single decoder, see TV_REST_MS).
 */
export function PreviewPane(p: {
  channel: Channel | null; away: boolean; settings: Settings;
  /** The recording the player was left in: on its own channel it plays on here, and its programme is the one told of. */
  left?: LeftArchive | null;
  /** How far it has played on (wall clock). */
  onLeftAt?: (at: number) => void;
  /** The preview does not follow the cursor: this channel's picture plays in the window all the same (the viewer opened it). */
  pinned?: boolean;
  /** The channel's number as the list shows it. */
  number?: number;
  /** ◀ from the schedule: back to the channel's row. */
  onBack?: () => void;
  /** OK on a programme of the schedule. */
  onProgramme?: (c: Channel, programme: Programme) => void;
  /** Compact only: a button that opens the channel's whole guide and archive (a finger has no ▶ key). */
  onGuide?: () => void;
  /** The programme the remote is on in the programme column: shown in place of what is on now. */
  prog?: Programme | null;
  /** The channel [prog] is of, when the picture is another one's: its description is read by it (#4860). */
  progOf?: Channel | null;
  /** ◀ from the card: back to the programme (or the list). */
  onCardLeave?: () => void;
}) {
  const { channel, away, settings } = p;
  const { data, now } = useContext(GuideContext);
  const over = useWindowOver();
  const nn = channel ? data.nowNext(channel.id, now) : null;
  // A recording that does not open here gives way to the channel's own picture; OK still goes back into it.
  const [lost, setLost] = useState<string | null>(null);
  const recorded = p.left && channel && p.left.channel.id === channel.id && lost !== p.left.url ? p.left : null;
  const pick = p.prog && channel ? p.prog : recorded?.programme ?? null;
  const told = p.prog ? p.progOf ?? channel : channel;
  const [pickDesc, setPickDesc] = useState<string | undefined>(undefined);
  useEffect(() => {
    let live = true;
    setPickDesc(pick?.desc);
    if (pick && told) data.describe(told.id, pick).then((d) => { if (live) setPickDesc(d); });
    return () => { live = false; };
  }, [pick, told?.id]);
  // What is on now, without its description in memory: read from the stored guide, as the guide and the player do (#5365).
  const onNow = pick ? null : nn?.now ?? null;
  const [stored, setStored] = useState<{ of: string; text: string } | null>(null);
  const nowKey = channel && onNow ? `${channel.id}|${onNow.start}` : "";
  const bare = !!onNow && !onNow.desc;
  useEffect(() => {
    if (!bare || !channel || !onNow || stored?.of === nowKey) return;
    let live = true;
    const id = setTimeout(() => { void data.describe(channel.id, onNow).then((text) => { if (live && text) setStored({ of: nowKey, text }); }); }, 250);
    return () => { live = false; clearTimeout(id); };
  }, [nowKey, bare, data]);
  const nowDesc = onNow?.desc ?? (stored && stored.of === nowKey ? stored.text : undefined);
  // The stream of the preview: only for the channel the cursor is still on, after the rest; any move releases it.
  // Back from the full screen the picture is there already: no rest, it goes on in the window (state/handOver.ts).
  const [rested, setRested] = useState<string | null>(() => (channel && canTake(channel.url) ? channel.url : null));
  const cameOver = useRef(rested);
  useEffect(() => {
    if (channel && cameOver.current === channel.url) { cameOver.current = null; return; }
    cameOver.current = null;
    setRested(null);
    if (!channel) return;
    // The viewer put this channel here with OK: nothing to wait out. A run of presses is held back where it is opened (zapSettle).
    if (TV_REST_MS === 0 || p.pinned) { setRested(channel.url); return; }
    const id = setTimeout(() => setRested(channel.url), TV_REST_MS);
    return () => clearTimeout(id);
  }, [channel?.url, away]);
  const live = channel && rested === channel.url && !away && !over ? channel : null;
  const address = live && (settings.preview || p.pinned) ? (recorded ? recorded.url : live.url) : null;
  // Bars stand in for the programme for a moment after the channel changes; then "no guide" if there is none.
  const [textWait, setTextWait] = useState(true);
  useEffect(() => {
    setTextWait(true);
    const id = setTimeout(() => setTextWait(false), TEXT_WAIT_MS);
    return () => clearTimeout(id);
  }, [channel?.id]);
  const upcoming = useMemo(() => {
    if (!channel) return [];
    return data.of(channel.id).filter((x) => x.start > now).sort((a, b) => a.start - b.start).slice(0, SCHEDULE_MAX);
  }, [channel?.id, data, Math.floor(now / 60_000)]);
  const onSchedKey = (e: KeyboardEvent) => {
    const dir = e.key === "ArrowUp" || e.keyCode === 38 ? -1 : e.key === "ArrowDown" || e.keyCode === 40 ? 1 : 0;
    if (e.key === "ArrowLeft" || e.keyCode === 37) { e.preventDefault(); e.stopPropagation(); p.onBack?.(); return; }
    if (e.key === "ArrowRight" || e.keyCode === 39) { e.preventDefault(); e.stopPropagation(); return; }
    if (dir === 0) return;
    e.preventDefault(); e.stopPropagation();
    const all = Array.from((e.currentTarget as HTMLElement).querySelectorAll<HTMLElement>("[data-focus]"));
    const at = all.indexOf(document.activeElement as HTMLElement);
    all[Math.max(0, Math.min(all.length - 1, at + dir))]?.focus(); // ▼ on the last line stays there
    if (dir < 0 && at === 0 && pane.current) { pane.current.scrollTop = 0; setScrolled(false); } // back up to the card
  };
  // 2.5.6: the card, the programme and its schedule scroll as one block, so going down the schedule carries the
  // picture up and the lines get the room; a soft shade at the top while it is scrolled. The page never scrolls.
  const pane = useRef<HTMLElement>(null);
  const [scrolled, setScrolled] = useState(false);
  const reveal = (e: FocusEvent) => {
    const box = pane.current;
    const el = e.target as HTMLElement;
    if (!box) return;
    const top = el.getBoundingClientRect().top - box.getBoundingClientRect().top + box.scrollTop;
    const bottom = top + el.offsetHeight;
    if (bottom > box.scrollTop + box.clientHeight) box.scrollTop = bottom - box.clientHeight + PANE_EDGE;
    else if (top < box.scrollTop + PANE_EDGE) box.scrollTop = Math.max(0, top - PANE_EDGE);
    setScrolled(box.scrollTop > 0);
  };
  useEffect(() => { if (pane.current) pane.current.scrollTop = 0; setScrolled(false); }, [channel?.id]);

  return (
    <aside class="hp-pane" ref={pane} aria-label={t("setPreview")}>
      {scrolled ? <div class="hp-pane-fade" /> : null}
      <div class={`hp-card${channel ? "" : " empty"}`}>
        {channel ? (
          <>
            <span class="hp-logo"><ChannelLogo channel={channel} tile /></span>
            {live && address !== null ? <PreviewVideo key={address} channel={live} settings={settings} stage recording={recorded} onAt={p.onLeftAt} onLost={() => setLost(recorded?.url ?? null)} /> : null}
            <div class="hp-facts">{recorded ? <span class="hp-fact" aria-label={t("homeArchive")}><Icon name="history" size={22} /></span>
              : <span class="hp-fact" aria-label={t("homeLive")}><Mark shapes={ON_AIR} size={22} /></span>}</div>
            <div class="hp-chan">
              <ChannelLogo channel={channel} tile />
              <div class="hp-chan-text">
                {p.number !== undefined ? <div class="hp-chan-num">{p.number}</div> : null}
                <div class="hp-chan-name">{channel.name}</div>
              </div>
            </div>
          </>
        ) : (
          <div class="hp-pick">
            <StageIcon name="play_circle" size={44} />
            <div class="hp-pick-text">{t("homePickChannel")}</div>
          </div>
        )}
        <div class="hp-ring" />
      </div>
      <div class="hp-info">
        {p.onGuide && channel ? (
          <button class="st-focusable st-tool boxed hp-guide" data-focus="hp-guide" onClick={p.onGuide}>
            <StageIcon name="epg" size={20} /><span>{t("navGuide")}</span>
          </button>
        ) : null}
        {pick ? (
          <>
            <div class="hp-title"><Title text={pick.title} /></div>
            <div class="hp-details">{t("homeTimeRange", { a: clock(pick.start), b: clock(pick.stop) })}</div>
            {pickDesc ? <div class="hp-desc"><ProgDetails prefix="hp" text={pickDesc} onLeave={p.onCardLeave} /></div> : null}
          </>
        ) : null}
        {!pick && channel && !nn?.now ? (textWait ? <TextSkeleton /> : <NoGuide />) : null}
        {!pick && nn?.now ? (
          <>
            <div class="hp-title"><Title text={nn.now.title} /></div>
            <div class="hp-details">{t("homeTimeRange", { a: clock(nn.now.start), b: clock(nn.now.stop) })}</div>
            <div class="hp-left">{timeLeftText(nn.now.stop, now)}</div>
            {/* The archive by day lives behind ▶: a channel that has one says so, or nobody finds it (2.6.2). */}
            {(channel?.catchupDays ?? 0) > 0 ? <div class="hp-hint">{t("homeArchiveDays")}</div> : null}
            {nowDesc ? <div class="hp-desc"><ProgDetails prefix="hp" text={nowDesc} onLeave={p.onCardLeave} /></div> : null}
          </>
        ) : null}
        {channel && upcoming.length > 0 ? (
          <div class="hp-sched" onKeyDown={onSchedKey as unknown as (e: Event) => void} onFocusIn={reveal as unknown as (e: Event) => void}>
            {upcoming.map((x, i) => (
              <button key={x.start} class={`st-focusable hp-sched-item${i === 0 ? " next" : ""}`} data-focus={`sched-${i}`}
                onClick={() => p.onProgramme?.(channel, x)}>
                <b>{clock(x.start)}</b><RunName class="hp-sched-t" text={x.title} />
              </button>
            ))}
          </div>
        ) : null}
      </div>
    </aside>
  );
}

/** Bars standing in for the programme's title, time and synopsis while they load (still: a weak TV draws no pulse). */
function TextSkeleton() {
  return (
    <div class="hp-skel" aria-hidden="true">
      <i style={{ width: "70%", height: "40px", borderRadius: "4px" }} />
      <i style={{ width: "25%", height: "16px", borderRadius: "4px" }} />
      <i style={{ width: "100%", height: "6px", borderRadius: "3px" }} />
      <i style={{ width: "95%", height: "14px", borderRadius: "4px" }} />
      <i style={{ width: "80%", height: "14px", borderRadius: "4px" }} />
    </div>
  );
}

/** A channel with no programme guide: a short note, then three quiet bars where the programme would be (home and the player panel). */
export function NoGuide() {
  return (
    <div class="hp-skel none">
      <div class="hp-noguide">{t("homeNoGuide")}</div>
      <i style={{ width: "45%", height: "16px", borderRadius: "4px" }} />
      <i style={{ width: "100%", height: "14px", borderRadius: "4px" }} />
      <i style={{ width: "75%", height: "14px", borderRadius: "4px" }} />
    </div>
  );
}

/**
 * The preview's picture. [stage]: Android's look on the channels screen: a dark card while the channel opens (the
 * spinner over it), the picture fading in once it plays.
 */
export function PreviewVideo({ channel, settings, stage, recording, onAt, onLost }: {
  channel: Channel; settings: Settings; stage?: boolean;
  /** Plays this recording of the channel instead of the channel itself. */
  recording?: LeftArchive | null; onAt?: (at: number) => void; onLost?: () => void;
}) {
  const video = useRef<HTMLVideoElement>(null);
  // A TV gets a finished Flussonic programme as a closed recording, as in the player (its live-looking list starts at the edge).
  const [target, spare] = useMemo(() => {
    if (!recording) return [channel, []];
    const tv = detectPlatform() !== "browser", end = recording.programme.stop + (channel.catchupCorrectionMin ?? 0) * 60_000;
    const closed = tv ? flussonicRecordingUrl(recording.url, channel.url, end) : null;
    const more = flussonicCopies(recording.url, channel.url, end, tv).map((url) => ({ ...channel, url }));
    const plain = { ...channel, url: recording.url };
    return closed ? [{ ...channel, url: closed }, [plain, ...more]] : [plain, more];
  }, [channel, recording?.url]);
  const own = useRef<HTMLVideoElement | null>(null);
  // Before usePlayback puts the one that came over in its place.
  useLayoutEffect(() => { own.current = video.current; }, []);
  const passes = !recording;
  const { state, reason } = usePlayback(video, target, {
    userAgent: settings.userAgent, engine: settings.engine, bufferSeconds: 10, openTimeoutMs: settings.openTimeout * 1000, autoRestart: false, live: !recording, silent: !settings.previewAudio, small: true, takes: passes, gives: passes,
  }, spare);
  // The picture stands in a window that has just let it show: the page opens over it now, not at its next look, half a second on.
  useLayoutEffect(() => { if (state === "playing") pictureMoved(); }, [state]);
  const waits = useLongLoading(state === "loading", target.url, settings.zapSpinner);
  // The element drawn below; [video] may be one that came over, and it is to look the same.
  useLayoutEffect(() => { const el = video.current, mine = own.current; if (el && mine && el !== mine) dress(el, mine); });
  useEffect(() => { if (recording && state === "failed") onLost?.(); }, [state]);
  useEffect(() => {
    if (!recording) return;
    const id = setInterval(() => { const el = video.current; if (el && !el.paused && el.currentTime > 0) onAt?.((SCRUB_FROM.get(recording.url) ?? recording.at) + el.currentTime * 1000); }, 2000);
    return () => clearInterval(id);
  }, [recording?.url]);
  // Settings › Preview sound (Android livePreviewAudio): the preview is heard; turning it off mutes the one playing now.
  // A desktop browser refuses sound before the first key press (the stream would hang for the engine's whole
  // timeout): until then it stays muted. A TV has no such rule and no `userActivation` (Chromium 63).
  const activation = typeof navigator !== "undefined" ? (navigator as unknown as { userActivation?: { hasBeenActive: boolean } }).userActivation : undefined;
  const muted = !settings.previewAudio || (activation !== undefined && !activation.hasBeenActive);
  useEffect(() => { if (video.current) video.current.muted = muted; }, [muted]);
  if (stage) {
    return (
      <>
        {state !== "failed" ? <div class={`hp-skeleton${state === "playing" ? " gone" : ""}`} /> : null}
        <video poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" ref={video} class={`pv hp-video${state === "playing" ? " on" : ""}`} muted={muted} autoplay playsInline style={{ objectFit: "cover" }} />
        {waits ? <Spinner class="hp-spin on" /> : null}
        {state === "failed" && reason === "mixed" ? <div class="hp-blocked">{t("plReasonMixed")}</div> : null}
      </>
    );
  }
  return (
    <>
      <video poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" ref={video} class="pv" muted={muted} autoplay playsInline style={{ objectFit: "cover" }} />
      {waits ? <Spinner class="small" /> : null}
      {state === "failed" ? <div class="preview-empty"><Icon name="warning" size={56} /></div> : null}
    </>
  );
}

/** A description with its ratings taken out of the text and shown under it, coloured (Кинопоиск 5,7). */
function RatedText({ text, class: cls }: { text: string; class: string }) {
  const { rest, ratings } = splitRatings(text);
  return <div class={cls}>{rest}<Ratings list={ratings} /></div>;
}
