import { useEffect, useRef, useState } from "preact/hooks";
import { Button, focusFirst, Icon, Popup, useOwnBack } from "@skmate/ui";
import { t } from "../i18n";
import { boldPieces, fetchNotes, readNotes, type NoteLine } from "../state/releaseNotes";
import { shellOutdated } from "../state/shellUpdates";
import type { Release } from "../state/updates";
import type { UpdateState } from "../state/useUpdates";
import { Spinner } from "./Spinner";
import { tf, OverSheet } from "./SettingsKit";
import { faultText } from "./faultText";

/** Android UpdateDialog.kt: Up / Down scroll the notes by 200 px while focus stays on the buttons; at either end the arrow is left alone. */
const NOTES_STEP = 200;

/** The release's version and what is new in it, as UpdateDialog.kt's Available state draws them: words alone, and what does not fit is scrolled, with a bar and an arrow to say so. */
function Notes({ release }: { release: Release }) {
  const notes = useRef<HTMLDivElement>(null);
  const [lines, setLines] = useState<NoteLine[]>(() => readNotes(release.notes ?? ""));
  const [view, setView] = useState({ top: 0, share: 1, end: true });
  const look = () => {
    const el = notes.current;
    if (el && el.scrollHeight > 0) setView({ top: el.scrollTop / el.scrollHeight, share: el.clientHeight / el.scrollHeight, end: el.scrollTop + el.clientHeight >= el.scrollHeight - 1 });
  };
  const move = (by: number) => { const el = notes.current; if (el) { el.scrollTop += by; look(); } };
  useEffect(() => {
    let here = true;
    const own = readNotes(release.notes ?? "");
    setLines(own);
    // A release put out before the notes went with it: its page on GitHub says them.
    if (own.length === 0) void fetchNotes(release.version).then((l) => { if (here) setLines(l); });
    return () => { here = false; };
  }, [release.version, release.notes]);
  useEffect(look, [lines]);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const el = notes.current;
      if (!el) return;
      const down = e.key === "ArrowDown" || e.keyCode === 40;
      const up = e.key === "ArrowUp" || e.keyCode === 38;
      if (!down && !up) return;
      const canForward = el.scrollTop + el.clientHeight < el.scrollHeight - 1;
      const canBackward = el.scrollTop > 0;
      if (down ? !canForward : !canBackward) return;
      e.preventDefault(); e.stopPropagation();
      move(down ? NOTES_STEP : -NOTES_STEP);
    };
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, []);
  return (
    <div class="set-update">
      <div class="set-update-version">{tf("sa_update_available_version", release.version, __APP_VERSION__)}</div>
      {lines.length > 0 ? (
        <>
          <div class="set-label">{t("sa_update_whats_new")}</div>
          <div class="set-update-box">
            <div class="set-update-notes" ref={notes} tabIndex={-1} onScroll={look}>
              {lines.map((l, i) => <div key={i} class={l.kind}>{boldPieces(l.text).map((x, j) => (x.bold ? <b key={j}>{x.text}</b> : x.text))}</div>)}
            </div>
            {view.share < 1 ? <div class="set-update-bar"><i style={{ top: `${view.top * 100}%`, height: `${view.share * 100}%` }} /></div> : null}
          </div>
          {view.share < 1 ? <div class={`set-update-more${view.end ? " end" : ""}`} onClick={() => move(NOTES_STEP)}><Icon name="chevron" size={30} /></div> : null}
        </>
      ) : null}
    </div>
  );
}

/** How far the TV's download is, " 42 %", once it has begun. */
const percent = (share: number | undefined): string => (share && share > 0 && share < 1 ? ` ${Math.round(share * 100)} %` : "");

