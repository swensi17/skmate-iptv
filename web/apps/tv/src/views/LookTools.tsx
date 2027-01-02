import { useLayoutEffect, useState } from "preact/hooks";
import { t } from "../i18n";
import { type Look, looksFor } from "../state/guideLook";
import { bubbleAt, bubbleFrom, bubbleSeen, bubbleShift } from "../state/lookBubble";
import "./look.css";

/** Solid marks on a grid of 24 (x, y, width, height, radius), the same as on Android: tiles, rows, columns, programmes by the hours. */
type Bar = readonly [number, number, number, number, number];
const MARK: Record<Look, readonly Bar[]> = {
  tiles: [[3, 3, 8, 8, 2], [13, 3, 8, 8, 2], [3, 13, 8, 8, 2], [13, 13, 8, 8, 2]],
  list: [[3, 4, 4, 4, 1.5], [9, 4.75, 12, 2.5, 1.25], [3, 10, 4, 4, 1.5], [9, 10.75, 12, 2.5, 1.25], [3, 16, 4, 4, 1.5], [9, 16.75, 12, 2.5, 1.25]],
  columns: [[3, 3, 5, 18, 2], [9.5, 3, 5, 18, 2], [16, 3, 5, 18, 2]],
  grid: [[3, 4, 11, 4, 1.5], [16, 4, 5, 4, 1.5], [3, 10, 5, 4, 1.5], [10, 10, 11, 4, 1.5], [3, 16, 9, 4, 1.5], [14, 16, 7, 4, 1.5]],
};

/** A look's name. On a narrow screen the guide goes channel by channel, not by the hours: it is called the guide there. */
export const lookName = (look: Look, narrow = false): string =>
  t(look === "tiles" ? "sa_settings_channel_view_tiles" : look === "list" ? "sa_settings_view_list" : look === "columns" ? "homeLookColumns" : narrow ? "sa_settings_seg_guide" : "homeLookGrid");

/**
 * The switch over the channels and over the guide (Android LookTools): a mark for each look in cells of one width, and one
 * bubble under them. It stands on the look in use and goes along with the remote; only its transform changes.
 */
export function LookTools(p: { now: Look; /** The look written down, when another is shown for this visit: a press on the shown one chooses it. */ kept?: Look; narrow?: boolean; class?: string; onPick: (look: Look) => void; onKeyDown?: (e: KeyboardEvent) => void }) {
  const looks = looksFor(p.narrow === true);
  const [now, setNow] = useState<Look>(() => bubbleFrom(looks, p.now));
  const [focused, setFocused] = useState<Look | null>(null);
  // The first frame draws the bubble where it was, the next one sends it off.
  useLayoutEffect(() => {
    if (now === p.now) { bubbleSeen(p.now); return; }
    let id = requestAnimationFrame(() => { id = requestAnimationFrame(() => setNow(p.now)); });
    return () => cancelAnimationFrame(id);
  }, [now, p.now]);
  const rtl = typeof document !== "undefined" && document.documentElement.dir === "rtl";
  const width = `${100 / looks.length}%`;
  return (
    <div class={`look-tools n${looks.length}${p.class ? ` ${p.class}` : ""}`} role="group" aria-label={t("homeGuideView")} onKeyDown={p.onKeyDown as unknown as (e: Event) => void}>
      <div class="look-cells">
        <i class={`look-bubble${focused ? " lit" : ""}`} style={{ width, transform: bubbleShift(bubbleAt(looks, now, focused), rtl) }} />
        {looks.map((look) => {
          const on = look === p.now, name = lookName(look, p.narrow);
          return (
            <button key={look} class={`st-focusable look-tool${on ? " on" : ""}`} style={{ width }} data-focus={`look-${look}`} aria-label={name} title={name} aria-pressed={on}
              onFocus={() => setFocused(look)} onBlur={() => setFocused((was) => (was === look ? null : was))} onClick={() => { if (!on || (p.kept ?? look) !== look) p.onPick(look); }}>
              <svg viewBox="0 0 24 24" aria-hidden="true">{MARK[look].map(([x, y, w, h, r], i) => <rect key={i} x={x} y={y} width={w} height={h} rx={r} fill="currentColor" />)}</svg>
            </button>
          );
        })}
      </div>
    </div>
  );
}
