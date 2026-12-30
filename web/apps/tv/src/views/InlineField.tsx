import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { focusFirst, Icon, isBack, isVertical, useLayout } from "@skmate/ui";
import { SIcon } from "./SettingsKit";
import { keepVisible } from "./keepVisible";
import { liftField } from "./liftField";
import { moveFrom } from "./TextEntry";
import { t } from "../i18n";

/** The TV keyboard's own Done / Cancel keys (Tizen). */
const IME_DONE = 65376;
const IME_CANCEL = 65385;

export type CommitHow = "ok" | "back" | "up" | "down" | "away";

/**
 * A field typed in place (StageFieldRow): a row with the pencil, the label and what is filled in. OK turns the row
 * itself into the text box and the TV's keyboard comes up under it; no window opens over the screen. OK or the
 * keyboard's Done keeps the text, so does Back (Android: the field just stops being edited); ▲ / ▼ keep it and go
 * on to the row above or below. Passing by with the cursor never raises the keyboard.
 */
interface FieldProps {
  id: string;
  label: string;
  value: string;
  /** Shown dim while nothing is filled in. */
  placeholder?: string;
  secret?: boolean;
  /** A secret shown in clear (▶ on the row toggles it, see [onKey]). */
  shown?: boolean;
  inputMode?: "text" | "url" | "numeric" | "email";
  maxLength?: number;
  /** The row's mark; the pencil when not given. */
  icon?: string;
  /** "Edit" at the right while the row is focused (the wizard). */
  editTag?: boolean;
  /** Cleans every change (a code takes digits only). */
  filter?: (v: string) => string;
  /** The text so far, on every key (a code that is complete can be acted on at once). */
  onInput?: (v: string) => void;
  onCommit: (value: string, how: CommitHow) => void;
  /** Phone: what is typed so far where [onCommit] would do more than keep it (a link is split only once it is whole). */
  onLive?: (value: string) => void;
  /** Phone: a text pasted here that is not for this field (a whole M3U playlist); true = taken, the field stays as it was. */
  onPasteText?: (text: string) => boolean;
  /** Keys on the row while it is not being typed into (▶ to the next control, a secret's ▶). */
  onKey?: (e: KeyboardEvent) => void;
  /** Starts typing as soon as it is drawn (a step whose only job is this field). */
  autoOpen?: boolean;
  className?: string;
}

export function InlineField(p: FieldProps) {
  const { compact } = useLayout();
  return compact ? <TouchField {...p} /> : <RemoteField {...p} />;
}

/** The other text fields of the same form, in the order they are read. */
function nextField(el: HTMLElement): HTMLInputElement | null {
  const form = el.closest(".src-form, .sw-body, .pe-rows");
  const all = form ? Array.from(form.querySelectorAll<HTMLInputElement>("input.in-field-input")) : [];
  const next = all[all.indexOf(el as HTMLInputElement) + 1];
  return next && next.value === "" ? next : null;
}

/**
 * The same row on a phone or tablet: the text box is always there, so a tap puts the caret into it by itself (an iPhone
 * brings its keyboard up only for a field that took the focus inside the tap) and nothing is swapped under the finger.
 * What is typed counts at once: the button under the form is ready before the keyboard is put away.
 */
function TouchField(p: FieldProps) {
  const [draft, setDraft] = useState(p.value);
  const [shown, setShown] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  /** What was handed on lately: it comes back as [value] a moment later and must not overwrite newer letters. */
  const sent = useRef<string[]>([]);
  useEffect(() => { if (sent.current.indexOf(p.value) < 0) setDraft(p.value); }, [p.value]);
  useLayoutEffect(() => { if (p.autoOpen) input.current?.focus(); }, []);
  const hand = (v: string, whole: boolean) => {
    const text = v.trim();
    sent.current = [...sent.current.slice(-20), text];
    if (whole || !p.onLive) p.onCommit(text, whole ? "ok" : "away"); else p.onLive(text);
  };
  return (
    <label class={`sw-row sw-field src-row in-field touch${p.className ? ` ${p.className}` : ""}`}>
      <span class="sw-field-icon"><SIcon name={p.icon ?? "PENCIL"} size={28} /></span>
      <span class="sw-row-body">
        <span class="sw-row-title">{p.label}</span>
        <input
          ref={input} class="in-field-input" data-focus={p.id} data-own-back aria-label={p.label} value={draft} placeholder={p.placeholder ?? t("entTypeHere")}
          type={p.secret && !shown ? "password" : "text"} inputMode={p.inputMode} maxLength={p.maxLength} enterKeyHint="done"
          autocomplete={p.secret ? "new-password" : "off"} autocorrect="off" autocapitalize="off" spellcheck={false}
          onFocus={(e) => { const el = e.currentTarget as HTMLInputElement; el.enterKeyHint = nextField(el) ? "next" : "done"; keepVisible(e); }}
          onPaste={(e) => { if (p.onPasteText?.((e as ClipboardEvent).clipboardData?.getData("text") ?? "")) e.preventDefault(); }}
          onInput={(e) => {
            const el = e.currentTarget as HTMLInputElement;
            const v = p.filter ? p.filter(el.value) : el.value;
            if (v !== el.value) el.value = v;
            setDraft(v);
            p.onInput?.(v);
            hand(v, (e as InputEvent).inputType === "insertFromPaste");
          }}
          onBlur={() => { if (input.current) { const v = input.current.value; if (p.onLive || v.trim() !== p.value) hand(v, true); sent.current = []; setDraft(v.trim()); } }}
          onKeyDown={(e) => {
            // ▲ ▼ of a remote or a keyboard go on to the row above or below: a television drawn like a tablet stuck here.
            if (isVertical(e)) return;
            e.stopPropagation(); // the screen's own keys leave the typing alone
            const el = e.currentTarget as HTMLInputElement;
            if (e.key === "Enter" || e.keyCode === 13) { e.preventDefault(); const next = nextField(el); if (next) next.focus(); else el.blur(); return; }
            if (isBack(e) && e.key !== "Backspace") { e.preventDefault(); el.blur(); }
          }}
          onKeyUp={(e) => e.stopPropagation()}
        />
      </span>
      {p.secret ? (
        <button type="button" class="in-eye" aria-label={p.label} aria-pressed={shown} onMouseDown={(e) => e.preventDefault() /* the keyboard stays */} onClick={(e) => { e.preventDefault(); setShown((s) => !s); }}>
          <SIcon name={shown ? "EYE" : "EYE_OFF"} size={24} />
        </button>
      ) : draft !== "" ? (
        <button type="button" class="in-clear" aria-label={t("searchReset")} onMouseDown={(e) => e.preventDefault()} onClick={(e) => { e.preventDefault(); setDraft(""); p.onInput?.(""); hand("", false); input.current?.focus(); }}>
          <Icon name="close" size={20} />
        </button>
      ) : null}
    </label>
  );
}

