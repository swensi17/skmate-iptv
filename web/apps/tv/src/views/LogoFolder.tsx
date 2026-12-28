import { useEffect, useRef, useState } from "preact/hooks";
import type { ComponentChildren } from "preact";
import { focusFirst } from "@skmate/ui";
import { t } from "../i18n";
import { dropFolder, folderCopying, folderInfo, takeFolder, usePictures } from "../state/logoPictures";
import { SIcon } from "./SettingsKit";

/** What the folder has, or how far its copying is; undefined without a folder. */
export function folderLine(): string | undefined {
  const c = folderCopying(), i = folderInfo();
  return c ? `${c.done} / ${c.of}` : i ? t("setLogoFolderCount", { n: i.count }) : undefined;
}

/** The system's dialog for a folder; [children] draws what opens it. */
export function LogoFolderInput(p: { children: (pick: () => void, line: string | undefined) => ComponentChildren; onTrouble: (text: string | null) => void; onTaken?: () => void }) {
  usePictures();
  const input = useRef<HTMLInputElement>(null);
  const here = useRef(true);
  useEffect(() => {
    input.current?.setAttribute("webkitdirectory", "");
    return () => { here.current = false; };
  }, []);
  const take = (el: HTMLInputElement) => {
    const files = Array.from(el.files ?? []);
    el.value = "";
    if (files.length === 0) return;
    void takeFolder(files).then((e) => {
      if (!here.current) return;
      p.onTrouble(e === null ? null : t(e === "empty" ? "setLogoFolderEmpty" : "logoFull"));
      if (e === null) p.onTaken?.();
    });
  };
  return (
    <>
      {p.children(() => { if (!folderCopying()) input.current?.click(); }, folderLine())}
      <input ref={input} type="file" multiple style={{ display: "none" }} onChange={(e) => take(e.currentTarget as HTMLInputElement)} />
    </>
  );
}

/** Settings › Folder of logos: choose it, or take it away. */
export function LogoFolderEditor(p: { close: () => void }) {
  const [trouble, setTrouble] = useState<string | null>(null);
  useEffect(() => { setTimeout(() => focusFirst(document, "lf-pick"), 0); }, []);
  return (
    <>
      <div class="set-editor-sub" role={trouble ? "alert" : undefined}>{trouble ?? t("setLogoFolderHint")}</div>
      <div class="set-choices" onKeyDown={(e) => { if (e.key === "ArrowLeft" || e.keyCode === 37) { e.preventDefault(); e.stopPropagation(); p.close(); } }}>
        <LogoFolderInput onTrouble={setTrouble}>
          {(pick, line) => (
            <>
              <button class="st-focusable set-choice" data-focus="lf-pick" onClick={() => { setTrouble(null); pick(); }}>
                <span class="set-ticon"><SIcon name="FOLDER" size={34} /></span>
                <span class="set-choice-body"><span class="set-choice-label">{t("setLogoFolderPick")}</span>{line ? <span class="set-choice-desc">{line}</span> : null}</span>
              </button>
              {folderInfo() && !folderCopying() ? (
                <button class="st-focusable set-choice" data-focus="lf-drop" onClick={() => { void dropFolder(); focusFirst(document, "lf-pick"); }}>
                  <span class="set-ticon"><SIcon name="TRASH" size={34} /></span>
                  <span class="set-choice-body"><span class="set-choice-label">{t("setLogoFolderDrop")}</span></span>
                </button>
              ) : null}
            </>
          )}
        </LogoFolderInput>
      </div>
    </>
  );
}
