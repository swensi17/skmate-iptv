import { createPortal } from "@skmate/ui";
import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, Icon, Qr, useOwnBack, useReturnFocus } from "@skmate/ui";
import { t } from "../i18n";
import { desktopWith, type CompanionEvent, type CompanionPayload } from "../state/desktop";
import { canLan, lanPackage, openLan } from "../state/lanPair";
import { openDrop } from "../state/mqttDrop";
import { canOpen } from "../state/pairCrypto";
import { dropPhoneCode, patiently, phoneCode, phoneLink, type RelayCode, relayWait, spareCode, untilCode } from "../state/phoneRelay";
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
/** Our server silent for this long: our broker, if the list has one, is asked for a QR of its own beside it. */
const SPARE_AFTER_MS = 3_000;
/** The page on the TV is not opened by a phone for this long: the line under the QR names the button to the internet's. */
const UNSEEN_MS = 25_000;

interface Shown { urls: string[]; pin: string; until?: number; typed?: string; address?: string }

/**
 * This computer waiting for another device on the Wi-Fi, as the Android app's companion screen: its address as a
 * QR code and as text, and the PIN. "add": a phone sends a playlist; "sync": another SkMate sends or takes a backup.
 * The server runs while the dialog is open; ten wrong PINs close it, and Retry opens it again with a new PIN.
 * On a TV the home Wi-Fi comes first where the package can open a page (LG and Samsung, lanPair.ts), and one button goes
 * to the QR through the internet and back; where it cannot, the QR through the internet is shown at once. A TV slow to
 * start its service gets both: the QR that is ready first is shown and stays.
 */
