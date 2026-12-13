import { t } from "../i18n";
import { StageIcon } from "./GroupIcon";
import { daysText } from "./Left";

/** The archive's depth on a channel row: a clock, the word "archive" and the number of days; "days" is left to a screen reader. */
export function DaysTag({ days, extra = "" }: { days: number; extra?: string }) {
  return (
    <span class={`st-archive corner days${extra}`} aria-label={daysText(days)}>
      <StageIcon name="history" size={20} /><span class="days-word">{t("homeArchive")} </span>{days}
    </span>
  );
}
