import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst } from "@skmate/ui";
import { t } from "../i18n";
import { desktop } from "../state/desktop";
import { canSeal } from "../state/pairCrypto";
import { buildBackup, parseBackup, restoreBackup } from "../state/backup";
import { readCopy } from "../state/androidBackup";
import { copyFault, copyTime, saveCopy, savedCopies, type SavedCopy } from "../state/savedCopies";
import { loadFavorites } from "../state/favorites";
import { loadHistory } from "../state/history";
import { note } from "../state/journal";
import { detectPlatform } from "../platform";
import { canPickFiles } from "../platform/files";
import { Confirm } from "./Confirm";
import { pl, SRow, tf } from "./SettingsKit";
import { PhoneCopy } from "./PhoneCopy";
import { SyncDialog } from "./SyncDialog";
import { TextEntry } from "./TextEntry";
import { useFilePicker } from "./useFilePicker";

/** How many playlists a copy holds, in every profile. */
function playlistCount(items: Record<string, string>): number {
  let n = 0;
  for (const k of Object.keys(items)) {
    if (!/^skmate\.playlists\.v1/.test(k)) continue;
    try { n += (JSON.parse(items[k] as string) as { list?: unknown[] }).list?.length ?? 0; } catch { /* unreadable */ }
  }
  return n;
}

/**
 * Резервная копия и восстановление (BackupScreen.kt): the status line (not focusable), then the rows. A copy is kept on
 * this device and listed with its date (state/savedCopies.ts); a browser gets it as a file too, and can restore from one.
 * Sending to and restoring from another device is the sync window.
 */
