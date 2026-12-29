import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import "./pin.css";
import { Button, Icon, isBack, isCompact, isLongPress, Popup, type IconName } from "@skmate/ui";
import { OverSheet } from "./SettingsKit";
import { keepVisible } from "./keepVisible";
import { t } from "../i18n";
import { OLD_TV } from "../platform/oldTv";
import "./textEntry.css";

/** How long an OK waits for the letter it may have typed. */
const LETTER_MS = 400;

/**
 * Typing one value with a remote, the way the Android app asks for text (components/TextInputDialog.kt): a popup
 * (`StagePopup`, 820 wide) with the title and what to type, one field row (`StageFieldRow`: the pencil, an optional
 * [label], the text) and Cancel / Done at the bottom right. The field is focused at once, so the TV's keyboard opens
 * on it; the popup is centered and sits 40 px from the top edge only while the keyboard is up (as on Android), so what is being
 * typed stays above the keys. OK in the field is Done. Back ends the typing and keeps the text (Android: the field stops
 * being edited, StageControls.kt:153-160); "Cancel" is the button that puts the old text back. In a search field (a
 * [leave] handler is given) Up and Down also end the typing and move on (StageControls.kt:162-175). The rest of the app
 * does not see these keys while it is open, so Back never closes the settings behind it.
 */
