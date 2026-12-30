import { useEffect, useState } from "preact/hooks";
import { focusFirst, isTextField, Popup, PopupButton, Qr, SocialIcon, useLayout } from "@skmate/ui";
import { OverSheet } from "./SettingsKit";
import { t } from "../i18n";

/*
 * The note about our Telegram chat (Android TelegramWelcome): at the first entry, then every five days. A
 * television cannot open a link, so the chat's QR code stands where Android shows the mark.
 */
const KEY = "skmate.tgWelcome";
const EVERY_MS = 5 * 24 * 3_600_000;
export const CHAT_HANDLE = "skmatetv";

export function tgWelcomeDue(now = Date.now(), raw: string | null = readRaw()): boolean {
  const at = Number(raw);
  return !(at > 0) || now - at >= EVERY_MS;
}
function readRaw(): string | null { try { return localStorage.getItem(KEY); } catch { return String(Date.now()); } } // no storage: never shown
const keep = (v: string) => { try { localStorage.setItem(KEY, v); } catch { /* shown again next start */ } };

/** Mounted while the screen is quiet; asks itself whether to show, a moment after, once per start. */
let asked = false;
export function TelegramWelcome({ quiet }: { quiet: boolean }) {
  const [open, setOpen] = useState(false);
  useEffect(() => {
    if (!quiet || asked || !tgWelcomeDue()) return;
    let id: ReturnType<typeof setTimeout>;
    const ask = () => {
      if (document.querySelector("[data-modal]")) return; // another window is up: next quiet moment
      if (isTextField(document.activeElement)) { id = setTimeout(ask, 4000); return; } // a search is being typed
      asked = true;
      setOpen(true);
    };
    id = setTimeout(ask, 4000);
    return () => clearTimeout(id);
  }, [quiet]);
  const { compact } = useLayout();
  const shown = open && quiet;
  useEffect(() => { if (shown) setTimeout(() => focusFirst(document, "tgw-ok"), 60); }, [shown]);
  if (!shown) return null;
  const done = () => { keep(String(Date.now())); setOpen(false); };
  return (
    <OverSheet>
      <Popup label={t("tgWelcomeTitle")} width={620} onClose={done} returnFocus>
        <div class="tgw">
          {/* The mark covers the middle: the code's error correction (level M) reads round it. */}
          {compact ? <span class="tgw-logo"><SocialIcon mark="telegram" /></span>
            : <div class="set-qr-box tgw-qr"><Qr text={`https://t.me/${CHAT_HANDLE}`} size={232} /><span class="tgw-mark"><SocialIcon mark="telegram" /></span></div>}
          <div class="tgw-title">{t("tgWelcomeTitle")}</div>
          <div class="tgw-body">{t("tgWelcomeBody")}</div>
          {/* A phone opens the chat itself: a link instead of the code. */}
          {compact ? <a class="tgw-handle tgw-link" href={`https://t.me/${CHAT_HANDLE}`} target="_blank" rel="noopener" onClick={done}>@{CHAT_HANDLE}</a> : (
            <><div class="tgw-handle">@{CHAT_HANDLE}</div><div class="tgw-addr">t.me/{CHAT_HANDLE}</div></>
          )}
          <PopupButton id="tgw-ok" compact text={t("tgWelcomeOk")} onClick={done} />
        </div>
      </Popup>
    </OverSheet>
  );
}
