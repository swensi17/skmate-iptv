import { createPortal } from "@skmate/ui";
import { useContext, useEffect, useMemo, useRef, useState } from "preact/hooks";
import { isAdultCategory, isAdultChannel, type Channel } from "@skmate/core";
import { Drawer, focusFirst, Icon, isBack, isLongPress } from "@skmate/ui";
import { t } from "../i18n";
import { ChannelLogo } from "./ChannelLogo";
import { likeness, normalizeForEpg } from "@skmate/epg";
import { EditsContext } from "../state/EditsContext";
import { RecentContext } from "../state/RecentContext";
import { focusSurvivor, rowsAround } from "../state/hideFocus";
import { GuideContext } from "../state/GuideContext";
import { editKey } from "../state/channelEdits";
import { canPickFolder, canPickPicture } from "../platform/files";
import { folderNames, folderPicture, GUIDE_LOGO, keepPicture, PIC, troubleOf } from "../state/logoPictures";
import { useFilePicker } from "./useFilePicker";
import { LogoFolderInput } from "./LogoFolder";
import { TextEntry } from "./TextEntry";
import { SIcon } from "./SettingsKit";
import { Schedule } from "./Schedule";
import "./channel.css";

/** Where the layers go: the stage itself, so they cover the whole screen whatever list the row sits in. */
const stage = (): HTMLElement => document.getElementById("app") ?? document.body;

/**
 * While a layer of a channel row is up, the remote is its own, before any screen's handler: those listen on the
 * document (the player, the lists, the app's Back), this one on the window, which hears a key first. Back closes the
 * layer; Up and Down walk its controls in order; OK presses the focused one, but not while the long press that opened
 * the layer is still held (its repeats would press the first item at once).
 */
function useLayerKeys(root: { current: HTMLElement | null }, onBack: () => void) {
  const back = useRef(onBack);
  back.current = onBack;
  useEffect(() => {
    let armed = false;
    let lastEnter = Date.now();
    const isEnter = (e: KeyboardEvent) => e.key === "Enter" || e.keyCode === 13;
    const onDown = (e: KeyboardEvent) => {
      const box = root.current;
      if (!box || box.classList.contains("out")) return; // a layer on its way out leaves the keys to the next one
      e.stopPropagation();
      if (isBack(e)) { e.preventDefault(); back.current(); return; }
      if (isEnter(e)) {
        const now = Date.now();
        if (!armed && now - lastEnter < 400) { lastEnter = now; e.preventDefault(); return; } // still the held press
        armed = true;
        return; // the browser presses the focused button
      }
      armed = true;
      const dir = e.key === "ArrowUp" || e.keyCode === 38 ? -1 : e.key === "ArrowDown" || e.keyCode === 40 ? 1 : 0;
      if (dir !== 0 || e.key === "ArrowLeft" || e.key === "ArrowRight" || e.keyCode === 37 || e.keyCode === 39) e.preventDefault();
      if (dir === 0) return;
      const all = Array.from(box.querySelectorAll<HTMLElement>("[data-focus]"));
      const at = all.indexOf(document.activeElement as HTMLElement);
      all[at < 0 ? 0 : Math.max(0, Math.min(all.length - 1, at + dir))]?.focus();
    };
    const onUp = (e: KeyboardEvent) => { const box = root.current; if (!box || box.classList.contains("out")) return; if (isEnter(e)) armed = true; e.stopPropagation(); };
    const onContext = (e: MouseEvent) => { const box = root.current; if (!box || box.classList.contains("out")) return; e.stopPropagation(); if (isLongPress(e)) return; e.preventDefault(); back.current(); };
    window.addEventListener("keydown", onDown, true);
    window.addEventListener("keyup", onUp, true);
    window.addEventListener("contextmenu", onContext, true);
    return () => {
      window.removeEventListener("keydown", onDown, true);
      window.removeEventListener("keyup", onUp, true);
      window.removeEventListener("contextmenu", onContext, true);
    };
  }, []);
}