export function TextEntry(p: {
  title: string;
  hint: string;
  value: string;
  /** The field's own name above the text (Android: "Name"); without it the field shows the text alone. */
  label?: string;
  type?: "text" | "password";
  /** The soft keyboard to show on a tablet or phone ("url", "numeric"); a TV ignores it. */
  inputMode?: "text" | "url" | "numeric" | "email";
  /** [how]: "ok" the Done button / OK key; "back", "up" and "down" the keys that end typing and keep the text. */
  onDone: (value: string, how?: "ok" | "back" | "up" | "down") => void;
  onCancel: () => void;
  /** Without the Cancel / Done buttons: the TV keyboard's own Done (or Back) ends the typing. For a search box. */
  plain?: boolean;
  /** A search field: Up / Down end the typing (Done) and the focus goes on from the field in that direction. */
  leave?: boolean;
  /** Leaving (see `Presence`): it no longer takes keys. */
  closing?: boolean;
  /** Every change while typing (a search counts what it would find); [note] is shown under the field. */
  onInput?: (value: string) => void;
  note?: string;
  /** The page's large mark (a TV); the pencil when not given. */
  icon?: IconName;
}) {
  const [value, setValue] = useState(p.value);
  const [typing, setTyping] = useState(true);
  const input = useRef<HTMLInputElement>(null);
  // Android moves the popup up only while the keyboard is visible (StagePopup.kt:92); the TV's keyboard shrinks the window.
  const [keyboard, setKeyboard] = useState(false);
  useEffect(() => {
    const full = window.innerHeight;
    const on = () => setKeyboard(window.innerHeight < full * 0.85);
    window.addEventListener("resize", on);
    return () => window.removeEventListener("resize", on);
  }, []);
  const done = (how: "ok" | "back" | "up" | "down" = "ok") => p.onDone(value.trim(), how);
  const doneRef = useRef(done);
  doneRef.current = done;
  // The keyboard of the TVs of 2014-2016 may send the page the very OK that picks a letter, and its own closing too
  // (Tizen 2.4, #6177): the window shut on the first letter. There an OK counts only when no letter follows it and
  // something is written, and the keyboard's Cancel puts away the keyboard alone.
  const careful = OLD_TV && !p.plain;
  const okTimer = useRef<ReturnType<typeof setTimeout>>();
  useEffect(() => () => clearTimeout(okTimer.current), []);
  const okInField = () => {
    if (!careful) { done(); return; }
    clearTimeout(okTimer.current);
    if (input.current?.value.trim()) okTimer.current = setTimeout(() => doneRef.current(), LETTER_MS);
  };

  // A phone: at once, still inside the tap, or an iPhone does not bring its keyboard up.
  useLayoutEffect(() => { if (isCompact()) input.current?.focus(); }, []);
  useEffect(() => {
    const el = input.current;
    if (el) { el.focus(); el.setSelectionRange(el.value.length, el.value.length); }
  }, []);

  // Back and a right click belong to this popup while it is open: caught before the app's own handler.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (p.closing) return;
      if (careful && e.keyCode === 65385) { e.preventDefault(); e.stopImmediatePropagation(); return; }
      // The TV keyboard's own Done / Cancel keys (Tizen: 65376 / 65385) end the typing like OK / Back.
      if (e.keyCode === 65376 || e.keyCode === 65385) { e.preventDefault(); e.stopImmediatePropagation(); doneRef.current(e.keyCode === 65376 ? "ok" : "back"); return; }
      const inField = document.activeElement instanceof HTMLInputElement;
      if (isBack(e) && !(inField && e.key === "Backspace")) { e.preventDefault(); e.stopImmediatePropagation(); doneRef.current("back"); }
    };
    const onContext = (e: MouseEvent) => { e.stopImmediatePropagation(); if (isLongPress(e)) return; e.preventDefault(); p.onCancel(); }; // a long press is not a right click: it opens Paste
    document.addEventListener("keydown", onKey, true);
    document.addEventListener("contextmenu", onContext, true);
    return () => {
      document.removeEventListener("keydown", onKey, true);
      document.removeEventListener("contextmenu", onContext, true);
    };
  }, [p.closing]);

  // A search box leaves at once when it is done (no fade): what is searched shows its own spinner behind it.
  if (p.plain && p.closing) return null;
  const field = (
    /* Android TV style: a rounded field of its own, outlined in blue while it is being typed into (no white plate). */
    <label class={`st-field entry-row entry-box${typing ? " on" : ""}`}>
      <span class="st-setting-icon"><Icon name="edit" size={32} /></span>
      <span class="st-setting-body">
        {p.label ? <span class="st-setting-title">{p.label}</span> : null}
        <input
          ref={input} class={`st-field-input${p.label ? "" : " solo"}`} data-focus="entry-field" value={value} placeholder={t("entTypeHere")}
          type={p.type ?? "text"} inputMode={p.inputMode} enterKeyHint="done" autocomplete={p.type === "password" ? "new-password" : "off"} autocorrect="off" spellcheck={false} autocapitalize="off"
          onFocus={(e) => { setTyping(true); keepVisible(e); }} onBlur={() => setTyping(false)}
          onInput={(e) => { const v = (e.currentTarget as HTMLInputElement).value; clearTimeout(okTimer.current); setValue(v); p.onInput?.(v); }}
          onKeyDown={(e) => {
            if (e.key === "Enter" || e.keyCode === 13) { if (!careful || input.current?.value.trim()) e.preventDefault(); okInField(); return; }
            if (p.leave && (e.key === "ArrowUp" || e.keyCode === 38 || e.key === "ArrowDown" || e.keyCode === 40)) {
              e.preventDefault(); e.stopPropagation();
              done(e.key === "ArrowUp" || e.keyCode === 38 ? "up" : "down");
            }
          }}
        />
      </span>
    </label>
  );
  const buttons = (
    <>
      <Button small className="entry-cancel" id="entry-cancel" text={t("confirmCancel")} onClick={p.onCancel} />
      <Button small className="entry-done" id="entry-done" text={t("done")} onClick={done} />
    </>
  );
  // On a TV a page of its own, as the playlist form (SourceWindow): the large mark, the title and what to type on the
  // left; the field and Cancel / Done on the right, high enough that the TV keyboard under it never covers them. On a
  // phone, and for a search box, the window it was.
  if (!p.plain && !isCompact()) {
    return (
      <OverSheet app>
        <Popup className="src-window entry-page" label={p.title} onClose={p.onCancel} closing={p.closing}>
          <div class="src-side">
            <Icon name={p.icon ?? "edit"} size={120} />
            <div class="src-side-title first">{p.title}</div>
            {p.hint ? <div class="src-side-text">{p.hint}</div> : null}
          </div>
          <div class="src-main">
            <div class="src-body">
              {field}
              {p.note !== undefined ? <div class="entry-note" role="status">{p.note}</div> : null}
              <div class="entry-page-actions">{buttons}</div>
            </div>
          </div>
        </Popup>
      </OverSheet>
    );
  }
  return (
    <OverSheet app>
      <Popup top={keyboard || !!p.plain} width={820} title={p.title} body={p.hint || undefined} onClose={p.onCancel} closing={p.closing}
        buttons={p.plain ? undefined : buttons}>
        {field}
        {p.note !== undefined ? <div class="entry-note" role="status">{p.note}</div> : null}
      </Popup>
    </OverSheet>
  );
}

/**
 * After a search popup closed on Up or Down: the box has the focus again; the arrow is pressed on it, so the screen's own
 * handlers send it on (Android: focusManager.moveFocus). Waits for the popup to be gone.
 */
export function moveFrom(id: string, dir: "up" | "down"): void {
  setTimeout(() => {
    const el = document.querySelector<HTMLElement>(`[data-focus="${id}"]`);
    if (!el) return;
    el.focus();
    const key = dir === "up" ? "ArrowUp" : "ArrowDown";
    el.dispatchEvent(new KeyboardEvent("keydown", { key, bubbles: true, cancelable: true }));
  }, 40);
}
