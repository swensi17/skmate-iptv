import { useEffect, useState } from "preact/hooks";
import { Button, focusFirst } from "@skmate/ui";
import { t } from "../i18n";
import { buildBackup, parseBackup, type Backup } from "../state/backup";
import { copyCode, copyLink, leaveCopy, openCopy, TooBig } from "../state/phoneCopy";
import { patiently, relayWaitRaw, type RelayCode, untilCode } from "../state/phoneRelay";
import { leaveWay } from "../state/ways";
import { CodeCard } from "./CodeCard";
import { apply, Coming, Note, StepWindow } from "./TvSync";

/** A backup to a file on the phone ("save"), or from one ("load"): a QR and one line; nothing is replaced here without OK. */
export function PhoneCopy({ way, onClose }: { way: "save" | "load"; onClose: () => void }) {
  const [code, setCode] = useState<RelayCode | null>(null);
  const [fault, setFault] = useState<string | null>(null);
  const [came, setCame] = useState<Backup | null>(null);
  const [note, setNote] = useState<{ text: string; error?: boolean } | null>(null);
  const [round, setRound] = useState(0);
  useEffect(() => {
    let live = true;
    const stop = typeof AbortController === "function" ? new AbortController() : null;
    const missed = () => { if (live) setFault(t("sa_settings_tg_remote_failed")); };
    setFault(null); setCode(null);
    void (async () => {
      try {
        for (;;) {
          const c = await untilCode(() => copyCode(stop?.signal), () => live, missed);
          if (!live || !c) return;
          if (way === "save") {
            await patiently(() => leaveCopy(c, JSON.stringify(buildBackup(localStorage), null, 1)), () => live, 2);
            if (!live) return;
            setFault(null); setCode(c);
            // The code runs out: a new one with the same copy, so the QR on the screen always works.
            await new Promise<void>((ok) => { setTimeout(ok, Math.max(30_000, c.until * 1000 - Date.now() - 20_000)); });
            if (!live) return;
            continue;
          }
          setFault(null); setCode(c);
          for (;;) {
            let got: Awaited<ReturnType<typeof relayWaitRaw>>;
            try { got = await patiently(() => relayWaitRaw(c, stop?.signal), () => live); } catch (e) {
              if (!live || !leaveWay(c.way, true)) throw e;
              break; // this server fell silent: a code of another
            }
            if (!live) return;
            if (got === "gone") break;
            if (!got) continue;
            const b = parseBackup((await openCopy(c, got)) ?? "");
            if (!live) return;
            if (b) { setNote(null); setCame(b); return; }
            setNote({ text: t("syncBad"), error: true });
            break; // sealed with something else, or not a copy: a new code
          }
        }
      } catch (e) { if (live) { setCode(null); setFault(e instanceof TooBig ? t("bkPhoneBig") : t("sa_settings_tg_remote_failed")); } }
    })();
    return () => { live = false; stop?.abort(); };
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
      {fault ? <Note text={fault} error /> : code ? <CodeCard key={code.code} big qr={copyLink(code, way)} code="" until={code.until} hint={t(way === "save" ? "bkPhoneSaveHint" : "bkPhoneLoadHint")} /> : <div class="ts-wait" />}
      {note ? <Note {...note} /> : null}
    </StepWindow>
  );
}
