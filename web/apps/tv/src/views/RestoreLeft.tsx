import { useEffect, useState } from "preact/hooks";
import { focusFirst, Popup, PopupButton } from "@skmate/ui";
import { OverSheet } from "./SettingsKit";
import { t } from "../i18n";
import { keepLeft, keptLeft, type Left, nothingLeft } from "../state/androidBackup";
import type { Profile } from "../state/scope";

const some = (names: string[]) => names.slice(0, 4).join(", ") + (names.length > 4 ? "…" : "");

/** The profiles still without the PIN they had. */
export const pinless = (left: Left | null, profiles: readonly Profile[]): Profile[] => profiles.filter((p) => p.pinLost === true && !!left && left.pin.indexOf(p.id) >= 0);

/** The lines on what a restored copy could not bring; none when all of it came. */
export function leftLines(left: Left | null, profiles: readonly Profile[] = []): string[] {
  if (!left) return [];
  const pins = pinless(left, profiles);
  return [
    ...(left.xtream.length > 0 ? [t("bkLeftXtream", { names: some(left.xtream) })] : []),
    ...(left.other.length > 0 ? [t("bkLeftOther", { names: some(left.other) })] : []),
    ...(pins.length > 0 ? [t("bkLeftPin", { names: some(pins.map((p) => p.name)) })] : []),
  ];
}

/** After a restore and its restart: what did not come, until the viewer has read it; a lost PIN can be set anew from here. */
export function RestoreLeft({ quiet, profiles, onPin }: { quiet: boolean; profiles: readonly Profile[]; onPin: (p: Profile) => void }) {
  const [left, setLeft] = useState<Left | null>(null);
  useEffect(() => {
    if (!quiet || !keptLeft()) return;
    const id = setTimeout(() => { if (!document.querySelector("[data-modal]")) setLeft(keptLeft()); }, 1200);
    return () => clearTimeout(id);
  }, [quiet]);
  const lines = leftLines(left, profiles), next = pinless(left, profiles)[0], shown = quiet && lines.length > 0;
  useEffect(() => { if (shown) setTimeout(() => focusFirst(document, next ? "bkl-pin" : "bkl-ok"), 60); }, [shown]);
  const done = () => { keepLeft(nothingLeft()); setLeft(null); };
  const over = left !== null && lines.length === 0; // the last PIN is set
  useEffect(() => { if (over) done(); }, [over]);
  if (!shown) return null;
  return (
    <OverSheet>
      <Popup title={t("bkLeftTitle")} body={lines[0]} width={760} onClose={done} returnFocus buttons={(
        <>
          <PopupButton id="bkl-ok" primary={!next} text={t("done")} onClick={done} />
          {next ? <PopupButton id="bkl-pin" text={t("bkPinSet")} onClick={() => onPin(next)} /> : null}
        </>
      )}>
        {lines.slice(1).map((l) => <div key={l} class="st-popup-body">{l}</div>)}
      </Popup>
    </OverSheet>
  );
}
