import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, Icon, isBack, useLayout } from "@skmate/ui";
import { InlineSearch } from "./InlineSearch";
import { moveFrom } from "./TextEntry";

/**
 * `StageSearchField` in the TV-box look (ui/stage/StageControls.kt): a slab with the magnifier and the placeholder or
 * what is typed; focused (or typing) = the light plate with dark text. OK turns the slab itself into the text box, in
 * place (no entry window over the screen), and the TV's keyboard comes up; passing by with the cursor never raises it.
 * What is typed reaches [onChange] after a pause in the typing ([TYPE_PAUSE_MS]; the search runs in slices and a newer
 * text cancels it, so the screen never freezes); the keyboard's Done, OK or Back ends the typing and keeps the text,
 * ▲ / ▼ end it and move on as from the slab.
 */
/** A pause this long in the typing hands the text on. */
export const TYPE_PAUSE_MS = 600;
/** The TV keyboard's own Done / Cancel keys (Tizen). */
const IME_DONE = 65376;
const IME_CANCEL = 65385;

export function SearchField(p: {
  id: string;
  value: string;
  placeholder: string;
  /** The window's title and line under it (kept for callers; the typing is in place now). */
  title: string;
  hint: string;
  onChange: (value: string) => void;
  /** Typing ended with Done (a search can remember the query). */
  onDone?: (value: string) => void;
  /** Under the field while typing ("Найдено: 12"): no longer drawn, the results themselves show it. */
  note?: (value: string) => string;
  onKeyDown?: (e: KeyboardEvent) => void;
  /** Where the results are: after OK on a text that found something, the cursor goes to the first of them. */
  results?: string;
  className?: string;
  style?: Record<string, string>;
}) {
  const { compact } = useLayout();
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState(p.value);
  const input = useRef<HTMLInputElement>(null);
  const timer = useRef(0);
  useEffect(() => { if (!editing) setDraft(p.value); }, [p.value, editing]);
  useEffect(() => () => clearTimeout(timer.current), []);
  useEffect(() => { if (editing) input.current?.focus(); }, [editing]);
  if (compact) return <InlineSearch id={p.id} value={p.value} placeholder={p.placeholder} onChange={(v) => { p.onChange(v); p.onDone?.(v); }} />;

  const send = (v: string, wait: number) => {
    clearTimeout(timer.current);
    if (wait === 0) p.onChange(v);
    else timer.current = window.setTimeout(() => p.onChange(v), wait);
  };
  /** The typing ends: the text is handed on at once, the slab takes the focus back ([how] = where the cursor goes on). */
  const finish = (how: "ok" | "up" | "down" | "away") => {
    if (!input.current) return;
    const v = input.current.value;
    send(v, 0);
    p.onDone?.(v);
    setEditing(false);
    if (how === "away") return; // the focus went elsewhere by itself (a pointer): it stays there
    setTimeout(() => {
      if (how !== "ok") { moveFrom(p.id, how); return; }
      const first = v.trim() !== "" && p.results ? document.querySelector<HTMLElement>(`${p.results} [data-focus]`) : null;
      if (first) first.focus(); else focusFirst(document, p.id);
    }, 0);
  };
  const cls = `st-focusable st-search ss-field${editing ? " st-lit" : ""}${p.className ? ` ${p.className}` : ""}`;
  if (editing) {
    return (
      <div class={cls} style={p.style}>
        <Icon name="search" size={20} />
        <input
          ref={input} class="st-search-input ss-input" type="text" inputMode="search" enterKeyHint="search" autoComplete="off" autoCorrect="off"
          spellcheck={false} data-focus={p.id} data-own-back aria-label={p.placeholder} placeholder={p.placeholder} value={draft}
          onInput={(e) => { const v = (e.target as HTMLInputElement).value; setDraft(v); send(v, TYPE_PAUSE_MS); }}
          onBlur={() => finish("away")}
          onKeyDown={(e) => {
            e.stopPropagation(); // the screen's own keys (digits, Back, arrows) leave the typing alone
            const k = e.keyCode;
            if (e.key === "Enter" || k === 13 || k === IME_DONE || k === IME_CANCEL || isBack(e)) { e.preventDefault(); finish("ok"); return; }
            if (e.key === "ArrowUp" || k === 38) { e.preventDefault(); finish("up"); return; }
            if (e.key === "ArrowDown" || k === 40) { e.preventDefault(); finish("down"); }
          }}
          onKeyUp={(e) => e.stopPropagation()}
        />
      </div>
    );
  }
  return (
    <button
      class={cls} style={p.style} data-focus={p.id} aria-label={p.placeholder} onKeyDown={p.onKeyDown as never}
      onClick={() => { setDraft(p.value); setEditing(true); }}
    >
      <Icon name="search" size={20} />
      <span class={p.value ? "ss-q" : "ss-ph"}>{p.value || p.placeholder}</span>
    </button>
  );
}
