import { useMemo, useRef, useState } from "preact/hooks";
import type { ComponentChildren } from "preact";
import { t } from "../i18n";
import { ACCEPT, fsProvider, isPacked, maxBytes, type FileKind } from "../platform/files";
import { FileExplorer } from "./FileExplorer";

/**
 * "Choose a file" in one place: where the app can list folders (Tizen) its own explorer opens; elsewhere the system's file
 * dialog does. [onFile] gets the name and text (of a picture and of an Android copy, the data address) and answers with what is wrong, or null; the system dialog shows that
 * through [onError], the explorer in its own window. Render [node] once next to the row that calls [open].
 */
export function useFilePicker(kind: FileKind, onFile: (name: string, text: string) => Promise<string | null> | string | null, onError?: (message: string | null) => void): { open: () => void; exploring: boolean; node: ComponentChildren } {
  const provider = useMemo(() => fsProvider(), []);
  const [exploring, setExploring] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  const handler = useRef(onFile);
  handler.current = onFile;

  const read = (el: HTMLInputElement) => {
    const file = el.files?.[0];
    el.value = ""; // the same file chosen again is read again
    if (!file) return;
    if (file.size > maxBytes(kind)) { onError?.(t("fxTooBig")); return; }
    const reader = new FileReader();
    reader.onload = () => { void Promise.resolve(handler.current(file.name, String(reader.result ?? ""))).then((e) => onError?.(e)); };
    reader.onerror = () => onError?.(t("fxReadFail"));
    if (kind === "picture" || isPacked(kind, file.name)) reader.readAsDataURL(file); else reader.readAsText(file);
  };

  return {
    exploring,
    open: () => { if (provider) setExploring(true); else input.current?.click(); },
    node: (
      <>
        {provider ? null : <input ref={input} type="file" accept={ACCEPT[kind]} style={{ display: "none" }} onChange={(e) => read(e.currentTarget as HTMLInputElement)} />}
        {provider && exploring ? <FileExplorer provider={provider} kind={kind} onPick={(n, x) => handler.current(n, x)} onClose={() => setExploring(false)} /> : null}
      </>
    ),
  };
}