/** How far a channel's guide may be moved, in hours (Android: the channel menu's "EPG time shift"). */
/** In minutes first: a channel that runs a little behind its guide, so a recording opens on the end of the programme before (#5718). */
const SHIFT_MINUTES = [1, 2, 3, 4, 5, 10, 15, 30, -1, -2, -3, -4, -5, -10, -15, -30];
const SHIFT_HOURS = [-12, -10, -8, -6, -5, -4, -3, -2, -1, 1, 2, 3, 4, 5, 6, 8, 10, 12];
/** "+3 ч" in the app's language: the hours of its own "3 ч 05 мин"; less than an hour as "+3 мин". */
export const hoursLabel = (min: number) => `${min > 0 ? "+" : min < 0 ? "−" : ""}${min !== 0 && Math.abs(min) < 60 ? t("gssMinutes", { n: Math.abs(min) }) : (t("gssHoursMinutes", { h: Math.abs(min) / 60, m: "|" }).split("|")[0] ?? "").trim()}`;

/**
 * The menu of one channel, opened by a long OK on its row (Android live/LiveScreen.kt ChannelContextMenu): a menu card
 * (StageMenu, 640 wide) over the wash, the logo and the name on top. Watch: favourite, watch, its programme. Channel:
 * rename, own logo (from a file, the guide, the folder of logos, an address), hide. Guide data: the guide of another channel, the guide moved by hours. Recording and an external
 * player are left out: a TV's browser can do neither.
 */
