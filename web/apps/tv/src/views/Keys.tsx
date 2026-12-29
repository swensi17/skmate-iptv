import { t } from "../i18n";
import { keyWord as w } from "../i18n/keys";
import "./keys.css";

/** The keys and the mouse of a computer, in the help (HelpPages.tsx). Only the Windows and Linux app shows it. */
export function KeyTable() {
  const rows: [string[], string][] = [
    [["↑", "↓"], w("channel")],
    [["←", "→"], w("lists")],
    [["0-9"], w("number")],
    [[w("space")], w("pause")],
    [["+", "-", w("wheel")], w("volume")],
    [["M"], w("mute")],
    [["F", "F11", w("twice")], t("fullScreen")],
    [["Esc"], w("esc")],
    [["Backspace"], t("wzBack")],
    [[w("right")], w("menu")],
    [["Ctrl+F"], t("navSearch")],
    [["Ctrl+V"], w("paste")],
    [[w("file")], w("drop")],
  ];
  return (
    <dl class="keys">
      {rows.map(([keys, what]) => [
        <dt key={`k-${keys[0]}`}>{keys.map((k) => <kbd key={k}>{k}</kbd>)}</dt>,
        <dd key={`w-${keys[0]}`}>{what}</dd>,
      ])}
    </dl>
  );
}

/** Buttons that have a key: where they are, the key, and the name of a button that shows only a sign. */
const HINTS: [string, () => string, (() => string)?][] = [
  [".wb-key.full, [data-focus=\"tb-full\"]", () => "F"],
  [".wb-back, [data-focus=\"tb-back\"], [data-focus=\"vod-out\"]", () => "Backspace"],
  ["[data-focus=\"tp-pause\"], [data-focus=\"vod-play\"]", () => w("space"), () => w("pause")],
  ["[data-focus=\"nav-search\"]", () => "Ctrl+F"],
];

/** The hint of a button under the mouse names its key: "Full screen (F)". */
export function installKeyHints(): void {
  document.addEventListener("mouseover", (e) => {
    const button = e.target instanceof Element ? e.target.closest("button") : null;
    const hint = button && HINTS.find(([at]) => button.matches(at));
    if (!button || !hint) return;
    const title = `${hint[2]?.() ?? button.getAttribute("aria-label") ?? button.textContent ?? ""} (${hint[1]()})`;
    if (button.title !== title) button.title = title;
  }, true);
}
