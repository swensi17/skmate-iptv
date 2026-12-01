import { Icon, useLayout } from "@skmate/ui";
import { t } from "../i18n";
import { InlineField } from "./InlineField";
import { InlineSearch } from "./InlineSearch";
import { SearchField } from "./SearchField";
import "./screens.css";

/**
 * A value typed with the remote, as in the playlist form: a row that says what it is and what is filled in; OK types
 * into the row itself (InlineField), the TV's keyboard under it, nothing opens over the screen. After OK or Back the
 * focus is on this row again.
 */
export function EntryRow(p: {
  id: string;
  title: string;
  /** What is filled in; empty shows [placeholder] (or "Not set") in the quiet colour. */
  value: string;
  placeholder?: string;
  /** Kept for callers: the typing is in place now, the row's title says what is asked. */
  entryTitle?: string;
  entryHint?: string;
  secret?: boolean;
  /** The soft keyboard on a tablet or phone: "url" for a link. */
  inputMode?: "text" | "url" | "numeric";
  /** The field starts empty (an "add" row), not with [value]. */
  fresh?: boolean;
  onDone: (value: string) => void;
}) {
  return (
    <InlineField id={p.id} label={p.title} value={p.fresh ? "" : p.value} placeholder={p.placeholder} secret={p.secret}
      inputMode={p.inputMode} onCommit={(v) => p.onDone(v)} />
  );
}

/**
 * The search of a screen, the same everywhere (channels, categories, films, the Search screen, sport): one field
 * (SearchField) at the left of the toolbar with the magnifier and "Search", or what is searched now. OK types into the
 * field itself, the TV's keyboard under it; what is typed filters after a short pause; OK puts the cursor on the first
 * result ([results], a selector). An empty text or "Clear" beside the field shows everything again. [wide] is the
 * large field at the top of a screen.
 */
export function SearchEntry(p: {
  id: string;
  value: string;
  /** Where is searched and how (the field's name for a screen reader). */
  entryTitle: string;
  entryHint: string;
  /** In the field while nothing is searched; "Search" when not given. */
  placeholder?: string;
  wide?: boolean;
  /** Kept for callers: the results themselves show how many were found. */
  count?: (query: string) => number;
  /** Where the results are: the first focusable one there gets the cursor after OK. */
  results?: string;
  onDone: (value: string) => void;
}) {
  const { compact } = useLayout();
  const placeholder = p.placeholder ?? t("filterSearch");
  if (compact) {
    return (
      <div class="search-entry">
        <InlineSearch id={p.id} value={p.value} placeholder={placeholder} onChange={p.onDone} />
      </div>
    );
  }
  return (
    <div class={`search-entry${p.wide ? " wide" : ""}`}>
      <SearchField id={p.id} value={p.value} placeholder={placeholder} title={p.entryTitle} hint={p.entryHint}
        results={p.results} onChange={p.onDone} />
      {p.value ? (
        <button class="btn tool search-reset" data-focus={`${p.id}-reset`} onClick={() => { p.onDone(""); setTimeout(() => document.querySelector<HTMLElement>(`[data-focus="${p.id}"]`)?.focus(), 0); }}>
          <Icon name="close" size={20} /><span>{t("searchReset")}</span>
        </button>
      ) : null}
    </div>
  );
}
