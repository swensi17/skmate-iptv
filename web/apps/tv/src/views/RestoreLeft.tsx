import { useEffect, useState } from "preact/hooks";
import { focusFirst, Popup, PopupButton } from "@skmate/ui";
import { OverSheet } from "./SettingsKit";
import { t } from "../i18n";
import { keepLeft, keptLeft, type Left } from "../state/androidBackup";

const some = (names: string[]) => names.slice(0, 4).join(", ") + (names.length > 4 ? "…" : "");

/** The lines on what a restored copy could not bring; none when all of it came. */
export function leftLines(left: Left | null): string[] {
  if (!left) return [];
  return [
    ...(left.xtream.length > 0 ? [t("bkLeftXtream", { names: some(left.xtream) })] : []),
    ...(left.other.length > 0 ? [t("bkLeftOther", { names: some(left.other) })] : []),
  ];
}

/** After a restore and its restart: the playlists that did not come, until the viewer has read it. */
export function RestoreLeft({ quiet }: { quiet: boolean }) {
  const [left, setLeft] = useState<Left | null>(null);
  useEffect(() => {
    if (!quiet || !keptLeft()) return;
    const id = setTimeout(() => { if (!document.querySelector("[data-modal]")) setLeft(keptLeft()); }, 1200);
    return () => clearTimeout(id);
  }, [quiet]);
  const lines = leftLines(left), shown = quiet && lines.length > 0;
  useEffect(() => { if (shown) setTimeout(() => focusFirst(document, "bkl-ok"), 60); }, [shown]);
  if (!shown) return null;
  const done = () => { keepLeft({ xtream: [], other: [] }); setLeft(null); };
  return (
    <OverSheet>
      <Popup title={t("bkLeftTitle")} body={lines[0]} width={760} onClose={done} returnFocus buttons={<PopupButton id="bkl-ok" text={t("done")} onClick={done} />}>
        {lines[1] ? <div class="st-popup-body">{lines[1]}</div> : null}
      </Popup>
    </OverSheet>
  );
}
