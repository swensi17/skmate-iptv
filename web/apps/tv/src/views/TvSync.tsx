import type { ComponentChildren } from "preact";
import { useEffect, useRef, useState } from "preact/hooks";
import { Button, focusFirst, Popup, Toggle, useOwnBack } from "@skmate/ui";
import { t } from "../i18n";
import { buildBackup, parseBackup, restoreBackup, type Backup } from "../state/backup";
import { patiently, relayCode, relaySend, relayWaitRaw, type RelayCode, untilCode } from "../state/phoneRelay";
import { leaveWay } from "../state/ways";
import { FormRow } from "./AddSource";
import { CodeCard } from "./CodeCard";
import { Ticks } from "./Spinner";
import { InlineField } from "./InlineField";
import { OverSheet, SRow } from "./SettingsKit";
import "./wizard.css";

/*
 * Синхронизация ТВ on LG and Samsung, after the Android app's Local sync (LocalSyncScreen.kt): the same two rows, Sync
 * mode and Connect, and each step a small window over the page. A TV's page cannot open a port, so the two TVs meet
 * through the SkMate service with a six-digit code instead of the home Wi-Fi: one shows its code, the other types it
 * and sends its data there or asks for the data from there. Nothing is applied without OK on the TV that receives it,
 * and the app starts again with what came, as a restored backup does. The service keeps nothing on disk.
 */

const mine = () => JSON.stringify(buildBackup(localStorage));

/** The names of the playlists a backup brings, for the question before it replaces this TV's. */
export function playlistNames(b: Backup): string[] {
  try {
    const o = JSON.parse(b.items["skmate.playlists.v1"] ?? "{}") as { list?: Array<{ name?: unknown }> };
    return (o.list ?? []).map((x) => (typeof x.name === "string" ? x.name.trim() : "")).filter((x) => x !== "");
  } catch {
    return [];
  }
}

/** What comes, said before OK: the playlists by name (the rest is favourites and settings, said in the line above). */
export function Coming({ backup }: { backup: Backup }) {
  const names = playlistNames(backup);
  return names.length > 0 ? <div class="ts-coming">{t("syComing", { names: names.slice(0, 6).join(", ") + (names.length > 6 ? "…" : "") })}</div> : null;
}

/** False when this TV's storage does not take it: everything stays as it was. */
export function apply(b: Backup): boolean {
  if (restoreBackup(b, localStorage) === 0) return false;
  setTimeout(() => location.reload(), 900); // the profile, playlists and settings that came take effect from a clean start
  return true;
}

/** One step's window: the title, a line under it, its content and its buttons; Back closes it. */
export function StepWindow(p: { title: string; body?: string; onClose: () => void; buttons?: ComponentChildren; children?: ComponentChildren }) {
  const root = useRef<HTMLDivElement>(null);
  useOwnBack(root, p.onClose);
  return (
    <OverSheet app>
      <div ref={root}>
        <Popup title={p.title} body={p.body} width={720} onClose={p.onClose} returnFocus buttons={p.buttons} className="ts-window">
          {p.children}
        </Popup>
      </div>
    </OverSheet>
  );
}

export function Note({ text, error }: { text: string; error?: boolean }) {
  return <div class={`ts-note${error ? " error" : ""}`} role="status">{text}</div>;
}

/** No code for this long: the window says so and offers another try, while the asking goes on. */
export const SAY_AFTER_MS = 6_000;

/** Something is on its way: the spinner and a line on what. */
function Waiting({ text }: { text: string }) {
  return <div class="ts-wait" role="status"><span class="ts-spin"><Ticks /></span><span>{text}</span></div>;
}

