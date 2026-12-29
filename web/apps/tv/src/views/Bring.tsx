import { useEffect, useRef, useState } from "preact/hooks";
import type { ComponentChildren } from "preact";
import { Button, Icon, Popup, useOwnBack } from "@skmate/ui";
import { t } from "../i18n";
import { copiedPlaylist } from "../platform/clipboard";
import { EXTENSIONS, MAX_FILE_BYTES, wanted } from "../platform/files";
import { maybePlaylist, nameOfFile } from "../state/localFiles";
import { OverSheet } from "./SettingsKit";
import "./textEntry.css";

/** What the window of the computer app was given (ui/bridge/window.js): a file or a text dropped on it, or Ctrl+V. */
interface Brought { file?: File; text?: string }
interface Asked { name: string; add: (name: string) => Promise<string | null> | string | null }

const hostOf = (link: string): string => { try { return new URL(link).hostname; } catch { return ""; } };

/** The name of the playlist, chosen whole: typing replaces it. Enter adds the playlist, Esc closes the window. */
function NameWindow(p: { asked: Asked; onDone: (name: string) => void; onClose: () => void }) {
  const root = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  useOwnBack(root, p.onClose);
  useEffect(() => { input.current?.focus(); input.current?.select(); }, [p.asked]);
  const done = () => p.onDone(input.current?.value.trim() || p.asked.name);
  return (
    <OverSheet app>
      <div ref={root}>
        <Popup title={t("plNameTitle")} width={820} onClose={p.onClose} returnFocus
          buttons={(
            <>
              <Button small className="entry-cancel" id="entry-cancel" text={t("confirmCancel")} onClick={p.onClose} />
              <Button small className="entry-done" id="entry-done" text={t("phoneConfirmAdd")} onClick={done} />
            </>
          )}>
          <label class="st-field entry-row entry-box on">
            <span class="st-setting-icon"><Icon name="edit" size={32} /></span>
            <span class="st-setting-body">
              <input key={p.asked.name} ref={input} class="st-field-input solo" data-focus="entry-field" defaultValue={p.asked.name} placeholder={t("entTypeHere")}
                autocomplete="off" spellcheck={false} onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); done(); } }} />
            </span>
          </label>
        </Popup>
      </div>
    </OverSheet>
  );
}

/**
 * A playlist brought to the window is added once its name is agreed to: Enter takes it, Esc adds nothing. The address is
 * shown by its server only, as the name offered, since it may hold a login. A text that is no playlist, pasted by chance, does nothing.
 */
export function useBring(p: {
  /** The screens can take a playlist now: no lock, no wizard, no film. */
  on: boolean;
  add: (link: string, name?: string) => string | null;
  addFile: (fileName: string, text: string, kind?: undefined, name?: string) => Promise<string | null>;
  onAdded: () => void;
  onError: (message: string) => void;
}): { open: boolean; node: ComponentChildren } {
  const [asked, setAsked] = useState<Asked | null>(null);
  const now = useRef(p);
  now.current = p;
  useEffect(() => {
    const ofText = (name: string, text: string) => setAsked({ name: nameOfFile(name), add: (as) => now.current.addFile(name, text, undefined, as) });
    const onBring = (e: Event) => {
      const { file, text } = (e as CustomEvent<Brought>).detail;
      const { on, onError } = now.current;
      if (!on) return;
      if (file) {
        if (!wanted(file.name, EXTENSIONS.playlist)) { onError(t("srcFileBad")); return; }
        if (file.size > MAX_FILE_BYTES) { onError(t("fxTooBig")); return; }
        file.text().then((x) => { if (maybePlaylist(x)) ofText(file.name, x); else onError(t("srcFileBad")); }, () => onError(t("fxReadFail")));
        return;
      }
      const found = copiedPlaylist(text);
      if (found?.kind === "link") setAsked({ name: hostOf(found.link), add: (as) => now.current.add(found.link, as) });
      else if (found) ofText("M3U", found.text);
    };
    window.addEventListener("skmate:bring", onBring);
    return () => window.removeEventListener("skmate:bring", onBring);
  }, []);
  return {
    open: asked !== null,
    node: asked ? (
      <NameWindow asked={asked} onClose={() => setAsked(null)} onDone={(name) => {
        setAsked(null);
        void Promise.resolve(asked.add(name)).then((wrong) => { if (wrong) p.onError(wrong); else p.onAdded(); });
      }} />
    ) : null,
  };
}