export function BackupPanel({ playlists }: { playlists: number }) {
  const [status, setStatus] = useState<{ text: string; error?: boolean; ok?: boolean } | null>(null);
  // The line goes under the last row, below the fold of a TV: the page scrolls to show it whole (it was cut, webOS #1869).
  const statusBox = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const el = statusBox.current;
    if (!el) return;
    try { el.scrollIntoView({ block: "nearest" }); } catch { el.scrollIntoView(false); }
  }, [status?.text]);
  const [sync, setSync] = useState(false);
  const [phone, setPhone] = useState<"save" | "load" | null>(null);
  const favs = loadFavorites().size;
  const history = loadHistory().length;

  const [copies, setCopies] = useState<SavedCopy[]>([]);
  const [asked, setAsked] = useState<SavedCopy | null>(null);
  useEffect(() => { void savedCopies().then(setCopies); }, []);

  const save = async () => {
    const backup = buildBackup(localStorage);
    setStatus({ text: t("sa_settings_backup_working") }); // making room on a full TV takes seconds
    let why: unknown = null;
    const kept = await saveCopy(backup).then(() => true, (e: unknown) => { why = e; note("backup", `not kept: ${String((e as Error | null)?.name ?? "")} ${String((e as Error | null)?.message ?? e)}`.slice(0, 120)); return false; });
    setCopies(await savedCopies());
    // A TV's browser takes no file, whatever it says: the copy above is the backup there.
    if (detectPlatform() !== "browser") {
      setStatus(kept ? { text: t("bkSavedHere"), ok: true } : { text: t(copyFault(why)), error: true });
      return;
    }
    try {
      const blob = new Blob([JSON.stringify(backup, null, 1)], { type: "application/json" });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `skmate-backup-${new Date().toISOString().slice(0, 10)}.json`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
      setStatus({ text: tf("sa_settings_backup_saved_to", a.download), ok: true });
    } catch {
      setStatus({ text: t("sa_settings_backup_export_error"), error: true });
    }
  };

  /** An Android copy saved with a password: its file waits for it. */
  const [locked, setLocked] = useState<{ name: string; text: string; wrong: boolean } | null>(null);

  const load = async (name: string, text: string, password?: string): Promise<string | null> => {
    setStatus({ text: t("sa_settings_backup_working") });
    const read = await readCopy(text, localStorage, password);
    if (read === "password" || read === "wrong") { setStatus(null); setLocked({ name, text, wrong: read === "wrong" }); return null; }
    if (read && read.left > 0) note("backup", `android copy: ${read.left} playlists not usable here`);
    const backup = read?.copy;
    if (!backup) { setStatus({ text: t("sa_settings_backup_read_error"), error: true }); return t("sa_settings_backup_read_error"); }
    const n = restoreBackup(backup, localStorage);
    if (n === 0) { setStatus({ text: t("sa_settings_backup_read_error"), error: true }); return t("sa_settings_backup_read_error"); }
    setStatus({ text: pl("sa_settings_backup_restored", n), ok: true });
    setTimeout(() => location.reload(), 900); // the restored profile, playlists and settings take effect from a clean start
    return null;
  };
  const picker = useFilePicker("backup", load, (m) => { if (m) setStatus({ text: m, error: true }); });
  const other = () => setSync(true);
  const last = copies[0];
  /** An old engine cannot seal a copy, and its rows are not there: the card must not send the viewer to them. */
  const toPhone = canSeal() && !desktop();

  return (
    <>
      <div class="set-status-card">
        <span class="set-card-icon muted"><svg viewBox="0 0 256 256" width={40} height={40} fill="currentColor" aria-hidden="true"><path d="M247.93,124.52C246.11,77.54,207.07,40,160.06,40A88.1,88.1,0,0,0,81.29,88.67h0A87.48,87.48,0,0,0,72,127.73,8.18,8.18,0,0,1,64.57,136,8,8,0,0,1,56,128a103.66,103.66,0,0,1,5.34-32.92,4,4,0,0,0-4.75-5.18A64.09,64.09,0,0,0,8,152c0,35.19,29.75,64,65,64H160a88.09,88.09,0,0,0,87.93-91.48Zm-38.31,13.14a8,8,0,0,1-11.31,0L168,107.31V176a8,8,0,0,1-16,0V107.31l-30.31,30.35a8,8,0,0,1-11.31-11.32l44-44a8,8,0,0,1,11.31,0l44,44A8,8,0,0,1,209.62,137.66Z" /></svg></span>
        <span class="set-card-text">
          <span class="set-status-title">{last ? t("bkLast", { when: copyTime(last.at) }) : t("sa_more_backup_never_title")}</span>
          <span class="set-status-body">{last ? t(toPhone ? "bkLastBody" : "bkSavedHere") : tf("sa_more_backup_never_body", pl("sa_more_playlist_count", playlists), pl("sa_more_count_favorites", favs), pl("sa_more_count_history", history))}</span>
        </span>
      </div>
      {/* Rows like every other page, no cards. */}
      {toPhone ? <>
        <SRow id="bk-phone" icon="PHONE" title={t("bkPhoneSave")} line={t("bkPhoneSaveLine")} onOk={() => setPhone("save")} />
        <SRow id="bk-phone-load" icon="REFRESH" title={t("bkPhoneLoad")} onOk={() => setPhone("load")} />
      </> : null}
      <SRow id="bk-save" icon="FOLDER" title={t("sa_more_backup_save_here")} onOk={() => void save()} />
      {copies.map((c, i) => {
        const held = parseBackup(c.text);
        return <SRow key={c.at} id={`bk-copy-${i}`} icon="REFRESH" title={t("bkFrom", { when: copyTime(c.at) })}
          line={`${t("sa_settings_backup_restore_action")} · ${pl("sa_more_playlist_count", held ? playlistCount(held.items) : 0)}`} onOk={() => setAsked(c)} />;
      })}
      <SRow id="bk-send" icon="NETWORK" title={t("sa_more_backup_send_other")} onOk={other} />
      {canPickFiles() ? <SRow id="bk-load" icon="REFRESH" title={t("sa_more_backup_restore_here")} onOk={picker.open} /> : null}
      <SRow id="bk-recv" icon="NETWORK" title={t("sa_more_backup_restore_other")} onOk={other} />
      {status ? <div ref={statusBox} class={`set-status${status.error ? " error" : status.ok ? " ok" : ""}`} role="status">{status.text}</div> : null}
      {picker.node}
      {asked ? <Confirm title={t("bkAsk", { when: copyTime(asked.at) })} body={t("bkAskBody")} confirm={t("sa_settings_backup_restore_action")}
        onConfirm={() => { const c = asked; setAsked(null); void load("", c.text); }} onCancel={() => setAsked(null)} /> : null}
      {locked ? <TextEntry key={String(locked.wrong)} title={t("sa_setup_password")} hint={locked.wrong ? t("bkWrong") : locked.name} value="" type="password"
        onCancel={() => { setLocked(null); setTimeout(() => focusFirst(document, "bk-load"), 0); }}
        onDone={(v, how) => { const l = locked; setLocked(null); if (v && how !== "back") void load(l.name, l.text, v); else setTimeout(() => focusFirst(document, "bk-load"), 0); }} /> : null}
      {phone ? <PhoneCopy way={phone} onClose={() => { const id = phone === "save" ? "bk-phone" : "bk-phone-load"; setPhone(null); setTimeout(() => focusFirst(document, id), 0); }} /> : null}
      {sync ? <SyncDialog onClose={() => setSync(false)} /> : null}
    </>
  );
}