/** Sync mode: this TV shows its code and waits; another TV sends its data here or asks for this one's. */
function Host({ onClose }: { onClose: () => void }) {
  const [code, setCode] = useState<RelayCode | null>(null);
  const [failed, setFailed] = useState(false);
  const [round, setRound] = useState(0);
  const [asked, setAsked] = useState<{ kind: "backup"; backup: Backup } | { kind: "pull"; to: string } | null>(null);
  const [note, setNote] = useState<{ text: string; error?: boolean } | null>(null);
  useEffect(() => {
    let live = true;
    setFailed(false);
    let late: ReturnType<typeof setTimeout> | undefined;
    void (async () => {
      try {
        for (;;) {
          clearTimeout(late);
          late = setTimeout(() => { if (live) setFailed(true); }, SAY_AFTER_MS);
          const c = await untilCode(() => relayCode(), () => live, () => setFailed(true));
          clearTimeout(late);
          if (!live || !c) return;
          setFailed(false);
          setCode(c);
          for (;;) {
            let got: Awaited<ReturnType<typeof relayWaitRaw>>;
            try { got = await patiently(() => relayWaitRaw(c), () => live); } catch (e) {
              if (!live || !leaveWay(c.way, false)) throw e;
              break; // this server fell silent: a code of another
            }
            if (!live) return;
            if (got === "gone") break;
            if (!got) continue;
            if (got.kind === "backup") {
              const b = parseBackup(got.text ?? "");
              if (b) { setAsked({ kind: "backup", backup: b }); return; }
              setNote({ text: `${t("syncFailed")}. ${t("syncBad")}`, error: true });
              break;
            }
            if (got.kind === "pull" && /^\d{6}$/.test(got.code ?? "")) { setAsked({ kind: "pull", to: got.code! }); return; }
            break; // anything else is not for this window: a new code
          }
        }
      } catch { if (live) setFailed(true); }
    })();
    return () => { live = false; clearTimeout(late); };
  }, [round]);
  useEffect(() => { setTimeout(() => focusFirst(document, asked ? "ts-yes" : failed ? "ts-retry" : "ts-done"), 0); }, [asked === null, failed]);
  const again = () => { setAsked(null); setCode(null); setRound((n) => n + 1); };

  if (asked?.kind === "backup") {
    return (
      <StepWindow title={t("syncConfirmTitle")} body={t("syApplyBody")} onClose={again}
        buttons={<><Button small id="ts-no" text={t("sa_common_cancel")} onClick={again} /><Button small id="ts-yes" text={t("syncApply")} onClick={() => { setNote(apply(asked.backup) ? { text: t("syncDone") } : { text: t("syncFailed"), error: true }); }} /></>}>
        <Coming backup={asked.backup} />
        {note ? <Note {...note} /> : null}
      </StepWindow>
    );
  }
  if (asked?.kind === "pull") {
    const give = async () => {
      const r = await relaySend(asked.to, { kind: "backup", text: mine() }).catch(() => "bad" as const);
      setNote(r === "ok" ? { text: t("syncSent") } : { text: t("syncFailed"), error: true });
      again();
    };
    return (
      <StepWindow title={t("syPullTitle")} body={t("syPullBody")} onClose={again}
        buttons={<><Button small id="ts-no" text={t("sa_common_cancel")} onClick={again} /><Button small id="ts-yes" text={t("syGive")} onClick={() => void give()} /></>}>
        {/* The asker shows the same code: only a match is the viewer's own TV, not a stranger who guessed this one. */}
        <CodeCard code={asked.to} hint={t("syMatch")} />
      </StepWindow>
    );
  }
  return (
    <StepWindow title={t("syHostTitle")} onClose={onClose}
      buttons={<>{failed ? <Button small id="ts-retry" text={t("playerRetry")} onClick={() => setRound((n) => n + 1)} /> : null}<Button small id="ts-done" text={t("done")} onClick={onClose} /></>}>
      {failed ? <Note text={t("sa_settings_tg_remote_failed")} error />
        : code ? <CodeCard code={code.code} until={code.until} hint={t("syHostHint")} />
          : <Waiting text={t("phoneGetting")} />}
      {note ? <Note {...note} /> : null}
    </StepWindow>
  );
}

