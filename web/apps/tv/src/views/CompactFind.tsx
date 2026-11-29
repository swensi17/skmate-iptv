import { Icon } from "@skmate/ui";
import { t } from "../i18n";

/**
 * A real text field for a finger-driven screen (Sport, Films, Series in the compact layout): the soft keyboard opens on the field itself,
 * a 48 px clear button sits at its end, Enter closes the keyboard. The TV keeps the popup entry (SearchField, SearchEntry). Classes: screens.css.
 */
export function CompactFind(p: { id: string; value: string; placeholder: string; label: string; onChange: (v: string) => void; className?: string }) {
  return (
    <div class={`cfind${p.className ? ` ${p.className}` : ""}`}>
      <label class="cfind-field">
        <Icon name="search" size={22} />
        <input
          class="cfind-input" type="text" inputMode="text" enterKeyHint="search" autocomplete="off" autocorrect="off" autocapitalize="off" spellcheck={false}
          placeholder={p.placeholder} aria-label={p.label} value={p.value} data-focus={p.id}
          onInput={(e) => p.onChange((e.currentTarget as HTMLInputElement).value)}
          onKeyDown={(e) => { if (e.key === "Enter" || e.keyCode === 13) { e.preventDefault(); (e.currentTarget as HTMLInputElement).blur(); } }}
        />
        {p.value ? (
          <button type="button" class="cfind-clear" data-focus={`${p.id}-reset`} aria-label={t("searchReset")} onClick={() => p.onChange("")}><Icon name="close" size={22} /></button>
        ) : null}
      </label>
    </div>
  );
}
