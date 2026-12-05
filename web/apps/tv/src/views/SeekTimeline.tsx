import { ProgrammePoster } from "./ProgrammeArt";
import { Title } from "./ChannelRow";

const HAS_POINTER = typeof window !== "undefined" && typeof (window as { PointerEvent?: unknown }).PointerEvent === "function";

/** What the dot is on while it moves: the programme there, its poster once known, and how far the run went. */
export interface SeekPeek {
  title: string;
  range: string;
  counter: string;
  posterUrl?: string | null;
}

/**
 * The player's timeline (TvBoxPlayerInfo's bar): the track, the dot and, while seeking, a mark where each programme
 * starts and a card over the dot with the programme it is on (its poster, its time, how far the run went). Only
 * draws: where the dot is and what the marks are is the player's business (archiveSeek.ts).
 */
export function SeekTimeline(p: {
  dot: number;
  marks: readonly number[];
  seeking: boolean;
  behind: boolean;
  touchable: boolean;
  dragging: boolean;
  peek: SeekPeek | null;
  /** The plain counter, when there is no programme to show a card for. */
  counter: string | null;
  onPointerDown: (e: PointerEvent) => void;
  onPointerMove: (e: PointerEvent) => void;
  onPointerUp: (e: PointerEvent) => void;
  onPointerCancel: () => void;
}) {
  const pct = `${(p.dot * 100).toFixed(2)}%`;
  // An LG magic remote or a mouse on an old TV engine without pointer events (webOS 3–4, Tizen 2.4–4) sends mouse
  // events only: the same handlers take them, so a click on the bar seeks there on every TV.
  const hands = HAS_POINTER
    ? { onPointerDown: p.onPointerDown, onPointerMove: p.onPointerMove, onPointerUp: p.onPointerUp, onPointerCancel: p.onPointerCancel }
    : { onMouseDown: p.onPointerDown as unknown as (e: MouseEvent) => void, onMouseMove: p.onPointerMove as unknown as (e: MouseEvent) => void,
        onMouseUp: p.onPointerUp as unknown as (e: MouseEvent) => void, onMouseLeave: p.onPointerCancel };
  // Kept inside the bar at both ends: the box moves its own share of its width the way the dot moves along the bar.
  const hang = { left: pct, transform: `translateX(-${pct})` };
  return (
    <div class={`tb-time${p.seeking ? " seeking" : ""}${p.touchable ? " touchable" : ""}${p.dragging ? " dragging" : ""}`}
      data-focus={p.seeking ? "tp-bar" : undefined} tabIndex={p.seeking ? -1 : undefined}
      {...hands}>
      <div class="tb-track"><i style={{ width: pct }} /></div>
      {p.marks.map((m) => <span class="tb-mark" key={m.toFixed(4)} style={{ left: `${(m * 100).toFixed(2)}%` }} />)}
      <div class={`tb-dot${p.behind ? " behind" : ""}`} style={{ left: pct }} />
      {p.peek ? (
        <div class="tb-peek" style={hang}>
          {p.peek.posterUrl ? <ProgrammePoster url={p.peek.posterUrl} width={84} class="tb-peek-art" /> : null}
          <div class="tb-peek-text">
            <div class="tb-peek-title"><Title text={p.peek.title} /></div>
            <div class="tb-peek-range">{p.peek.range}</div>
            <div class="tb-peek-counter">{p.peek.counter}</div>
          </div>
        </div>
      ) : p.counter ? <div class="tb-counter" style={hang}>{p.counter}</div> : null}
    </div>
  );
}