/** Connect: the other TV's code, then send this TV's data there or take that TV's data here. */
export function TvSyncConnect({ onClose }: { onClose: () => void }) {
  const [code, setCode] = useState("");
  const [step, setStep] = useState<"code" | "busy" | "sent" | "waiting">("code");
  const [note, setNote] = useState<{ text: string; error?: boolean } | null>(null);
  const [came, setCame] = useState<Backup | null>(null);
  const [own, setOwn] = useState<string | null>(null);
  const live = useRef(true);
  useEffect(() => () => { live.current = false; }, []);
  const ready = /^\d{6}$/.test(code);
  const failOf = (r: string) => ({ text: r === "unknown" ? t("syBadCode") : r === "busy" ? t("syBusy") : t("syncFailed"), error: true });

  const send = async () => {
    if (!ready) { setNote({ text: t("syBadCode"), error: true }); return; }
    setStep("busy"); setNote(null);
    const r = await relaySend(code, { kind: "backup", text: mine() }).catch(() => "bad" as const);
    if (!live.current) return;
    if (r === "ok") { setStep("sent"); setNote({ text: t("syConfirmThere") }); } else { setStep("code"); setNote(failOf(r)); }
  };
  const take = async () => {
    if (!ready) { setNote({ text: t("syBadCode"), error: true }); return; }
    setStep("busy"); setNote(null);
    try {
      const own = await relayCode();
      setOwn(own.code);
      const r = await relaySend(code, { kind: "pull", code: own.code });
      if (!live.current) return;
      if (r !== "ok") { setStep("code"); setNote(failOf(r)); return; }
      setStep("waiting");
      for (;;) {
        const got = await patiently(() => relayWaitRaw(own), () => live.current);
        if (!live.current) return;
        if (got === "gone") { setStep("code"); setNote({ text: t("syncFailed"), error: true }); return; }
        if (got?.kind !== "backup") continue;
        const b = parseBackup(got.text ?? "");
        if (!b) { setStep("code"); setNote({ text: `${t("syncFailed")}. ${t("syncBad")}`, error: true }); return; }
        setCame(b);
        return;
      }
    } catch {
      if (live.current) { setStep("code"); setNote({ text: t("syncFailed"), error: true }); }
    }
  };
  useEffect(() => { if (step === "sent" || step === "waiting") setTimeout(() => focusFirst(document, "ts-done"), 0); }, [step]);
  useEffect(() => { if (came) setTimeout(() => focusFirst(document, "ts-yes"), 0); }, [came]);

  if (came) {
    return (
      <StepWindow title={t("syncConfirmTitle")} body={t("syApplyBody")} onClose={onClose}
        buttons={<><Button small id="ts-no" text={t("sa_common_cancel")} onClick={onClose} /><Button small id="ts-yes" text={t("syncApply")} onClick={() => { setNote(apply(came) ? { text: t("syncDone") } : { text: t("syncFailed"), error: true }); }} /></>}>
        <Coming backup={came} />
        {note ? <Note {...note} /> : null}
      </StepWindow>
    );
  }
  const typing = step === "code" || step === "busy";
  return (
    <StepWindow title={t("sa_local_sync_connect")} body={typing ? t("syConnectHint") : undefined} onClose={onClose}
      buttons={typing ? <Button small id="ts-cancel" text={t("sa_common_cancel")} onClick={onClose} /> : <Button small id="ts-done" text={t("done")} onClick={onClose} />}>
      {typing ? (
        <div class="ts-form">
          <InlineField id="ts-code" label={t("syCodeLabel")} value={code} placeholder="000000" icon="CODE" inputMode="numeric" maxLength={6} autoOpen
            filter={(v) => v.replace(/\D/g, "").slice(0, 6)} onInput={setCode} onCommit={(v) => { setCode(v); setNote(null); }} />
          <FormRow id="ts-send" icon="SEND" title={t("sySend")} line={t("syncSendHint")} onClick={() => void send()} />
          <FormRow id="ts-take" icon="DOWNLOADS" title={t("syTake")} line={t("syncReceiveHint")} onClick={() => void take()} />
        </div>
      ) : (
        step === "waiting" && own ? <CodeCard code={own} hint={`${t("syWaiting")}. ${t("syMatch")}`} /> : null
      )}
      {step === "busy" ? <Note text={t("playlistLoading")} /> : null}
      {note ? <Note {...note} /> : null}
    </StepWindow>
  );
}

/** The two rows of the page, as on Android: Sync mode (a switch) and Connect. */
export function TvSyncRows() {
  const [hosting, setHosting] = useState(false);
  const [connecting, setConnecting] = useState(false);
  const back = (id: string) => setTimeout(() => focusFirst(document, id), 0);
  return (
    <>
      <SRow id="sync-mode" icon="PHONE" title={t("sa_local_sync_mode")} line={t("sa_more_sync_mode_description")}
        end={<Toggle on={hosting} />} onOk={() => setHosting((h) => !h)} />
      <SRow id="sync-connect" icon="SEARCH" title={t("sa_local_sync_connect")} line={t("sa_local_sync_connect_description")} onOk={() => setConnecting(true)} />
      {hosting ? <Host onClose={() => { setHosting(false); back("sync-mode"); }} /> : null}
      {connecting ? <TvSyncConnect onClose={() => { setConnecting(false); back("sync-connect"); }} /> : null}
    </>
  );
}
