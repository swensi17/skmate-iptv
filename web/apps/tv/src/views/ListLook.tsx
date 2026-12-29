import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, Menu, MenuItem } from "@skmate/ui";
import { t } from "../i18n";
import { CHANNEL_ROWS, type Settings } from "../state/settings";
import { SORTS, type Sort } from "../state/listSort";
import { previewSizeOf } from "./previewSize";
import { SIcon } from "./SettingsKit";

export const SORT_TEXT: Record<Sort, { name: Parameters<typeof t>[0]; hint: Parameters<typeof t>[0] }> = {
  provider: { name: "homeSortProviderOrder", hint: "homeSortProviderOrderHint" },
  az: { name: "homeSortAlpha", hint: "homeSortAlphaHint" },
  za: { name: "homeSortAlphaDesc", hint: "homeSortAlphaDescHint" },
  number: { name: "homeSortNumber", hint: "homeSortNumberHint" },
  recent: { name: "homeSortRecent", hint: "homeSortRecentHint" },
};
const SIZES = ["previewSizeNormal", "previewSizeLarge", "previewSizeHuge"] as const;
const rowsText = (n: number): string => (n === 0 ? t("sa_settings_channel_rows_auto") : String(n));

export type LookStep = "main" | "sort" | "rows" | "size";

/** What a menu of either list says of its rows and its window: the row and its value now. */
export function LookItems(p: { settings: Settings; onStep: (s: LookStep) => void }) {
  return (
    <>
      <MenuItem id="look-rows" lead={<SIcon name="LIST_GRID" size={28} />} text={t("sa_settings_channel_rows")} value={rowsText(p.settings.channelRows)} onClick={() => p.onStep("rows")} />
      <MenuItem id="look-size" lead={<SIcon name="LIVE_TV" size={28} />} text={t("previewSizeTitle")} value={t(SIZES[previewSizeOf(p.settings)])} onClick={() => p.onStep("size")} />
    </>
  );
}

/**
 * How a channel list looks: its order, how many channels are on the screen, how large the window beside it is. One menu
 * for the channels screen and for the list over the picture, kept in the same settings, so the two never differ (#6192).
 * [step]: the page shown; null is up to the caller (closed).
 */
export function ListLook(p: {
  step: LookStep; onStep: (s: LookStep) => void; onClose: () => void; closing?: boolean;
  settings: Settings; onSettings: (s: Settings) => void; sort: Sort; onSort: (s: Sort) => void;
}) {
  const { settings: s, step } = p;
  const box = useRef<HTMLSpanElement>(null);
  const [from, setFrom] = useState<LookStep>("main");
  const go = (to: LookStep) => { setFrom(step); p.onStep(to); };
  useEffect(() => {
    const menu = box.current?.closest(".st-menu");
    if (!menu || p.closing) return;
    const want = step === "main" ? `look-${from === "main" ? "sort" : from}` : step === "sort" ? `sort-${p.sort}` : step === "rows" ? `rows-${s.channelRows}` : `size-${previewSizeOf(s)}`;
    focusFirst(menu, menu.querySelector(`[data-focus="${want}"]`) ? want : undefined);
  }, [step]);
  const title = step === "sort" ? t("homeSortTitle") : step === "rows" ? t("sa_settings_channel_rows") : step === "size" ? t("previewSizeTitle") : t("sa_settings_channel_view");
  return (
    <Menu title={title} subtitle={step === "sort" ? t("homeSortApplies") : undefined} width={560} onClose={p.onClose} closing={p.closing} className="home-menu">
      <span ref={box} hidden />
      {step === "main" ? (
        <>
          <MenuItem id="look-sort" icon="sort" text={t("homeSortTitle")} value={t(SORT_TEXT[p.sort].name)} onClick={() => go("sort")} />
          <LookItems settings={s} onStep={go} />
        </>
      ) : null}
      {step === "sort" ? SORTS.map((x) => (
        <MenuItem key={x} id={`sort-${x}`} icon="sort" text={t(SORT_TEXT[x].name)} value={x === p.sort ? undefined : t(SORT_TEXT[x].hint)} checked={x === p.sort} onClick={() => { p.onSort(x); p.onClose(); }} />
      )) : null}
      {step === "rows" ? CHANNEL_ROWS.map((n) => (
        <MenuItem key={n} id={`rows-${n}`} text={rowsText(n)} checked={n === s.channelRows} onClick={() => { p.onSettings({ ...s, channelRows: n }); p.onClose(); }} />
      )) : null}
      {step === "size" ? SIZES.map((k, i) => (
        <MenuItem key={k} id={`size-${i}`} text={t(k)} checked={i === previewSizeOf(s)} onClick={() => { p.onSettings({ ...s, previewSize: i }); p.onClose(); }} />
      )) : null}
    </Menu>
  );
}
