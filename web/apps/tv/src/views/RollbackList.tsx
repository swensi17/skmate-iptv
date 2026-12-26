import { useEffect, useRef, useState } from "preact/hooks";
import { t } from "../i18n";
import { OLD_LINE } from "../state/otaStore";
import { InstallError, installPast } from "../state/ownInstall";
import { fetchPast, type PastBuild } from "../state/pastBuilds";
import { goBackTo, packageVersion, type Rollback } from "../state/rollback";
import { note } from "../state/journal";
import { ChoiceList, type Choice } from "./SettingsKit";
import { Spinner } from "./Spinner";
import { faultText } from "./UpdateDialog";

/**
 * «Вернуть прошлую версию»: what the TV keeps goes back at once, the releases before it are fetched first. The list opens
 * with what is kept and grows when the site answers; the focus stays on "Cancel", as nothing here is to happen by a slip.
 */
export function RollbackList({ kept, onClose }: { kept: Rollback; onClose: () => void }) {
  const [past, setPast] = useState<PastBuild[] | null | undefined>(undefined);
  const [busy, setBusy] = useState<{ version: string; share: number } | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const here = useRef(true);
  useEffect(() => {
    void fetchPast(__APP_VERSION__, packageVersion() ?? kept.version, OLD_LINE).then((p) => { if (here.current) setPast(p); });
    return () => { here.current = false; };
  }, []);
  const go = (version: string) => {
    if (version === "") { onClose(); return; }
    if (version === kept.version) { kept.apply(); return; }
    const one = past?.find((p) => p.version === version);
    if (!one || busy) return;
    setFailed(null);
    setBusy({ version, share: 0 });
    installPast(one.version, one.bases, (share) => { if (here.current) setBusy({ version, share }); }).then(
      // Left while it was fetched: nothing starts over by itself.
      (b) => { if (here.current && !goBackTo(b, __APP_BUILD__, OLD_LINE)) throw new InstallError("space", "no note"); },
    ).catch((e: InstallError) => {
      note("update", `back to ${version} not done: ${e.fault}, ${e.message}`);
      if (here.current) { setBusy(null); setFailed(faultText(e.fault) ?? t("epgErrNet")); }
    });
  };
  if (busy) return <div class="set-update-busy"><Spinner class="on" /><span>{t("updateInstalling")}{` ${Math.round(busy.share * 100)}%`}</span></div>;
  const versions = (past ?? []).map((p) => p.version);
  if (versions.indexOf(kept.version) < 0) versions.push(kept.version);
  const options: Array<Choice<string>> = [{ value: "", label: t("confirmCancel") }, ...versions.map((v) => ({ value: v, label: t("setRollbackDo", { v }) }))];
  return (
    <>
      {failed ? <div class="set-update-text error">{failed}</div> : past === null ? <div class="set-update-text">{t("epgErrNet")}</div> : null}
      <ChoiceList idPrefix="back" options={options} value="" onPick={go} onClose={onClose} />
      {past === undefined ? <div class="set-update-busy"><Spinner class="on" /></div> : null}
    </>
  );
}