/** A new version is out (found by itself): install it now, or leave it until the next start. Focus starts on Update now. */
export function UpdateDialog(p: { release: Release; installing: boolean; progress?: number; failed?: Extract<UpdateState, { kind: "failed" }> | null; onInstall: () => void; onLater: () => void }) {
  const root = useRef<HTMLDivElement>(null);
  // Back while it installs hides the dialog: the download goes on, and the new version starts at the next start.
  useOwnBack(root, p.onLater);
  useEffect(() => { setTimeout(() => focusFirst(document, "update-ok"), 0); }, [p.failed]);
  // It comes up by itself over a screen that may still be loading, and that screen then took the focus: the cursor
  // was behind the dialog and "Update now" could not be pressed (#3956). The focus is brought back while it is on top.
  useEffect(() => {
    const hold = () => {
      const box = root.current;
      if (!box || box.contains(document.activeElement)) return;
      const modals = document.querySelectorAll("[data-modal]");
      const top = modals[modals.length - 1];
      if (top && !box.contains(top)) return;
      box.querySelector<HTMLElement>('[data-focus="update-ok"]')?.focus();
    };
    document.addEventListener("focusin", hold);
    window.addEventListener("keydown", hold, true);
    return () => { document.removeEventListener("focusin", hold); window.removeEventListener("keydown", hold, true); };
  }, []);
  return (
    <OverSheet>
      <div ref={root}>
        <Popup title={t("sa_update_title")} width={900} onClose={p.onLater} returnFocus
          buttons={p.installing ? undefined : (
            <>
              <Button small id="update-later" text={t("sa_update_later")} onClick={p.onLater} />
              <Button small id="update-ok" text={t(p.failed ? "sa_update_try_again" : "sa_update_now")} onClick={p.onInstall} />
            </>
          )}>
          {p.installing ? <div class="set-update-busy"><Spinner class="on" /><span>{t("updateInstalling")}{percent(p.progress)}</span></div> : p.failed ? <Failed state={p.failed} /> : <Notes release={p.release} />}
        </Popup>
      </div>
    </OverSheet>
  );
}

/** Where the TV packages are. */
const PACKAGE_URL = "github.com/swensi17/skmate-tv";

/** What stood in the way, in words; the shell's own words small under them, for a photo sent to us. */
function Failed({ state: s }: { state: Extract<UpdateState, { kind: "failed" }> }) {
  const why = faultText(s.fault);
  return (
    <div class="set-update-text error">
      <div>{t("updFailed", { version: s.release.version })}</div>
      {why ? <div>{why}</div> : null}
      {shellOutdated() && s.fault !== "net" && s.fault !== "space" ? <div>{t("updOldPackage", { url: PACKAGE_URL })}</div> : null}
      {s.detail ? <div class="set-update-detail">{s.detail}</div> : null}
    </div>
  );
}

/**
 * Общие настройки › Проверить обновления (UpdateDialog.kt): the check runs as it opens; checking, up to date, a new
 * version (Позже / Обновить сейчас), installing, failed (Закрыть / Попробовать ещё раз). A web app updates by loading
 * the new build, so "install" reloads the page.
 */
export function UpdatePopup(p: { state: UpdateState; check: () => void; install: () => void; onClose: () => void; /** The list of the other versions, where there is one. */ onVersions?: () => void }) {
  const root = useRef<HTMLDivElement>(null);
  useOwnBack(root, p.onClose);
  useEffect(() => { p.check(); }, []);
  const s = p.state;
  useEffect(() => { setTimeout(() => focusFirst(document, s.kind === "found" ? "upd-now" : s.kind === "failed" ? "upd-retry" : "upd-close"), 0); }, [s.kind]);
  const busy = s.kind === "checking" || s.kind === "idle" || s.kind === "installing";
  const close = <Button small id="upd-close" text={t("sa_settings_close")} onClick={p.onClose} />;
  const others = p.onVersions ? <Button small id="upd-versions" text={t("setRollback")} onClick={p.onVersions} /> : null;
  const buttons = busy ? undefined : s.kind === "found" ? (
    <>{others}<Button small id="upd-later" text={t("sa_update_later")} onClick={p.onClose} /><Button small id="upd-now" text={t("sa_update_now")} onClick={p.install} /></>
  ) : s.kind === "failed" ? (
    <>{others}{close}<Button small id="upd-retry" text={t("sa_update_try_again")} onClick={p.install} /></>
  ) : <>{others}{close}</>;
  return (
    <OverSheet>
      <div ref={root}>
        <Popup title={t("sa_update_title")} width={900} onClose={p.onClose} returnFocus buttons={buttons}>
          {busy ? (
            <div class="set-update-busy"><Spinner class="on" /><span>{s.kind === "installing" ? t("updateInstalling") + percent(s.progress) : t("sa_update_checking")}</span></div>
          ) : s.kind === "found" ? <Notes release={s.release} />
            : s.kind === "failed" ? <Failed state={s} />
              : s.kind === "unreachable" ? <div class="set-update-text">{t("updUnreachable")}</div>
                : <div class="set-update-text">{tf("sa_update_latest", __APP_VERSION__)}</div>}
        </Popup>
      </div>
    </OverSheet>
  );
}
