import { useEffect, useRef, useState } from "preact/hooks";
import { Icon } from "@skmate/ui";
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
  useEffect(() => { setDraft(p.value); }, [p.value]);
  useEffect(() => () => clearTimeout(timer.current), []);
  const send = (v: string, wait: number) => {
    clearTimeout(timer.current);
    if (wait === 0) p.onChange(v);
    else timer.current = window.setTimeout(() => p.onChange(v), wait);
  };
  return (
    <label class="in-search">
      <Icon name="search" size={20} />
      <input
        ref={input} type="text" inputMode="search" enterKeyHint="search" autoComplete="off" autoCorrect="off" spellcheck={false}
        data-focus={p.id} aria-label={p.placeholder} placeholder={p.placeholder} value={draft}
        onInput={(e) => { const v = (e.target as HTMLInputElement).value; setDraft(v); send(v, p.delay ?? 350); }}
        onKeyDown={(e) => {
          e.stopPropagation(); // the screen's own keys (digits for a channel, arrows) leave the typing alone
          if (e.key === "Enter" || e.key === "Escape") { e.preventDefault(); send(draft, 0); input.current?.blur(); }
        }}
        onKeyUp={(e) => e.stopPropagation()}
      />
      {draft !== "" ? (
        <button type="button" class="in-clear" aria-label={t("searchReset")} onClick={(e) => { e.preventDefault(); setDraft(""); send("", 0); input.current?.focus(); }}>
          <Icon name="close" size={20} />
        </button>
      ) : null}
    </label>
  );
}