export function ChannelMenu(p: {
  channel: Channel; favorite: boolean; closing: boolean;
  onFav: () => void; onWatch: () => void; onSchedule: () => void; onClose: () => void;
  /** "Move the channel" (state/moveIn.ts). */
  onMove?: () => void;
  /** It moves within the channel's own category, not the list on screen: the menu says which. */
  moveOwn?: boolean;
  /** "Hide": the list decides where the cursor goes, [hide] does the hiding (hideFocus.ts). */
  onHide?: (hide: () => void) => void;
}) {
  const root = useRef<HTMLDivElement>(null);
  const { edits, edit, all } = useContext(EditsContext);
  const { data } = useContext(GuideContext);
  const [step, setStep] = useState<"menu" | "rename" | "logo" | "link" | "folder" | "find" | "epg" | "shift" | "clear">("menu");
  const [query, setQuery] = useState("");
  const [trouble, setTrouble] = useState<string | null>(null);
  /** The menu is on the screen: a picture that took its time must not close another one. */
  const here = useRef(true);
  useEffect(() => () => { here.current = false; }, []);
  const recent = useContext(RecentContext);
  const own = edits[editKey(p.channel)] ?? {};
  const back = () => { if (step === "menu") p.onClose(); else setStep(step === "folder" ? "logo" : "menu"); };
  useLayerKeys(root, back);
  useEffect(() => {
    if (step === "menu") focusFirst(root.current ?? document, "cm-watch");
    else if (step === "clear") focusFirst(root.current ?? document, "cmr-no");
    else if (step === "epg" || step === "shift" || step === "logo" || step === "folder") setTimeout(() => (root.current?.querySelector<HTMLElement>(".on[data-focus]") ?? root.current?.querySelector<HTMLElement>("[data-focus]"))?.focus(), 0);
  }, [step]);
  const done = (patch: Parameters<typeof edit>[1]) => { edit(p.channel, patch); p.onClose(); };
  const givePicture = async (picture: string): Promise<string | null> => {
    try {
      const logo = await keepPicture(picture);
      if (here.current) done({ logo }); else edit(p.channel, { logo });
      return null;
    } catch (e) { return t(troubleOf(e) === "bad" ? "logoBad" : "logoFull"); }
  };
  const file = useFilePicker("picture", (_, picture) => givePicture(picture), setTrouble);
  // Back from the explorer: it took the menu's place, so the menu is drawn anew and has the focus nowhere.
  const explored = useRef(false);
  useEffect(() => {
    if (file.exploring) { explored.current = true; return; }
    if (!explored.current) return;
    explored.current = false;
    if (p.closing) return; // a picture was chosen: the list has the focus already
    const id = setTimeout(() => focusFirst(root.current ?? document, "cml-file"), 0);
    return () => clearTimeout(id);
  }, [file.exploring]);
  /** Off the recently watched: inside that list the row goes, and the cursor with it, so the next row takes it. */
  const forget = (work: () => void) => {
    const ids = ["ch-", "pc-"].reduce<string[]>((l, x) => l.concat(rowsAround(x, p.channel.id)), []);
    work();
    p.onClose();
    setTimeout(() => { const on = document.activeElement; if ((!on || on === document.body) && !focusSurvivor(ids)) focusFirst(document, "live-search"); }, 60);
  };
  const original = all.find((c) => editKey(c) === editKey(p.channel));
  // 18+ by hand: the words of its group and name decide unless the viewer said otherwise here (both ways).
  const autoAdult = isAdultCategory(original?.group ?? p.channel.group) || isAdultChannel(original?.name ?? p.channel.name);
  const adult = own.adult === "yes" || (own.adult !== "no" && autoAdult);
  const toggleAdult = () => done({ adult: adult ? (autoAdult ? "no" : undefined) : (autoAdult ? undefined : "yes") });
  const epgFromName = own.epgFrom ? all.find((c) => editKey(c) === own.epgFrom)?.name : undefined;

  const link = /^https?:/i.test(own.logo ?? "");
  const guideLogo = data.logoOf(p.channel.id);
  const folder = step === "folder" ? folderNames() : null;
  const alike = useMemo(() => (folder ? folder.like(original?.name ?? p.channel.name, query) : []), [folder, query]);

  // Channels with a guide, the ones named most like this channel first (a +2 copy finds its own channel at the top).
  const candidates = useMemo(() => {
    if (step !== "epg") return [];
    const me = normalizeForEpg(original?.name ?? p.channel.name);
    return all
      .filter((c) => editKey(c) !== editKey(p.channel) && data.stored(c.id))
      .map((c) => ({ c, s: likeness(me, normalizeForEpg(c.name)) }))
      .sort((x, y) => y.s - x.s)
      .slice(0, 40)
      .map((x) => x.c);
  }, [step]);

  if (file.exploring) return createPortal(file.node, stage());
  if (step === "find") {
    return createPortal(
      <TextEntry title={t("cmLogoFind")} hint={p.channel.name} value={query} icon="search" onCancel={() => setStep("folder")} onDone={(v) => { setQuery(v.trim()); setStep("folder"); }} />,
      stage(),
    );
  }
  if (step === "rename" || step === "link") {
    const logo = step === "link";
    return createPortal(
      <TextEntry title={t(logo ? "cmLogo" : "cmRename")} hint={t(logo ? "cmLogoHint" : "cmRenameHint")}
        value={logo ? (link ? own.logo ?? "" : "") : own.name ?? p.channel.name} inputMode={logo ? "url" : "text"}
        onCancel={() => setStep(logo ? "logo" : "menu")}
        onDone={(v) => {
          const text = v.trim();
          // Back ends the typing like OK: nothing typed must not take away a picture that was chosen.
          if (logo) {
            if (text === (link ? own.logo : "")) setStep("logo");
            else if (text === "" || /^https?:\/\//i.test(text)) done({ logo: text || undefined });
            else setStep("logo");
          }
          else done({ name: text && text !== original?.name ? text : undefined });
        }} />,
      stage(),
    );
  }

  const logoValue = !own.logo ? t("cmAuto") : own.logo === GUIDE_LOGO ? t("setLogoSourceGuide") : link ? t("cmLogoLink") : t("cmLogoFile");
  const item = (id: string, icon: string, text: string, onClick: () => void, value?: string, on?: boolean) => (
    <button key={id} class={`st-focusable st-menu-item${on ? " on" : ""}`} data-focus={id} onClick={onClick}>
      <SIcon name={icon} size={28} /><span class="st-menu-item-text">{text}</span>
      {value ? <span class="st-menu-value">{value}</span> : null}
      {on ? <span class="st-check"><Icon name="check" size={22} /></span> : null}
    </button>
  );

  return createPortal(
    <div class={`ch-menu${p.closing ? " out" : ""}`} ref={root} data-modal={p.closing ? undefined : ""} onClick={p.onClose}>
      <div class="st-menu ch-menu-panel" role="dialog" aria-label={p.channel.name} onClick={(e) => e.stopPropagation()}>
        <div class="st-menu-head ch-menu-head">
          <span class="st-menu-lead"><ChannelLogo channel={p.channel} /></span>
          <span class="st-menu-title ch-menu-name">{step === "logo" ? t("cmLogo") : step === "folder" ? t("setLogoFolder") : step === "epg" ? t("cmMatchEpg") : step === "shift" ? t("cmEpgShift") : step === "clear" ? t("groupRecent") : p.channel.name}</span>
        </div>
        {step === "logo" ? (
          <div class="st-menu-list ch-menu-list">
            {trouble ? <div class="st-menu-group ch-menu-note" role="alert">{trouble}</div> : null}
            {item("cml-auto", "REFRESH", t("cmAuto"), () => done({ logo: undefined }), undefined, !own.logo)}
            {guideLogo || own.logo === GUIDE_LOGO ? item("cml-guide", "EPG", t("setLogoSourceGuide"), () => done({ logo: GUIDE_LOGO }), undefined, own.logo === GUIDE_LOGO) : null}
            {canPickPicture() ? item("cml-file", "IMAGE", t("cmLogoFile"), () => { setTrouble(null); file.open(); }, undefined, (own.logo ?? "").indexOf(PIC) === 0) : null}
            {canPickFolder() ? <LogoFolderInput onTrouble={setTrouble} onTaken={() => setStep("folder")}>{(pick, line) => item("cml-folder", "FOLDER", t("cmLogoFolder"), () => { setTrouble(null); setQuery(""); if (folderNames() === null) pick(); else setStep("folder"); }, line)}</LogoFolderInput> : null}
            {item("cml-link", "NETWORK", t("cmLogoLink"), () => setStep("link"), undefined, link)}
            {file.node}
          </div>
        ) : step === "folder" ? (
          <div class="st-menu-list ch-menu-list">
            {trouble ? <div class="st-menu-group ch-menu-note" role="alert">{trouble}</div> : null}
            {item("cmf-find", "SEARCH", query || t("navSearch"), () => setStep("find"))}
            {folder && alike.length === 0 ? <div class="st-menu-group">{t("cmLogoNone")}</div> : null}
            {alike.map((x) => (
              <button key={x.key} class="st-focusable st-menu-item" data-focus={`cmf-${x.key}`} onClick={() => { const v = folderPicture(x.key); if (v) void givePicture(v).then(setTrouble); }}>
                <span class="st-menu-lead ch-menu-logo">{folderPicture(x.key) ? <img src={folderPicture(x.key) as string} alt="" /> : null}</span><span class="st-menu-item-text">{x.name}</span>
              </button>
            ))}
          </div>
        ) : step === "epg" ? (
          <div class="st-menu-list ch-menu-list">
            <div class="st-menu-group">{t("cmMatchEpgHint")}</div>
            {item("cme-auto", "EPG", t("cmAuto"), () => done({ epgFrom: undefined, epgWas: undefined }), undefined, !own.epgFrom)}
            {candidates.map((c) => item(`cme-${c.id}`, "LIVE_TV", c.name, () => done({ epgFrom: editKey(c), epgWas: c.name }), undefined, own.epgFrom === editKey(c)))}
          </div>
        ) : step === "shift" ? (
          <div class="st-menu-list ch-menu-list">
            {item("cms-0", "CLOCK", t("cmCommon"), () => done({ shiftMin: undefined }), p.channel.guideShiftMin ? hoursLabel(p.channel.guideShiftMin) : undefined, own.shiftMin === undefined)}
            {/* The playlist moves this channel by itself (tvg-shift): not at all is then a choice too. */}
            {(p.channel.guideShiftMin ? [0] : []).concat(SHIFT_MINUTES, SHIFT_HOURS.map((h) => h * 60)).map((m) => item(`cms-m${m}`, "CLOCK", hoursLabel(m), () => done({ shiftMin: m }), undefined, own.shiftMin === m))}
          </div>
        ) : step === "clear" ? (
          <div class="st-menu-list ch-menu-list">
            {item("cmr-yes", "HISTORY", t("recentClear"), () => forget(recent.clear))}
            {item("cmr-no", "CLOSE", t("confirmCancel"), () => setStep("menu"))}
          </div>
        ) : (
          <div class="st-menu-list ch-menu-list">
            {/* Watch first and under the cursor: favourite stood there, and people took channels out of it by a slip of the thumb (#5823). */}
            <div class="st-menu-group">{t("homeMenuWatch")}</div>
            <button class="st-focusable st-menu-item" data-focus="cm-watch" onClick={p.onWatch}>
              <Icon name="play" size={28} /><span class="st-menu-item-text">{t("remindWatch")}</span>
            </button>
            <button class="st-focusable st-menu-item" data-focus="cm-fav" aria-pressed={p.favorite} onClick={p.onFav}>
              <Icon name="favorite" size={28} /><span class="st-menu-item-text">{t(p.favorite ? "homeRemoveFavourite" : "homeAddFavourite")}</span>
            </button>
            {p.onMove ? item("cm-move", "MOVE", t("cmMove"), p.onMove, p.moveOwn ? p.channel.group : undefined) : null}
            <button class="st-focusable st-menu-item" data-focus="cm-epg" onClick={p.onSchedule}>
              <Icon name="epg" size={28} /><span class="st-menu-item-text">{t("navGuide")}</span>
            </button>
            <div class="st-menu-group">{t("gssGroupChannel")}</div>
            {item("cm-rename", "PENCIL", t("cmRename"), () => setStep("rename"))}
            {item("cm-logo", "IMAGE", t("cmLogo"), () => { setTrouble(null); setStep("logo"); }, logoValue)}
            {item("cm-hide", "EYE_OFF", t("cmHide"), () => (p.onHide ? p.onHide(() => edit(p.channel, { hidden: true })) : done({ hidden: true })))}
            {item("cm-adult", "LOCK", t("cmAdult"), toggleAdult, undefined, adult)}
            <div class="st-menu-group">{t("cmGuideData")}</div>
            {item("cm-match", "EPG", t("cmMatchEpg"), () => setStep("epg"), epgFromName ?? t("cmAuto"))}
            {item("cm-shift", "CLOCK", t("cmEpgShift"), () => setStep("shift"), own.shiftMin !== undefined ? hoursLabel(own.shiftMin) : t("cmCommon"))}
            {recent.has(p.channel) ? (
              <>
                <div class="st-menu-group">{t("groupRecent")}</div>
                {item("cm-forget", "HISTORY", t("recentRemove"), () => forget(() => recent.remove(p.channel)))}
                {item("cm-forget-all", "HISTORY", t("recentClear"), () => setStep("clear"))}
              </>
            ) : null}
          </div>
        )}
      </div>
    </div>,
    stage(),
  );
}

/** The channels hidden from their menu, to show again (Live › More › Hidden channels). */
export function HiddenChannels(p: { closing: boolean; onClose: () => void }) {
  const root = useRef<HTMLDivElement>(null);
  const { hidden, edit } = useContext(EditsContext);
  useLayerKeys(root, p.onClose);
  useEffect(() => { root.current?.querySelector<HTMLElement>("[data-focus]")?.focus(); }, [hidden.length]);
  return createPortal(
    <div class={`ch-menu${p.closing ? " out" : ""}`} ref={root} data-modal={p.closing ? undefined : ""} onClick={p.onClose}>
      <div class="st-menu ch-menu-panel" role="dialog" aria-label={t("cmHidden")} onClick={(e) => e.stopPropagation()}>
        <div class="st-menu-head ch-menu-head"><span class="st-menu-title ch-menu-name">{t("cmHidden")}</span></div>
        <div class="st-menu-list ch-menu-list">
          {hidden.length === 0 ? <div class="st-menu-group">{t("cmHiddenNone")}</div> : <div class="st-menu-group">{t("cmHiddenHint")}</div>}
          {hidden.map((c) => (
            <button key={c.id} class="st-focusable st-menu-item" data-focus={`hid-${c.id}`} onClick={() => edit(c, { hidden: undefined })}>
              <span class="st-menu-lead"><ChannelLogo channel={c} /></span><span class="st-menu-item-text">{c.name}</span>
              <span class="st-menu-value">{t("cmShowAgain")}</span>
            </button>
          ))}
        </div>
      </div>
    </div>,
    stage(),
  );
}

/**
 * The channel's programme as a sheet of its own, for a list that has no day column beside it: what is on, the day
 * ahead; OK on the programme on air (or on "Watch") plays the channel.
 */
export function ChannelSchedule(p: { channel: Channel; closing: boolean; onWatch: () => void; onClose: () => void }) {
  const root = useRef<HTMLDivElement>(null);
  useLayerKeys(root, p.onClose);
  useEffect(() => {
    const box = root.current;
    const now = box?.querySelector<HTMLElement>(".sc-now");
    if (now) now.focus(); else focusFirst(box ?? document, "cs-watch");
  }, []);
  return createPortal(
    <div class={`ch-sched${p.closing ? " out" : ""}`} ref={root}>
      <Drawer variant="panel" title={p.channel.name} label={p.channel.name} onClose={p.onClose} closing={p.closing}>
        <button class="menu-row ch-sched-watch" data-focus="cs-watch" onClick={p.onWatch}>
          <Icon name="play" size={36} /><span class="grow">{t("remindWatch")}</span>
        </button>
        <Schedule channel={p.channel} onWatch={p.onWatch} />
      </Drawer>
    </div>,
    stage(),
  );
}
