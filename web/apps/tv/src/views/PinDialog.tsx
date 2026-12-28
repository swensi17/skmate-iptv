import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { focusFirst, isCompact, Popup, PopupButton } from "@skmate/ui";
import { t } from "../i18n";
import { keepVisible } from "./keepVisible";
import "./pin.css";

/** Android PinDialog: digits only, up to 6, OK from 4 (ProfileComponents.kt:60-100). */
export const PIN_MIN = 4;
export const PIN_MAX = 6;
/** What the PIN field accepts: the digits of [raw], at most [PIN_MAX]; null when something else was typed (Android drops that edit). */
export function pinInput(raw: string): string | null {
  if (raw.length > PIN_MAX || !/^[0-9]*$/.test(raw)) return null;
  return raw;
}

/**
 * PIN entry, as on Android (ProfileComponents.kt PinDialog): a popup (700 wide) with the title, one password field row
 * ("PIN", the placeholder "····", digits only, 6 at most) and Cancel / OK at the bottom right; OK is dimmed until 4 digits are in.
 * The field has the focus at once, so the TV's number keyboard opens on it (the remote's digits type straight in).
 * [check] says whether the PIN is accepted (a wrong one says so and clears the field); [extra] are more buttons (another profile).
 */
/** What had the focus before the first question of a run ("New PIN", then "Repeat"): each is a dialog of its own. */
let before: HTMLElement | null = null;
const inPin = (e: Element | null) => /^pin-/.test((e as HTMLElement | null)?.dataset?.focus ?? "");
function giveBack(): void {
  const on = document.activeElement;
  if (document.querySelector(".pin-input") || (on && on !== document.body && on.isConnected)) return; // the next question, or a screen that took it
  const id = before?.dataset.focus;
  const same = before?.isConnected ? before : id ? Array.from(document.querySelectorAll<HTMLElement>("[data-focus]")).find((e) => e.dataset.focus === id) : undefined;
  if (same) { same.focus(); return; }
  const modals = document.querySelectorAll("[data-modal]");
  modals[modals.length - 1]?.querySelector<HTMLElement>("[data-focus]")?.focus();
}

export function PinDialog(props: {
  title: string;
  hint?: string;
  check: (pin: string) => boolean;
  onDone: (pin: string) => void;
  onCancel?: () => void;
  /** "Forgot the PIN?" (the 18+ lock): a button before Cancel. */
  onForgot?: () => void;
  extra?: preact.ComponentChildren;
}) {
  const [pin, setPin] = useState("");
  const [wrong, setWrong] = useState(false);
  const [typing, setTyping] = useState(true);
  const input = useRef<HTMLInputElement>(null);
  useState(() => { const on = document.activeElement as HTMLElement | null; if (on && on !== document.body && !inPin(on)) before = on; return 0; });
  useEffect(() => () => { setTimeout(giveBack, 50); }, []);
  useLayoutEffect(() => { if (isCompact()) input.current?.focus(); }, []); // inside the tap: an iPhone brings its keyboard up only then
  useEffect(() => { input.current?.focus(); }, []);

  const submit = () => {
    if (pin.length < PIN_MIN) return;
    if (props.check(pin)) props.onDone(pin);
    else { setWrong(true); setPin(""); input.current?.focus(); }
  };
  // The lock screen has no Cancel: Back there is the app's own (it leaves).
  const dismiss = props.onCancel ?? (() => undefined);
  return (
    <Popup title={props.title} body={wrong ? t("pinWrong") : props.hint ?? undefined} width={700} onClose={dismiss}
      buttons={(
        <>
          {props.onForgot ? <PopupButton id="pin-forgot" primary={false} text={t("adultForgot")} onClick={props.onForgot} /> : null}
          {props.onCancel ? <PopupButton id="pin-cancel" primary={false} text={t("sa_common_cancel")} onClick={props.onCancel} /> : null}
          <PopupButton id="pin-ok" text={t("sa_common_ok")} disabled={pin.length < PIN_MIN} onClick={submit} />
        </>
      )}>
      {/* Android TV style: four cells (a fifth and sixth only while a longer PIN is typed), a dot in each typed one, the next one outlined; the real input lies over
          the cells (invisible), so the remote's digits, the TV keyboard and a phone keyboard all type into it. */}
      <label class={`pin-cells${typing ? " on" : ""}${wrong ? " wrong" : ""}`}>
        {Array.from({ length: Math.min(PIN_MAX, Math.max(PIN_MIN, pin.length)) }, (_, i) => (
          <span key={i} class={`pin-cell${i < pin.length ? " full" : ""}${typing && i === pin.length ? " next" : ""}`}>
            {i < pin.length ? <i class="pin-dot" /> : null}
          </span>
        ))}
        <input
          ref={input} class="pin-input" data-focus="pin-field" value={pin} type="password" aria-label={t("sa_profiles_pin")}
          inputMode="numeric" pattern="[0-9]*" enterKeyHint="done" autocomplete="off" spellcheck={false} maxLength={PIN_MAX}
          onFocus={(e) => { setTyping(true); keepVisible(e); }} onBlur={() => setTyping(false)}
          onInput={(e) => {
            const el = e.currentTarget as HTMLInputElement;
            const next = pinInput(el.value);
            if (next === null) { el.value = pin; return; } // a letter or a seventh digit: the edit is dropped
            setWrong(false);
            setPin(next);
          }}
          onKeyDown={(e) => { if (e.key === "Enter" || e.keyCode === 13) { e.preventDefault(); if (pin.length >= PIN_MIN) submit(); else focusFirst(document, "pin-ok"); } }}
        />
      </label>
      {props.extra ? <div class="dialog-actions pin-extra">{props.extra}</div> : null}
    </Popup>
  );
}

