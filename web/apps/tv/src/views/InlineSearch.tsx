import { useEffect, useRef, useState } from "preact/hooks";
import { Icon, isVertical } from "@skmate/ui";
import { t } from "../i18n";
import "./compact.css";

/**
 * The phone's and the tablet's search: a real text box, typed into where it stands — no entry panel over the screen.
 * What is typed is handed on after a short pause; the keyboard's Search key hands it on at once and puts the keyboard away.
 */
export function InlineSearch(p: { id: string; value: string; placeholder: string; delay?: number; onChange: (value: string) => void }) {
  const [draft, setDraft] = useState(p.value);
  const timer = useRef(0);
  const input = useRef<HTMLInputElement>(null);
  const finger = useRef({ x: 0, y: 0 });
  // What was handed on comes back as [value], maybe trimmed, maybe after more letters: only a value from elsewhere is taken.
  const sent = useRef(p.value);
  useEffect(() => { if (p.value.trim() !== sent.current.trim()) { sent.current = p.value; setDraft(p.value); } }, [p.value]);
  useEffect(() => () => clearTimeout(timer.current), []);
  const send = (v: string, wait: number) => {
    clearTimeout(timer.current);
    const hand = () => { sent.current = v; p.onChange(v); };
    if (wait === 0) hand();
    else timer.current = window.setTimeout(hand, wait);
  };
  return (
    <label class="in-search"
      onTouchStart={(e) => { const f = e.touches[0]; if (f) finger.current = { x: f.clientX, y: f.clientY }; }}
      // An iPhone may keep the click of a tap to itself: the field takes the focus as the finger leaves it.
      onTouchEnd={(e) => {
        const f = e.changedTouches[0], el = input.current;
        if (!f || !el || document.activeElement === el || (e.target as HTMLElement).closest?.(".in-clear")) return;
        if (Math.abs(f.clientX - finger.current.x) + Math.abs(f.clientY - finger.current.y) < 12) el.focus();
      }}
    >
      <Icon name="search" size={20} />
      <input
        ref={input} type="text" inputMode="search" enterKeyHint="search" autoComplete="off" autoCorrect="off" spellcheck={false}
        data-focus={p.id} aria-label={p.placeholder} placeholder={p.placeholder} value={draft}
        onInput={(e) => { const v = (e.target as HTMLInputElement).value; setDraft(v); send(v, p.delay ?? 350); }}
        onKeyDown={(e) => {
          if (isVertical(e)) return; // a remote goes on to the list
          e.stopPropagation(); // the screen's own keys (digits for a channel) leave the typing alone
          if (e.key === "Enter" || e.key === "Escape") { e.preventDefault(); send(input.current?.value ?? draft, 0); input.current?.blur(); }
        }}
        onKeyUp={(e) => e.stopPropagation()}
      />
      {draft !== "" ? (
        <button type="button" class="in-clear" aria-label={t("searchReset")} onMouseDown={(e) => e.preventDefault()} onClick={(e) => { e.preventDefault(); setDraft(""); send("", 0); input.current?.focus(); }}>
          <Icon name="close" size={20} />
        </button>
      ) : null}
    </label>
  );
}
