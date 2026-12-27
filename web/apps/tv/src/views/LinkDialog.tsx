import { createPortal } from "@skmate/ui";
import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, Icon, Qr, useOwnBack, useReturnFocus } from "@skmate/ui";
import { t } from "../i18n";
import { desktopWith, type CompanionEvent, type CompanionPayload } from "../state/desktop";
import { dropPhoneCode, patiently, phoneCode, phoneLink, relayWait, untilCode } from "../state/phoneRelay";
import { leaveWay, refreshWays } from "../state/ways";
import { SheetHead } from "./SheetHead";
import { CodeCard } from "./CodeCard";

/** The page a phone opens, in the app's language (desktop/companion.cjs fills it with these). */
function pageStrings(): Record<string, string> {
  return {
    pinPageTitle: t("cpPinPageTitle"), pinHeading: t("cpPinHeading"), pinDescription: t("cpPinDescription"),
    continue: t("cpContinue"), pinMismatch: t("cpPinMismatch"), addPageTitle: t("cpAddPageTitle"), addHeading: t("cpAddHeading"),
    kindM3u: t("srcM3u"), kindXtream: t("srcXtream"), kindStalker: t("stkKind"), m3uUrl: t("playlistUrlPlaceholder"),
    playlistFile: t("cpPlaylistFile"), urlOrFile: t("cpUrlOrFile"), sendToTv: t("cpSendToTv"), sending: t("cpSending"),
    xtServer: t("xtServer"), xtUser: t("xtUser"), xtPass: t("xtPass"), stkPortal: t("stkPortal"), stkMac: t("stkMac"),
    savedPageTitle: t("cpSavedPageTitle"), savedHeading: t("cpSavedHeading"), sendAnother: t("cpSendAnother"),
    syncTitle: t("syncBrowserTitle"), syncBody: t("syncBrowserBody"), unauthorized: t("cpUnauthorized"), missingFields: t("cpMissingFields"),
  };
}

/** No code for this long: the window says so and offers the link field and another try. */
const SAY_AFTER_MS = 6_000;

/**
 * This computer waiting for another device on the Wi-Fi, as the Android app's companion screen: its address as a
 * QR code and as text, and the PIN. "add": a phone sends a playlist; "sync": another SkMate sends or takes a backup.
 * The server runs while the dialog is open; ten wrong PINs close it, and Retry opens it again with a new PIN.
 */