export function LinkDialog(p: { mode: "add" | "sync"; title: string; hints: string[]; backup?: string; onEvent: (e: CompanionEvent) => void; onClose: () => void; /** To the form where the link is typed on the TV. */ onManual?: () => void; children?: preact.ComponentChildren }) {
  const [link, setLinkState] = useState<Shown | null>(null);
  /** What is on the screen now, for answers that come between two drawings. */
  const shown = useRef<Shown | null>(null);
  const setLink = (l: Shown | null) => { shown.current = l; setLinkState(l); };
  const [failed, setFailed] = useState(false);
  /** skmate.uz answers here: the internet is there, it is the code servers this network does not let through. */
  const [online, setOnline] = useState(false);
  const [round, setRound] = useState(0);
  /**
   * A playlist the service brought (a TV): shown and added only once the viewer accepts, since anyone who knew the
   * code could send one; Cancel waits for another with a new code.
   */
  const [incoming, setIncoming] = useState<CompanionPayload | null>(null);
  /** The page on the TV's own Wi-Fi is being opened or is open. */
  const [home, setHome] = useState(() => !desktopWith("companion") && p.mode === "add" && canLan());
  /** The code through the internet is asked for or is there; both are on while the TV's service is slow to start. */
  const [net, setNet] = useState(!home);
  const netNow = useRef(net);
  const toNet = (on: boolean) => { netNow.current = on; setNet(on); };
  /** Which QR the window is about: the one for a phone on the same Wi-Fi, or anywhere with internet. */
  const near = !net;
  /** The TV can open its own page: the button between the two is there. */
  const [canNear, setCanNear] = useState(home);
  /** The home QR has been on the screen for a while and no phone has opened its page. */
  const [unseen, setUnseen] = useState(false);
  /** The page on the Wi-Fi was open its ten minutes and is closed. */
  const [over, setOver] = useState(false);
  /** The next round takes a new code, not the kept one ("New code"). */
  const freshCode = useRef(false);
  const newCode = () => { dropPhoneCode(); freshCode.current = true; setRound((n) => n + 1); };
  const onEvent = useRef(p.onEvent);
  onEvent.current = p.onEvent;
  // An LG or Samsung TV with the service in its package: the phone comes straight to the TV. The page is open only while this is on the screen.
  useEffect(() => {
    if (!home) return;
    let done = false;
    let wait: ReturnType<typeof setTimeout> | undefined;
    let shut: (() => void) | null = null;
    let again: ReturnType<typeof setTimeout> | undefined;
    const open = () => {
      // Beside a code through the internet it only waits: what is on the screen stays.
      if (!netNow.current) { setLink(null); setFailed(false); setOver(false); }
      setUnseen(false);
      shut = openLan({
        opened: (l) => {
          // The other QR is under the camera already: it is not changed, the button leads here.
          if (netNow.current && shown.current) { setHome(false); return; }
          toNet(false); setFailed(false);
          setLink({ urls: [l.url], pin: l.pin, until: l.until, address: l.address });
          wait = setTimeout(() => setUnseen(true), UNSEEN_MS);
        },
        slow: () => toNet(true),
        seen: () => { clearTimeout(wait); setUnseen(false); },
        failed: (why) => { if (why === "absent") setCanNear(false); setHome(false); toNet(true); },
        came: (x) => { done = !!x; if (x) setIncoming(x); else setRound((n) => n + 1); },
        closed: (why) => { setLink(null); if (why === "time") setOver(true); else again = setTimeout(() => setRound((n) => n + 1), 1_000); },
      });
    };
    // Home pressed or another app over this one: the page closes, and opens anew with a new key on the way back.
    const seen = () => { clearTimeout(again); clearTimeout(wait); shut?.(); shut = null; if (!document.hidden && !done) open(); };
    seen();
    document.addEventListener("visibilitychange", seen);
    return () => { document.removeEventListener("visibilitychange", seen); clearTimeout(again); clearTimeout(wait); shut?.(); };
  }, [round, home]);
  // What came was not added (the text under the window says why): its code is used up, so a new one is shown.
  const refused = !desktopWith("companion") && !!p.children;
  useEffect(() => { if (refused) newCode(); }, [refused]);
  // Through the internet: the code and the wait go through the SkMate service, a new code each ten minutes, and a
  // broker of ours, once the list has one, listens beside it for a phone whose provider closes the service.
  useEffect(() => {
    if (desktopWith("companion") || p.mode !== "add" || !net) return;
    /** False as soon as the window went over to the home QR, before this effect is undone. */
    let on = true;
    const alive = () => on && netNow.current;
    // The held wait is cut when the window closes: a playlist sent later must reach the next wait, not a dead one.
    const stop = typeof AbortController === "function" ? new AbortController() : null;
    let fresh = freshCode.current;
    freshCode.current = false;
    setLink(null);
    setFailed(false);
    // A network that swallows the request answers nothing for 20 s: said after 6, while the asking goes on and its code still shows (#5324).
    let late: ReturnType<typeof setTimeout> | undefined;
    const say = () => { clearTimeout(late); if (!alive()) return; setFailed(true); void refreshWays().then((ok) => { if (alive()) setOnline(ok); }); };
    const soon = () => { clearTimeout(late); late = setTimeout(say, SAY_AFTER_MS); };
    let shut: (() => void) | null = null;
    /** Waits at the brokers of the list with the key of [c]. */
    const listen = (c: RelayCode, ready: () => void) => {
      shut?.();
      shut = c.key ? openDrop(c.key, { ready, came: (x) => { if (!alive()) return; on = false; clearTimeout(late); clearTimeout(beside); stop?.abort(); dropPhoneCode(); setFailed(false); setHome(false); setIncoming(x); } }) : null;
    };
    /** The brokers' own QR is on the screen: a code that our server gives later does not change it under the camera. */
    let spare = false;
    let beside: ReturnType<typeof setTimeout> | undefined;
    const askBrokers = () => {
      const c = spareCode();
      listen(c, () => {
        if (!alive() || spare) return;
        spare = true;
        clearTimeout(late);
        setFailed(false);
        setLink({ urls: [phoneLink(c)], pin: "", until: c.until });
        late = setTimeout(() => { if (alive()) { freshCode.current = true; setRound((n) => n + 1); } }, c.until * 1000 - Date.now());
      });
    };
    void (async () => {
      try {
        for (;;) {
          soon();
          if (canOpen()) { clearTimeout(beside); beside = setTimeout(askBrokers, SPARE_AFTER_MS); }
          // Asked again by itself while the window is open (#5407); the text and Retry are there meanwhile.
          const c = await untilCode(() => phoneCode(fresh, stop?.signal), () => alive() && !spare, () => { if (!spare) say(); });
          if (!alive() || !c || spare) return;
          clearTimeout(late); clearTimeout(beside);
          fresh = false;
          setFailed(false);
          setLink({ urls: [phoneLink(c)], pin: c.code, until: c.until, typed: c.typed });
          listen(c, () => undefined);
          for (;;) {
            let got: Awaited<ReturnType<typeof relayWait>>;
            try { got = await patiently(() => relayWait(c, stop?.signal), () => alive()); } catch (e) {
              // This server gave a code and fell silent: the next round starts with another, if there is one.
              if (!alive() || !leaveWay(c.way, !!c.key)) throw e;
              dropPhoneCode(); fresh = true;
              break;
            }
            if (!alive()) return;
            if (got === "gone") { dropPhoneCode(); fresh = true; break; }
            if (got) { dropPhoneCode(); setHome(false); setIncoming(got); return; } // used: the viewer decides; a new code if they cancel
          }
        }
      } catch { say(); }
    })();
    return () => { on = false; clearTimeout(late); clearTimeout(beside); shut?.(); stop?.abort(); };
  }, [round, net]);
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
  useEffect(() => { focusFirst(document, incoming ? "link-accept" : failed ? (p.onManual ? "link-manual" : "link-retry") : !desktopWith("companion") && p.mode === "add" ? (over ? "link-new" : "link-code") : "link-done"); }, [failed, link === null, incoming === null, over, near]);
  const url = link?.urls[0];
  const relay = !desktopWith("companion") && p.mode === "add" && !incoming && !failed; // a TV showing its code: the QR, the digits and one line
  const typeHere = p.onManual ? (
    <button class="st-focusable code-new" data-focus="link-manual" onClick={p.onManual}><Icon name="edit" size={26} /><span>{t("wizTypeHere")}</span></button>
  ) : null;
  /** To the other QR and anew: a page or a code that did not come gets another try. */
  const way = (toHome: boolean) => { setFailed(false); setOver(false); setLink(null); setHome(toHome); toNet(!toHome); setRound((n) => n + 1); };
  // Said by the TV itself: this package has no service. Not before that, and not where no package has one.
  const lacks = !canNear && !desktopWith("companion") && p.mode === "add" ? lanPackage() : null;
  const lack = lacks ? <div class="code-pack">{t("phoneNeedPackage", { file: lacks })}</div> : null;
  const otherWay = canNear && !desktopWith("companion") ? (
    <button class="st-focusable code-new" data-focus="link-way" onClick={() => way(!near)}>
      <Icon name={near ? "language" : "home"} size={26} /><span>{t(near ? "phoneOtherNet" : "phoneSameNet")}</span>
    </button>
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
            <div class="link-confirm-url">{incoming.type === "xtream" ? `${incoming.server} · ${incoming.user}` : incoming.server || incoming.playlistFileName}</div>
            {incoming.name ? <div class="link-confirm-name">{incoming.name}</div> : null}
          </div>
        ) : failed ? (
          <div class="dialog-body" style={{ textAlign: "center" }}>{desktopWith("companion") ? t("cpUnauthorized") : t(online ? "phoneNoServer" : "phoneNoLink", { add: t("sa_settings_sources_add") })}{lack}</div>
        ) : relay && over ? (
          <>
            <div class="code-over">{t("phoneTimeOver", { code: t("sa_settings_tg_remote_new_code") })}</div>
            <button class="st-focusable code-new" data-focus="link-new" onClick={newCode}>
              <Icon name="refresh" size={26} /><span>{t("sa_settings_tg_remote_new_code")}</span>
            </button>
            {otherWay}
            {typeHere}
          </>
        ) : relay && !url ? (
          <>
            <CodeCard big loading code="" hint={t("phoneGetting")} />
            <button class="st-focusable code-new" data-focus="link-new" onClick={newCode}>
              <Icon name="refresh" size={26} /><span>{t("sa_settings_tg_remote_new_code")}</span>
            </button>
            {otherWay}
            {typeHere}
          </>
        ) : url && !desktopWith("companion") ? (
          <>
            <CodeCard big qr={url} code={link.pin} until={link.until} address={link.address ? `${link.address} · PIN ${link.pin}` : undefined} hint={link.address ? unseen ? t("phoneNoPage", { button: t("phoneOtherNet") }) : t("phoneNearHint") : t("phoneScanHint")} />
            {link.typed ? <div class="code-pc">{t("phoneFromPc")} <b>{link.typed.slice(0, 4)} {link.typed.slice(4)}</b></div> : null}
            <button class="st-focusable code-new" data-focus="link-new" onClick={newCode}>
              <Icon name="refresh" size={26} /><span>{t("sa_settings_tg_remote_new_code")}</span>
            </button>
            {otherWay}
            {typeHere}
            {lack}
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
              {failed && canNear && !desktopWith("companion") ? <button class="btn" data-focus="link-way" onClick={() => way(true)}>{t("phoneSameNet")}</button> : null}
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
