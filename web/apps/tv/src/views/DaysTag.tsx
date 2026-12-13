import { StageIcon } from "./GroupIcon";
import { daysText } from "./Left";

/** The archive's depth on a channel row: a clock and the number of days; the words are left to a screen reader. */
export function DaysTag({ days, extra = "" }: { days: number; extra?: string }) {
  return (
    <span class={`st-archive corner days${extra}`} aria-label={daysText(days)}>
      <StageIcon name="history" size={14} />{days}
    </span>
  );
}
