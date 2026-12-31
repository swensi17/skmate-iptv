import { useEffect, useState } from "preact/hooks";
import { Button, focusFirst } from "@skmate/ui";
import { t } from "../i18n";
import { buildBackup, type Backup } from "../state/backup";
import { copyLike, keepLeft, type Left, readCopy, unableWhy } from "../state/androidBackup";
import { exchangeCopy, TooBig } from "../state/phoneCopy";
import { CodeCard } from "./CodeCard";
import { apply, Coming, Note, SAY_AFTER_MS, StepWindow } from "./TvSync";
import { TextEntry } from "./TextEntry";

/** A backup to a file on the phone ("save"), or from one ("load"): a QR and one line; nothing is replaced here without OK. */
export function PhoneCopy({ way, onClose }: { way: "save" | "load"; onClose: () => void }) {
  const [code, setCode] = useState<{ link: string; until: number } | null>(null);
  const [fault, setFault] = useState<string | null>(null);
  const [came, setCame] = useState<{ copy: Backup; android: boolean; left: Left } | null>(null);
  const [locked, setLocked] = useState<{ text: string; wrong: boolean } | null>(null);
  const [note, setNote] = useState<{ text: string; error?: boolean } | null>(null);
  const [round, setRound] = useState(0);
  const restore = (c: { copy: Backup; left: Left }) => { const ok = apply(c.copy); if (ok) keepLeft(c.left); return ok; };
  /** Not a copy after all: a new code. */
  const reopen = () => { setCame(null); setLocked(null); setNote(null); setRound((n) => n + 1); };
  const take = async (text: string, live: () => boolean, password?: string) => {
    const got = await readCopy(text, localStorage, password);
    if (!live()) return;
    if (got === "password" || got === "wrong") setLocked({ text, wrong: got === "wrong" });
    else if (got === "unable") { reopen(); setNote({ text: t(unableWhy()), error: true }); }
    else if (got) { setNote(null); setCame(got); } else { reopen(); setNote({ text: t("syncBad"), error: true }); }
  };
  useEffect(() => {
    let live = true;
    const stop = typeof AbortController === "function" ? new AbortController() : null;
    const missed = () => { if (live) setFault(t("sa_settings_tg_remote_failed")); };
    setFault(null); setCode(null);
    // A network that swallows the request answers nothing for a long while: said early, while the asking goes on and its code still shows.
    const late = setTimeout(missed, SAY_AFTER_MS);
    void exchangeCopy({
      ...(way === "save" ? { text: JSON.stringify(buildBackup(localStorage), null, 1) } : {}),
      takes: copyLike, live: () => live, signal: stop?.signal,
      onQr: (qr) => { clearTimeout(late); setFault(null); setCode(qr); }, onMissed: missed, onWrong: () => setNote({ text: t("syncBad"), error: true }),
    }).then((text) => { if (text !== null && live) return take(text, () => live); },
      (e) => { clearTimeout(late); if (live) { setCode(null); setFault(e instanceof TooBig ? t("bkPhoneBig") : t("sa_settings_tg_remote_failed")); } });
    return () => { live = false; clearTimeout(late); stop?.abort(); };
  }, [round]);
  useEffect(() => { setTimeout(() => focusFirst(document, came ? "ts-yes" : fault ? "ts-retry" : "ts-done"), 0); }, [came === null, fault === null]);

  if (locked) {
    return <TextEntry key={String(locked.wrong)} title={t("sa_setup_password")} hint={t(locked.wrong ? "bkWrong" : "bkPhoneLoad")} value="" type="password" onCancel={reopen}
      onDone={(v, how) => { const { text } = locked; if (!v || how === "back") { reopen(); return; } setLocked(null); void take(text, () => true, v); }} />;
  }
  if (came) {
    const again = reopen;
    return (
      <StepWindow title={t("syncConfirmTitle")} {...(came.android ? {} : { body: t("bkAskBody") })} onClose={again}
        buttons={<><Button small id="ts-no" text={t("sa_common_cancel")} onClick={again} /><Button small id="ts-yes" text={t("sa_settings_backup_restore_action")} onClick={() => setNote(restore(came) ? { text: t("syncDone") } : { text: t("syncFailed"), error: true })} /></>}>
        <Coming backup={came.copy} />
        {note ? <Note {...note} /> : null}
      </StepWindow>
    );
  }
  return (
    <StepWindow title={t(way === "save" ? "bkPhoneSave" : "bkPhoneLoad")} {...(way === "save" ? { body: t("bkPasswords") } : {})} onClose={onClose}
      buttons={<>{fault ? <Button small id="ts-retry" text={t("playerRetry")} onClick={() => setRound((n) => n + 1)} /> : null}<Button small id="ts-done" text={t("done")} onClick={onClose} /></>}>
      {fault ? <Note text={fault} error /> : code ? <CodeCard key={code.link} big qr={code.link} code="" until={code.until} hint={t(way === "save" ? "bkPhoneSaveHint" : "bkPhoneLoadHint")} /> : <CodeCard big loading bare code="" hint={t("phoneGetting")} />}
      {note ? <Note {...note} /> : null}
    </StepWindow>
  );
}
