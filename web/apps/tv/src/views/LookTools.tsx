import { t } from "../i18n";
import { type Look, looksFor } from "../state/guideLook";
import { SIcon } from "./SettingsKit";
import "./look.css";

const ICON: Record<Look, string> = { tiles: "GRID", list: "LIST", columns: "COLUMNS", grid: "EPG" };

/** A look's name. On a narrow screen the guide goes channel by channel, not by the hours: it is called the guide there. */
export const lookName = (look: Look, narrow = false): string =>
  t(look === "tiles" ? "sa_settings_channel_view_tiles" : look === "list" ? "sa_settings_view_list" : look === "columns" ? "homeLookColumns" : narrow ? "sa_settings_seg_guide" : "homeLookGrid");

/** The switch over the channels and over the guide: a mark for each look, the one in use on a plate with its name (Android LookTools). */
export function LookTools(p: { now: Look; narrow?: boolean; class?: string; onPick: (look: Look) => void; onKeyDown?: (e: KeyboardEvent) => void }) {
  return (
    <div class={`look-tools${p.class ? ` ${p.class}` : ""}`} role="group" aria-label={t("homeGuideView")} onKeyDown={p.onKeyDown as unknown as (e: Event) => void}>
      {looksFor(p.narrow === true).map((look) => {
        const on = look === p.now, name = lookName(look, p.narrow);
        return (
          <button key={look} class={`st-focusable st-tool look-tool${on ? " on" : ""}`} data-focus={`look-${look}`} aria-label={name} aria-pressed={on} onClick={() => { if (!on) p.onPick(look); }}>
            <SIcon name={ICON[look]} size={22} />{on ? <span class="st-tool-value">{name}</span> : null}
          </button>
        );
      })}
    </div>
  );
}
