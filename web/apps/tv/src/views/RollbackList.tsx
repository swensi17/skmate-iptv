import { useEffect, useRef, useState } from "preact/hooks";
import { t } from "../i18n";
import { buildBackup } from "../state/backup";
import { note } from "../state/journal";
import { holdBuild, isKept, OLD_LINE } from "../state/otaStore";
import { InstallError, installPast } from "../state/ownInstall";
import { fetchPast, type PastBuild } from "../state/pastBuilds";
import { goBackTo, packageVersion, rollbackTarget, type Rollback } from "../state/rollback";
import { saveCopy } from "../state/savedCopies";
import { compareVersions } from "../state/updates";
import { ChoiceList, type Choice } from "./SettingsKit";
import { Spinner } from "./Spinner";
import { faultText } from "./faultText";

/** What is offered: the version the TV keeps and every release on GitHub before the one running; one that cannot be taken says why. */
export function versionChoices(kept: Rollback | null, own: string | null, past: readonly PastBuild[]): Array<Choice<string>> {
  const rows = past.slice();
  for (const v of [kept?.version, own]) {
    if (v && !rows.some((p) => p.version === v)) rows.push({ version: v, bases: [] });
  }
  rows.sort((a, b) => compareVersions(b.version, a.version));
  return [{ value: "", label: t("confirmCancel") }, ...rows.map((p): Choice<string> => (p.bar && p.version !== kept?.version
    ? { value: p.version, label: p.version, desc: t(p.bar === "file" ? "backNoFile" : "backPackage"), off: true }
    : { value: p.version, label: t("setRollbackDo", { v: p.version }) }))];
}

/**
 * «Другие версии»: what the TV keeps goes back at once, any other is fetched first. The list opens with what is kept and
 * grows when GitHub answers; the focus stays on "Cancel", as nothing here is to happen by a slip. The playlists and the
 * settings stay where they are, and a copy of them is kept before a version is changed.
 */
export function RollbackList({ onClose }: { onClose: () => void }) {
  const [kept] = useState<Rollback | null>(() => rollbackTarget(__APP_BUILD__));
  // The version inside the package, when a later one runs over it.
  const [own] = useState<string | null>(() => (kept ? packageVersion() : null));
  const [past, setPast] = useState<PastBuild[] | null | undefined>(undefined);
  const [busy, setBusy] = useState<{ version: string; share: number } | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const here = useRef(true);
  useEffect(() => {
    void fetchPast(__APP_VERSION__, packageVersion() ?? __APP_VERSION__, OLD_LINE).then((p) => { if (here.current) setPast(p); });
    return () => { here.current = false; };
  }, []);
  const copy = () => saveCopy(buildBackup(localStorage)).catch((e: unknown) => { note("backup", `before going back: ${(e as Error | null)?.message ?? e}`); });
  const go = (version: string) => {
    if (version === "") { onClose(); return; }
    if (busy) return;
    if (kept && version === kept.version) { holdBuild(kept.build); setBusy({ version, share: 0 }); void copy().then(() => { if (here.current) kept.apply(); }); return; }
    if (version === own) { setBusy({ version, share: 0 }); void copy().then(() => { if (here.current && !goBackTo(null, __APP_BUILD__, OLD_LINE)) { setBusy(null); setFailed(faultText("space")); } }); return; }
    const one = past?.find((p) => p.version === version);
    if (!one || one.bar) return;
    setFailed(null);
    setBusy({ version, share: 0 });
    const fetchOne = () => installPast(one.version, one.bases, (share) => { if (here.current) setBusy({ version, share }); });
    fetchOne().then(async (b) => {
      // Left while it was fetched: nothing starts over by itself.
      if (!here.current) return;
      await copy();
      // The shell sweeps what it has no note of 20 s after a start, once: what it took is fetched again.
      if (!(await isKept(b.build))) { await fetchOne(); if (!(await isKept(b.build))) throw new InstallError("space", "files gone"); }
      if (!here.current) return;
      if (here.current && !goBackTo(b, __APP_BUILD__, OLD_LINE)) throw new InstallError("space", "no note");
    }).catch((e: InstallError) => {
      note("update", `back to ${version} not done: ${e.fault}, ${e.message}`);
      if (here.current) { setBusy(null); setFailed(faultText(e.fault) ?? t("epgErrNet")); }
    });
  };
  if (busy) return <div class="set-update-busy"><Spinner class="on" /><span>{t("updateInstalling")}{` ${Math.round(busy.share * 100)}%`}</span></div>;
  return (
    <>
      {failed ? <div class="set-update-text error">{failed}</div> : past === null ? <div class="set-update-text">{t("epgErrNet")}</div> : null}
      <ChoiceList idPrefix="back" options={versionChoices(kept, own, past ?? [])} value="" onPick={go} onClose={onClose} />
      {past === undefined ? <div class="set-update-busy"><Spinner class="on" /></div> : null}
    </>
  );
}
