import { useEffect, useState } from "preact/hooks";
import { Button, focusFirst } from "@skmate/ui";
import { t } from "../i18n";
import { buildBackup, parseBackup, type Backup } from "../state/backup";
import { exchangeCopy, TooBig } from "../state/phoneCopy";
import { CodeCard } from "./CodeCard";
import { apply, Coming, Note, SAY_AFTER_MS, StepWindow } from "./TvSync";

/** A backup to a file on the phone ("save"), or from one ("load"): a QR and one line; nothing is replaced here without OK. */
export function PhoneCopy({ way, onClose }: { way: "save" | "load"; onClose: () => void }) {
  const [code, setCode] = useState<{ link: string; until: number } | null>(null);
  const [fault, setFault] = useState<string | null>(null);
  const [came, setCame] = useState<Backup | null>(null);
  const [note, setNote] = useState<{ text: string; error?: boolean } | null>(null);
  const [round, setRound] = useState(0);
  useEffect(() => {
    let live = true;
    const stop = typeof AbortController === "function" ? new AbortController() : null;
    const missed = () => { if (live) setFault(t("sa_settings_tg_remote_failed")); };
    setFault(null); setCode(null);
    // A network that swallows the request answers nothing for a long while: said early, while the asking goes on and its code still shows.
    const late = setTimeout(missed, SAY_AFTER_MS);
    void exchangeCopy({
      ...(way === "save" ? { text: JSON.stringify(buildBackup(localStorage), null, 1) } : {}),
      takes: (text) => parseBackup(text) !== null, live: () => live, signal: stop?.signal,
      onQr: (qr) => { clearTimeout(late); setFault(null); setCode(qr); }, onMissed: missed, onWrong: () => setNote({ text: t("syncBad"), error: true }),
    }).then((text) => { const b = text !== null && live ? parseBackup(text) : null; if (b) { setNote(null); setCame(b); } },
      (e) => { clearTimeout(late); if (live) { setCode(null); setFault(e instanceof TooBig ? t("bkPhoneBig") : t("sa_settings_tg_remote_failed")); } });
    return () => { live = false; clearTimeout(late); stop?.abort(); };
  }, [round]);
  useEffect(() => { setTimeout(() => focusFirst(document, came ? "ts-yes" : fault ? "ts-retry" : "ts-done"), 0); }, [came === null, fault === null]);

  if (came) {
    const again = () => { setCame(null); setNote(null); setRound((n) => n + 1); };
    return (
      <StepWindow title={t("syncConfirmTitle")} body={t("bkAskBody")} onClose={again}
        buttons={<><Button small id="ts-no" text={t("sa_common_cancel")} onClick={again} /><Button small id="ts-yes" text={t("sa_settings_backup_restore_action")} onClick={() => setNote(apply(came) ? { text: t("syncDone") } : { text: t("syncFailed"), error: true })} /></>}>
        <Coming backup={came} />
        {note ? <Note {...note} /> : null}
      </StepWindow>
    );
  }
  return (
    <StepWindow title={t(way === "save" ? "bkPhoneSave" : "bkPhoneLoad")} onClose={onClose}
      buttons={<>{fault ? <Button small id="ts-retry" text={t("playerRetry")} onClick={() => setRound((n) => n + 1)} /> : null}<Button small id="ts-done" text={t("done")} onClick={onClose} /></>}>
      {fault ? <Note text={fault} error /> : code ? <CodeCard key={code.link} big qr={code.link} code="" until={code.until} hint={t(way === "save" ? "bkPhoneSaveHint" : "bkPhoneLoadHint")} /> : <CodeCard big loading bare code="" hint={t("phoneGetting")} />}
      {note ? <Note {...note} /> : null}
    </StepWindow>
  );
}