export function LinkDialog(p: { mode: "add" | "sync"; title: string; hints: string[]; backup?: string; onEvent: (e: CompanionEvent) => void; onClose: () => void; /** To the form where the link is typed on the TV. */ onManual?: () => void; children?: preact.ComponentChildren }) {
  const [link, setLink] = useState<{ urls: string[]; pin: string; until?: number; typed?: string } | null>(null);
  const [failed, setFailed] = useState(false);
  /** skmate.uz answers here: the internet is there, it is the code servers this network does not let through. */
  const [online, setOnline] = useState(false);
  const [round, setRound] = useState(0);
  /**
   * A playlist the service brought (a TV): shown and added only once the viewer accepts, since anyone who knew the
   * code could send one; Cancel waits for another with a new code.
   */
  const [incoming, setIncoming] = useState<CompanionPayload | null>(null);
  /** The next round takes a new code, not the kept one ("New code"). */
  const freshCode = useRef(false);
  const newCode = () => { dropPhoneCode(); freshCode.current = true; setRound((n) => n + 1); };
  const onEvent = useRef(p.onEvent);
  onEvent.current = p.onEvent;
  // A TV (no port of its own): the code and the wait go through the SkMate service, a new code each ten minutes.
  useEffect(() => {
    if (desktopWith("companion") || p.mode !== "add") return;
    let live = true;
    // The held wait is cut when the window closes: a playlist sent later must reach the next wait, not a dead one.
    const stop = typeof AbortController === "function" ? new AbortController() : null;
    let fresh = freshCode.current;
    freshCode.current = false;
    setLink(null);
    setFailed(false);
    // A network that swallows the request answers nothing for 20 s: said after 6, while the asking goes on and its code still shows (#5324).
    let late: ReturnType<typeof setTimeout> | undefined;
    const say = () => { clearTimeout(late); if (!live) return; setFailed(true); void refreshWays().then((ok) => { if (live) setOnline(ok); }); };
    const soon = () => { clearTimeout(late); late = setTimeout(say, SAY_AFTER_MS); };
    void (async () => {
      try {
        for (;;) {
          soon();
          // Asked again by itself while the window is open (#5407); the text and Retry are there meanwhile.
          const c = await untilCode(() => phoneCode(fresh, stop?.signal), () => live, say);
          clearTimeout(late);
          fresh = false;
          if (!live || !c) return;
          setFailed(false);
          setLink({ urls: [phoneLink(c)], pin: c.code, until: c.until, typed: c.typed });
          for (;;) {
            let got: Awaited<ReturnType<typeof relayWait>>;
            try { got = await patiently(() => relayWait(c, stop?.signal), () => live); } catch (e) {
              // This server gave a code and fell silent: the next round starts with another, if there is one.
              if (!live || !leaveWay(c.way, !!c.key)) throw e;
              dropPhoneCode(); fresh = true;
              break;
            }
            if (!live) return;
            if (got === "gone") { dropPhoneCode(); fresh = true; break; }
            if (got) { dropPhoneCode(); setIncoming(got); return; } // used: the viewer decides; a new code if they cancel
          }
        }
      } catch { say(); }
    })();
    return () => { live = false; clearTimeout(late); stop?.abort(); };
  }, [round]);
  useEffect(() => {
    const app = desktopWith("companion");
    if (!app) return;
    let live = true;
    setLink(null);
    setFailed(false);
    app.startCompanion(p.mode, pageStrings(), document.documentElement.lang || "en", p.backup).then(
      (l) => { if (live) setLink(l); },
      () => { if (live) setFailed(true); },
    );
    const off = app.onCompanion((e) => { if (e.kind === "locked") setFailed(true); else onEvent.current(e); });
    return () => { live = false; off(); void app.stopCompanion(); };
  }, [round]);
  const root = useReturnFocus();
  useOwnBack(root, p.onClose);
  useEffect(() => { focusFirst(document, incoming ? "link-accept" : failed ? (p.onManual ? "link-manual" : "link-retry") : !desktopWith("companion") && p.mode === "add" ? "link-code" : "link-done"); }, [failed, link === null, incoming === null]);
  const url = link?.urls[0];
  const relay = !desktopWith("companion") && p.mode === "add" && !incoming && !failed; // a TV showing its code: the QR, the digits and one line
  const typeHere = p.onManual ? (
    <button class="st-focusable code-new" data-focus="link-manual" onClick={p.onManual}><Icon name="edit" size={26} /><span>{t("wizTypeHere")}</span></button>
  ) : null;
  // Over the whole window, not inside the settings sheet it was opened from (the sheet is a frame of its own). Only
  // the Windows app shows this, and there the page is sized by Electron's zoom, not by scaling #app.
  return createPortal(
    <div class="scrim link-scrim" data-modal ref={root} onClick={p.onClose}>
      <div class={`dialog qr link${desktopWith("companion") ? "" : " code"}${relay ? " bare" : ""}`} role="dialog" aria-label={p.title} onClick={(e) => e.stopPropagation()}>
        {relay ? null : <SheetHead title={desktopWith("companion") || p.mode !== "add" ? p.title : t("phoneSendTitle")} />}
        {incoming ? (
          <div class="link-confirm">
            <div class="link-confirm-t">{t("phoneConfirmTitle")}</div>
            <div class="link-confirm-url">{incoming.type === "xtream" ? `${incoming.server} · ${incoming.user}` : incoming.server}</div>
            {incoming.name ? <div class="link-confirm-name">{incoming.name}</div> : null}
          </div>
        ) : failed ? (
          <div class="dialog-body" style={{ textAlign: "center" }}>{desktopWith("companion") ? t("cpUnauthorized") : t(online ? "phoneNoServer" : "phoneNoLink", { add: t("sa_settings_sources_add") })}</div>
        ) : relay && !url ? (
          <>
            <CodeCard big loading code="" hint={t("phoneGetting")} />
            <button class="st-focusable code-new" data-focus="link-new" onClick={newCode}>
              <Icon name="refresh" size={26} /><span>{t("sa_settings_tg_remote_new_code")}</span>
            </button>
            {typeHere}
          </>
        ) : url && !desktopWith("companion") ? (
          <>
            <CodeCard big qr={url} code={link.pin} until={link.until} hint={t("phoneScanHint")} />
            {link.typed ? <div class="code-pc">{t("phoneFromPc")} <b>{link.typed.slice(0, 4)} {link.typed.slice(4)}</b></div> : null}
            <button class="st-focusable code-new" data-focus="link-new" onClick={newCode}>
              <Icon name="refresh" size={26} /><span>{t("sa_settings_tg_remote_new_code")}</span>
            </button>
            {typeHere}
          </>
        ) : url ? (
          <div class="link-body">
            <div class="qr-code"><Qr text={url} size={300} /></div>
            <div class="link-text">
              <div class="link-url">{link.urls.map((u) => <div key={u}>{u.replace(/\/$/, "")}</div>)}</div>
              <div class="link-pin">{desktopWith("companion") ? t("pinIs", { pin: link.pin }) : t("phoneCodeIs", { code: link.pin })}</div>
              {(desktopWith("companion") ? p.hints : [t("phoneRelayHint")]).map((h) => <div class="link-hint" key={h}>{h}</div>)}
            </div>
          </div>
        ) : (
          <div class="link-body" />
        )}
        {p.children}
        {/* A TV showing its code has no buttons: Back closes it. */}
        {relay ? null : <div class="dialog-actions" style={{ justifyContent: "center" }}>
          {incoming ? (
            <>
              <button class="btn primary" data-focus="link-accept" onClick={() => { const x = incoming; setIncoming(null); onEvent.current({ kind: "payload", payload: x }); }}>{t("phoneConfirmAdd")}</button>
              <button class="btn" data-focus="link-reject" onClick={() => { setIncoming(null); setRound((n) => n + 1); }}>{t("sa_common_cancel")}</button>
            </>
          ) : (
            <>
              {failed && p.onManual ? <button class="btn primary" data-focus="link-manual" onClick={p.onManual}>{t("wizTypeHere")}</button> : null}
              {failed ? <button class="btn" data-focus="link-retry" onClick={() => setRound((n) => n + 1)}>{t("playerRetry")}</button> : null}
              <button class="btn" data-focus="link-done" onClick={p.onClose}>{t("done")}</button>
            </>
          )}
        </div>}
      </div>
    </div>,
    // A TV draws its whole interface in the scaled stage (#app): the dialog goes there to be sized with it.
    (desktopWith("companion") ? document.body : document.getElementById("app") ?? document.body),
  );
}
