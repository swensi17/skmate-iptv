import { t } from "../i18n";
import { OLD_TV } from "../platform/oldTv";
import { StageIcon } from "./GroupIcon";
import { daysText } from "./Left";

/** What the room was measured for, by list: the words, the text size and the tag's look change it. */
const measured: Record<string, string> = {};

/**
 * The name stops short of the tag, whose width depends on the language and the text size ("Архив 7", "Catch-up 7" at
 * 140 %): measured once for each and kept as --days-room (home.css, player.css, screens.css), so a scrolling list reads no layout.
 */
function fitName(el: HTMLElement | null): void {
  // No CSS variables there: nobody reads the answer, and the measuring laid the whole list out before it was shown.
  if (OLD_TV) return;
  const row = el?.parentElement;
  if (!el || !row || !row.classList.contains("has-days") || row.closest(".guide-on, .tp-guide-on, .pushed")) return;
  const list = row.classList.contains("tp-row") ? "--days-room-tp" : row.classList.contains("sr-row") ? "--days-room-sr" : "--days-room";
  const root = document.documentElement;
  const of = [root.lang, root.style.getPropertyValue("--fs"), row.closest<HTMLElement>(".home-rows")?.style.getPropertyValue("--fs"), root.dataset.daysLook, root.dataset.layout, !!row.closest(".lrow-short"), el.textContent].join("|");
  if (measured[list] === of) return;
  const width = el.offsetWidth;
  const inset = parseFloat(getComputedStyle(row).paddingRight) || 0;
  const right = parseFloat(getComputedStyle(el).right) || 0;
  if (width === 0) { if (root.dataset.daysLook === "3") root.style.setProperty(list, "0px"); return; }
  measured[list] = of;
  root.style.setProperty(list, `${Math.max(0, Math.round(width + right - inset + 8))}px`);
}

/** The archive's depth on a channel row: a clock, the word "archive" and the number of days; "days" is left to a screen reader. */
export function DaysTag({ days, extra = "" }: { days: number; extra?: string }) {
  return (
    <span class={`st-archive corner days${extra}`} aria-label={daysText(days)} ref={fitName}>
      <StageIcon name="history" size={20} /><span class="days-word"><bdi>{t("homeArchive")}</bdi> </span>{days}
    </span>
  );
}
