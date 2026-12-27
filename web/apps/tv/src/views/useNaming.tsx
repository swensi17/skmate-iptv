import { useState } from "preact/hooks";
import type { ComponentChildren } from "preact";
import { t } from "../i18n";
import { TextEntry } from "./TextEntry";

interface Asked { name: string; add: (name: string) => Promise<string | null> | string | null }

/**
 * A playlist from a file or the clipboard says no name of its own (#5676): it is asked before the playlist is added, with
 * a fitting one already typed, so OK alone goes on. Cancel adds nothing. What is wrong with the playlist goes to [onError].
 */
export function useNaming(onError: (message: string | null) => void, onClosed?: () => void): { ask: (name: string, add: Asked["add"]) => void; node: ComponentChildren } {
  const [asked, setAsked] = useState<Asked | null>(null);
  const close = () => { setAsked(null); if (onClosed) setTimeout(onClosed, 0); };
  return {
    ask: (name, add) => setAsked({ name, add }),
    node: asked ? (
      <TextEntry title={t("plNameTitle")} hint="" value={asked.name} icon="playlist" onCancel={close}
        onDone={(v) => { const { add, name } = asked; close(); void Promise.resolve(add(v || name)).then(onError); }} />
    ) : null,
  };
}