function RemoteField(p: FieldProps) {
  const [editing, setEditing] = useState(!!p.autoOpen);
  const [draft, setDraft] = useState(p.value);
  const input = useRef<HTMLInputElement>(null);
  const ended = useRef(false);
  useEffect(() => { if (!editing) setDraft(p.value); }, [p.value, editing]);
  useEffect(() => {
    const el = input.current;
    if (!editing || !el) return;
    ended.current = false;
    const back = liftField(el); // before the keyboard is called: a TV that moves the page itself finds nothing to move
    el.focus();
    try { el.setSelectionRange(el.value.length, el.value.length); } catch { /* a numeric field has no selection */ }
    return back;
  }, [editing]);

  const finish = (how: CommitHow) => {
    if (ended.current) return;
    ended.current = true;
    const v = (input.current?.value ?? draft).trim();
    setEditing(false);
    p.onCommit(v, how);
    if (how === "away") return; // the focus went elsewhere by itself (a pointer): it stays there
    setTimeout(() => (how === "up" || how === "down" ? moveFrom(p.id, how) : focusFirst(document, p.id)), 0);
  };
  const shownText = p.secret && !p.shown ? "•".repeat(Math.min(p.value.length, 24)) : p.value;
  const cls = `st-focusable sw-row sw-field src-row in-field${editing ? " st-lit typing" : ""}${p.className ? ` ${p.className}` : ""}`;
  const icon = <span class="sw-field-icon"><SIcon name={p.icon ?? "PENCIL"} size={32} /></span>;

  if (editing) {
    return (
      <div class={cls}>
        {icon}
        <span class="sw-row-body">
          <span class="sw-row-title">{p.label}</span>
          <input
            ref={input} class="in-field-input" data-focus={p.id} data-own-back aria-label={p.label} value={draft} placeholder={p.placeholder ?? t("entTypeHere")}
            type={p.secret && !p.shown ? "password" : "text"} inputMode={p.inputMode} maxLength={p.maxLength} enterKeyHint="done"
            autocomplete={p.secret ? "new-password" : "off"} autocorrect="off" autocapitalize="off" spellcheck={false}
            onInput={(e) => {
              const el = e.currentTarget as HTMLInputElement;
              const v = p.filter ? p.filter(el.value) : el.value;
              if (v !== el.value) el.value = v;
              setDraft(v);
              p.onInput?.(v);
            }}
            onBlur={() => finish("away")}
            onKeyDown={(e) => {
              e.stopPropagation(); // the screen's own keys (digits, Back, arrows) leave the typing alone
              const k = e.keyCode;
              if (e.key === "Enter" || k === 13 || k === IME_DONE) { e.preventDefault(); finish("ok"); return; }
              if (k === IME_CANCEL || (isBack(e) && e.key !== "Backspace")) { e.preventDefault(); finish("back"); return; }
              if (e.key === "ArrowUp" || k === 38) { e.preventDefault(); finish("up"); return; }
              if (e.key === "ArrowDown" || k === 40) { e.preventDefault(); finish("down"); }
            }}
            onKeyUp={(e) => e.stopPropagation()}
          />
        </span>
      </div>
    );
  }
  return (
    <button class={cls} data-focus={p.id} onClick={() => { setDraft(p.value); setEditing(true); }} onKeyDown={p.onKey as never}>
      {icon}
      <span class="sw-row-body">
        <span class="sw-row-title">{p.label}</span>
        <span class={p.value ? "sw-field-value" : "sw-field-ph"}>{p.value ? shownText : (p.placeholder ?? t("entEmpty"))}</span>
      </span>
      {p.editTag ? <span class="sw-field-edit">{t("wizEdit")}</span> : null}
    </button>
  );
}
