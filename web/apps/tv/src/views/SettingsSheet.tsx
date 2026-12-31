import { useEffect, useMemo, useRef, useState, useContext } from "preact/hooks";
import { keepRowsWhole, Drawer, focusFirst, Icon, isBack, isLongPress, useLayout, useOwnBack, typingOwnsBack } from "@skmate/ui";
import type { GuideData, SourceOutcome } from "@skmate/epg";
import type { Channel, PlaylistKind } from "@skmate/core";
import { t, type Key } from "../i18n";
import { desktop, usePlayers } from "../state/desktop";
import type { PlaylistEntry, PlaylistStore } from "../state/playlists";
import type { ProfileBook } from "../state/scope";
import type { Settings } from "../state/settings";
import { checkPosters } from "../state/tmdb";
import { RecentContext } from "../state/RecentContext";
import { usePostersClosed } from "../state/tmdbVia";
import type { GuideStatus } from "../state/useGuide";
import type { Status } from "../state/usePlaylists";
import type { UpdateState } from "../state/useUpdates";
import { useLayoutEffect } from "preact/hooks";
import { AboutPanel } from "./AboutPanel";
import { BackupPanel } from "./BackupPanel";
import { Confirm } from "./Confirm";
import { EpgPanel, epgSourceCount } from "./EpgPanel";
import { PlaylistsPanel } from "./PlaylistsPanel";
import { profileFace, ProfilesPanel } from "./ProfilesPanel";
import { SheetCtx, SHeading, SIcon, SNote, SRow, EditorLayer, type SheetApi, OverSheet } from "./SettingsKit";
import {
  BrowsingPage, ChNavPage, DnsPage, FontsPage, GlassPage, GuideWidthPage, LanguagePage, MenusPage, MetadataPage, NotHerePage, PanelWidthPage,
  ProxyPage, SyncPage, WeatherPage,
} from "./SettingsPages";
import { HelpPage, helpNames } from "./HelpPages";
import { InlineField } from "./InlineField";
import { findSettings } from "./settingsSearch";
import { columnsFit, hasLeft, partsShown, sectionOf, sideStep } from "./settingsColumns";
import { PanelHeader, Toggle } from "@skmate/ui";
import { SettingsPeek, type Peek, type PeekRow } from "./SettingsPeek";
import { buildRows, GROUP_ITEMS, type Confirmation, type RowDef } from "./SettingsRows";
import { SyncDialog } from "./SyncDialog";
import { UpdatePopup } from "./UpdateDialog";
import "./settings.css";
import "./compact.css";
import { DuoMark } from "./DuoMark";
import { DUO } from "./duoIcons";
import { canExit, exitApp } from "../platform";

/** The sheet's pages: the groups, the lower block of the list, and "playlists" (opened straight from a screen). */
export type Page =
  | "quick" | "profile" | "sources" | "guide" | "design" | "appearance" | "layout" | "content" | "player" | "picture" | "live" | "watching" | "app"
  | "search" | "backup" | "sync" | "help" | "about" | "playlists";

/** The list (MorePages.kt SettingsCards + MoreScreen.kt extras): icon and the short name, which is also the page title. */
const GROUPS: Array<{ id: Page; icon: string; title: Key }> = [
  { id: "quick", icon: "BOLT", title: "sa_settings_short_quick" },
  { id: "profile", icon: "PERSON", title: "sa_settings_short_profile" },
  { id: "sources", icon: "LIST", title: "sa_settings_short_sources" },
  { id: "guide", icon: "EPG", title: "sa_settings_short_guide" },
  { id: "design", icon: "PALETTE", title: "designTitle" },
  { id: "appearance", icon: "PALETTE", title: "sa_settings_short_appearance" },
  { id: "layout", icon: "GRID", title: "sa_settings_short_layout" },
  { id: "content", icon: "MOVIES", title: "sa_settings_short_content" },
  { id: "player", icon: "PLAY_CIRCLE", title: "sa_settings_short_player" },
  { id: "picture", icon: "EXPAND", title: "sa_settings_short_picture" },
  { id: "live", icon: "LIVE_TV", title: "sa_settings_short_live" },
  { id: "watching", icon: "REC", title: "sa_settings_short_watching" },
  { id: "app", icon: "GEAR", title: "sa_settings_short_app" }, // Android 2.5.5 (40de217): the gear, not ⓘ
];
const EXTRAS: Array<{ id: Page; icon: string; title: Key }> = [
  { id: "backup", icon: "DOWNLOADS", title: "sa_settings_short_backup" },
  { id: "sync", icon: "PHONE", title: "sa_settings_short_sync" },
  // Android 2.5.5 (40de217): «Как пользоваться» with a question mark, «О приложении» with </>.
  { id: "help", icon: "HELP", title: "sa_help_title" },
  { id: "about", icon: "CODE", title: "sa_settings_short_about" },
];
/** A page's title where it differs from its line in the list (MoreScreen.kt InSheet titles). */
const PAGE_TITLE: Partial<Record<Page, Key>> = {
  search: "navSearch", backup: "sa_settings_backup_restore", sync: "sa_local_sync_title", about: "sa_settings_about", playlists: "sa_settings_playlists",
};
/** The rows that open a page of their own, and that page's title. */
const SUBS: Record<string, Key> = {
  tab_SOURCES: "sa_settings_playlists", tab_EPG: "sa_settings_epg_sources", tab_GLASS_EFFECT: "sa_settings_glass_bg_title",
  fonts: "sa_settings_title_fonts", tab_WEATHER: "sa_settings_title_date_time_weather", tab_CH_NAV: "sa_settings_ch_paging",
  tab_PANEL_WIDTH: "sa_settings_panel_width", tab_GUIDE_WIDTH: "sa_settings_guide_width", browsing_lists: "sa_settings_browsing_lists",
  tab_CONTENT_MENUS: "sa_settings_content_menus_title", tab_CUSTOMIZE: "sa_settings_customize_title", tab_SPORTS: "sa_sports_title", tab_METADATA: "sa_settings_metadata",
  tab_LANGUAGE: "sa_settings_language", tab_NETWORK: "sa_common_proxy", tab_DNS: "sa_settings_dns",
  // screens 2.5.4: the recording rows (a TV browser cannot record): their page says it is only in the Android TV app.
  rec_reserve: "sa_settings_recording_reserve", rec_watching: "sa_settings_record_watching",
  rec_pre_roll: "sa_settings_recording_pre_roll", rec_post_roll: "sa_settings_recording_post_roll",
};

interface Props {
  page: Page | null;
  /** Closed, the focus goes back to what opened it; not when that was the side menu (App.tsx puts it into the screen). */
  returnFocus: boolean;
  onPage: (p: Page | null) => void;
  onClose: () => void;
  /** One step back from an open section: to the menu, or wherever the section was opened from. */
  onBack: () => void;
  settings: Settings;
  onChange: (s: Settings) => void;
  store: PlaylistStore;
  status: Status;
  onAddPlaylist: (input: string, name?: string, kind?: PlaylistKind) => string | null;
  onAddPlaylistFile: (name: string, text: string, kind?: PlaylistKind) => Promise<string | null>;
  onSelectPlaylist: (id: string) => void;
  onRefreshPlaylist: () => void;
  onEditPlaylist: (id: string, name: string, url: string, kind?: PlaylistKind) => string | null;
  onAskDeletePlaylist: (id: string) => void;
  onAskReset: () => void;
  guide: { data: GuideData; status: GuideStatus; outcomes: SourceOutcome[]; linked: number; onRefresh: () => void; onClear: () => void };
  channelCount: number;
  filmShare: number;
  active: PlaylistEntry | null;
  headerGuides: string[];
  book: ProfileBook;
  onSwitchProfile: (id: string) => void;
  onAddProfile: (name: string) => void;
  onRenameProfile: (name: string) => void;
  onAskDeleteProfile: (id: string) => void;
  /** The active profile's lock and kids setting. */
  onSetPin: () => void;
  onRemovePin: () => void;
  onToggleKids: () => void;
  /** screens 2.5.4: Мой профиль › «Взрослые каналы по PIN» (off asks the PIN). */
  onToggleAdultLock: () => void;
  onChangeAdultPin: () => void;
  onCancelAdultReset: () => void;
  onQr: (name: string, address: string) => void;
  onRedoWizard: () => void;
  update: { state: UpdateState; check: () => void; install: () => void };
  /** The channels of the playlist in use (the startup channel picker). */
  channels?: readonly Channel[];
}

/**
 * Settings as Android's: a screen of their own over the app (SettingsStage.kt SettingsSheet, MorePages.kt SettingsGroupList): the list of
 * groups, a group's page (headings and rows), a row's own page, and the choice list or stepper a row opens over the
 * rows. Pages change at once, as on Android; Back goes one step: editor → page → group → list → closed.
 */
export function SettingsSheet(p: Props) {
  const { settings: s, page } = p;
  const players = usePlayers();
  const [sub, setSub] = useState<string | null>(null);
  const [editor, setEditor] = useState<string | null>(null);
  /** What is looked for on the search page. */
  const [query, setQuery] = useState("");
  const [pinMenu, setPinMenu] = useState<string | null>(null);
  const [ask, setAsk] = useState<Confirmation | null>(null);
  const [updating, setUpdating] = useState(false);
  const [picking, setPicking] = useState(false);
  const [syncing, setSyncing] = useState(false);
  /** The name of the editor open over the rows. */
  const [over, setOver] = useState<string | null>(null);
  const [slot, setSlot] = useState<HTMLElement | null>(null);
  const [dialogs, setDialogs] = useState<HTMLElement | null>(null);
  const backs = useRef<Array<() => void>>([]);
  const left = useRef<Page | null>(null);
  /** The row pressed in the peek of a section: its page opens on it. */
  const land = useRef<string | null>(null);
  const body = useRef<HTMLDivElement>(null);
  const root = useRef<HTMLDivElement>(null);
  /** The last control focused among the rows: where a question asked over the sheet gives the focus back. */
  const lastFocus = useRef<string | null>(null);

  // The sheet's own control first: an id like "pl-1" may also exist on the screen behind it.
  const focus = (id: string) => setTimeout(() => {
    const r = root.current;
    const here = !!r && Array.from(r.querySelectorAll<HTMLElement>("[data-focus]")).some((e) => e.dataset.focus === id);
    focusFirst(here && r ? r : document, id);
  }, 0);
  const set = (patch: Partial<Settings>) => p.onChange({ ...s, ...patch });
  const closeEditor = () => { const k = editor; setEditor(null); if (k) focus(`row-${k}`); };
  const closeSub = () => { const k = sub; setSub(null); setEditor(null); if (k) focus(`row-${k}`); };

  const throttled = typeof document !== "undefined" && document.documentElement.getAttribute("data-motion") === "off" && s.motion === "auto";
  // Whether film posters can come at all here (TMDB closed and our server silent): the row then says so.
  const noPosters = usePostersClosed(() => { if (s.programmePosters && s.metadataOn) void checkPosters(); });
  const recent = useContext(RecentContext);
  const rows = buildRows({
    postersClosed: noPosters,
    s, set, playlists: p.store.list, epgCount: epgSourceCount(s, p.active, p.headerGuides), players, throttled, channels: p.channels ?? [], recents: recent.count, clearRecents: recent.clear,
    ask: setAsk, openUpdate: () => setUpdating(true),
  }, closeEditor);

  const api: SheetApi = useMemo(() => ({
    closeEditor: () => undefined, focus, slot: null, dialogs: null, head: setOver,
    pushBack: (fn: () => void) => { backs.current.push(fn); return () => { backs.current = backs.current.filter((x) => x !== fn); }; },
  }), []);
  api.closeEditor = closeEditor;
  api.slot = slot;
  api.dialogs = dialogs;

  // Back, one step at a time; only while the sheet (or an editor over its rows) is the topmost dialog: a popup over
  // it answers Back itself.
  const step = useRef<() => void>(() => undefined);
  step.current = () => {
    const own = backs.current[backs.current.length - 1];
    if (own) { own(); return; }
    if (editor) { closeEditor(); return; }
    if (sub) { closeSub(); return; }
    if (page) {
      // The focus leaves the page while it still stands: taken away with it, all that is drawn would be laid out once more just to lose it.
      if (two) sections.current?.querySelector<HTMLElement>(".st-line.open")?.focus();
      p.onBack();
    } else p.onClose();
  };
  useEffect(() => {
    const mineOnTop = () => {
      if (document.activeElement?.closest(".tb-rail")) return false; // the side menu lies over the rows: Back closes it first
      const r = root.current;
      const layer = r?.querySelector(".st-sheet-layer[data-modal]");
      if (!r || !layer) return false;
      const all = document.querySelectorAll("[data-modal]");
      const last = all[all.length - 1];
      const rows = r.querySelector(".set-body-wrap");
      return last === layer || (!!rows && !!last && rows.contains(last));
    };
    const onKey = (e: KeyboardEvent) => {
      if (!isBack(e) || ((document.activeElement instanceof HTMLInputElement && e.key === "Backspace") || typingOwnsBack()) || !mineOnTop()) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      step.current();
    };
    const onContext = (e: MouseEvent) => {
      if (!mineOnTop() || isLongPress(e)) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      step.current();
    };
    document.addEventListener("keydown", onKey, true);
    document.addEventListener("contextmenu", onContext, true);
    return () => {
      document.removeEventListener("keydown", onKey, true);
      document.removeEventListener("contextmenu", onContext, true);
    };
  }, []);

  // A page opens on its first control; back on the list, the focus is on the line just left.
  // The list and the pages of rows take it before they are painted: a moment later it cost a slow TV a second drawing.
  useLayoutEffect(() => {
    const now = !sub && !editor && (!page || page === "quick" || !!GROUP_ITEMS[page]);
    setSub(null); setEditor(null); setQuery("");
    if (page) left.current = page === "playlists" ? left.current : page;
    const go = () => {
      if (body.current) body.current.scrollTop = 0;
      if (!page) {
        const id = `sheet-${left.current ?? "quick"}`;
        focusFirst(root.current ?? document, id);
        lastFocus.current = id; // it may have been there already
        return;
      }
      if (page === "profile") { focusFirst(root.current ?? document, `pf-${p.book.activeId}`); return; }
      const to = land.current; land.current = null;
      const row = to ? body.current?.querySelector<HTMLElement>(`[data-focus="row-${to}"]`) : null;
      if (row && to) { row.focus(); const r = rows[to]; if (r && !r.disabled) okOf(r)?.(); return; }
      const first = (page === "design" ? body.current?.querySelector<HTMLElement>(".set-choice.on") : null)
        ?? body.current?.querySelector<HTMLElement>("[data-focus]:not([aria-disabled])") ?? body.current?.querySelector<HTMLElement>("[data-focus]");
      first?.focus();
    };
    if (now) go(); else setTimeout(go, 0);
  }, [page]);
  useEffect(() => {
    if (!sub) return;
    setTimeout(() => { if (body.current) body.current.scrollTop = 0; (body.current?.querySelector<HTMLElement>("[data-focus]:not([aria-disabled])") ?? body.current?.querySelector<HTMLElement>("[data-focus]"))?.focus(); }, 0);
  }, [sub]);

  /** One row of room ahead of the focused row (LiveStage.kt edgeScrollSpec), the list always from a whole row. */
  const onFocusIn = (e: FocusEvent) => {
    const box = body.current;
    const el = e.target as HTMLElement;
    if (!box || !box.contains(el)) return;
    if (el.dataset.focus) lastFocus.current = el.dataset.focus;
    keepRowsWhole(box, el);
  };

  const okOf = (r: RowDef) => r.ok ?? (r.editor ? () => setEditor(r.key) : SUBS[r.key] ? () => setSub(r.key) : undefined);
  const rowView = (r: RowDef, inQuick = false) => {
    return (
      <SRow key={r.key} id={`row-${r.key}`} icon={r.icon} title={r.title} line={r.line} end={r.end} disabled={r.disabled}
        pinned={!inQuick && s.quickPinned.includes(r.key)} marked={editor === r.key}
        onOk={okOf(r)} onStep={r.step} onHold={r.pin ? () => setPinMenu(r.key) : undefined} />
    );
  };

  const groupParts = (g: string) => partsShown(GROUP_ITEMS[g] ?? [], (k) => !!rows[k] && !rows[k]!.hidden);
  const groupRows = (g: string) => {
    return groupParts(g).map((it) => (typeof it === "string" ? rowView(rows[it]!) : <SHeading key={`h-${it.h}`} text={t(it.h)} first={it.first} />));
  };

  const quickRows = () => {
    const shown = s.quickPinned.map((k) => rows[k]).filter((r): r is RowDef => !!r && !r.hidden);
    if (shown.length === 0) return <SNote title={t("sa_settings_quick_empty_title")} body={t("sa_settings_quick_empty_hint")} />;
    return shown.map((r) => rowView(r, true));
  };

  const groupTitle = (g: string | null): Key | undefined => GROUPS.find((x) => x.id === g)?.title;
  const searchRows = () => {
    const found = findSettings(query, rows);
    const pages = query.trim() ? [...GROUPS, ...EXTRAS].filter((g) => !GROUP_ITEMS[g.id] && t(g.title).toLowerCase().indexOf(query.trim().toLowerCase()) >= 0) : [];
    return (
      <>
        <InlineField id="set-find" icon="SEARCH" label={t("navSearch")} value={query} autoOpen={!query} maxLength={40} onInput={setQuery} onCommit={setQuery} />
        {found.map((f, i) => [<SHeading key={`f${i}`} text={t(groupTitle(f.group) ?? "sa_common_nav_settings")} />, ...f.keys.map((k) => rowView(rows[k]!))])}
        {pages.map((g) => <Line key={g.id} id={`find-${g.id}`} icon={g.icon} mark={g.id} title={t(g.title)} onClick={() => p.onPage(g.id)} />)}
        {query.trim() && found.length === 0 && pages.length === 0 ? <SNote title={t("gssNothingFound", { q: query.trim() })} /> : null}
      </>
    );
  };

  const subPage = (k: string) => {
    const P = { s, set };
    switch (k) {
      case "tab_SOURCES": return playlists();
      case "tab_EPG": return (
        <EpgPanel settings={s} onChange={p.onChange} data={p.guide.data} status={p.guide.status} outcomes={p.guide.outcomes}
          channelCount={p.channelCount} linked={p.guide.linked} active={p.active} headerGuides={p.headerGuides} onRefresh={p.guide.onRefresh} onClear={p.guide.onClear} />
      );
      case "tab_GLASS_EFFECT": return <GlassPage {...P} />;
      case "fonts": return <FontsPage {...P} />;
      case "tab_WEATHER": return <WeatherPage {...P} />;
      case "tab_CH_NAV": return <ChNavPage {...P} />;
      case "tab_PANEL_WIDTH": return <PanelWidthPage {...P} />;
      case "tab_GUIDE_WIDTH": return <GuideWidthPage />;
      case "browsing_lists": return <BrowsingPage {...P} />;
      case "tab_CONTENT_MENUS": return <MenusPage />;
      case "tab_LANGUAGE": return <LanguagePage {...P} />;
      case "tab_METADATA": return <MetadataPage {...P} />;
      case "tab_NETWORK": return <ProxyPage {...P} />;
      case "tab_DNS": return <DnsPage {...P} />;
      default: return <NotHerePage />;
    }
  };

  const playlists = () => (
    <PlaylistsPanel store={p.store} status={p.status} channelCount={p.channelCount} filmShare={p.filmShare} onAdd={p.onAddPlaylist} onAddFile={p.onAddPlaylistFile}
      onSelect={p.onSelectPlaylist} onEdit={p.onEditPlaylist} onAskDelete={p.onAskDeletePlaylist}
      every={s.plEvery} onEvery={(v) => p.onChange({ ...s, plEvery: v })} onRefresh={p.onRefreshPlaylist} />
  );

  const pageBody = (pg: Page) => {
    if (sub) return subPage(sub);
    switch (pg) {
      case "quick": return quickRows();
      // The two versions at once: nothing else is on this page.
      case "design": return rows.design!.editor!();
      case "search": return searchRows();
      case "profile": return (
        <ProfilesPanel book={p.book} onSwitch={p.onSwitchProfile} onAdd={p.onAddProfile} onRename={p.onRenameProfile} onAskDelete={p.onAskDeleteProfile}
          onSetPin={p.onSetPin} onRemovePin={p.onRemovePin} onToggleKids={p.onToggleKids}
          adultLock={s.adultLock} adultPinSet={!!s.adultPin} adultResetLeft={s.adultResetLeft}
          onToggleAdultLock={p.onToggleAdultLock} onChangeAdultPin={p.onChangeAdultPin} onCancelAdultReset={p.onCancelAdultReset} />
      );
      case "backup": return <BackupPanel playlists={p.store.list.length} />;
      case "sync": return <SyncPage onDesktop={desktop() ? () => setSyncing(true) : null} />;
      case "help": return <HelpPage />;
      case "about": return <AboutPanel onQr={p.onQr} />;
      case "playlists": return playlists();
      default: return groupRows(pg);
    }
  };

  const title = over ?? (sub ? t(SUBS[sub] ?? "sa_common_nav_settings")
    : page ? t(PAGE_TITLE[page] ?? [...GROUPS, ...EXTRAS].find((g) => g.id === page)?.title ?? "sa_common_nav_settings")
      : t("sa_common_nav_settings"));
  const editorRow = editor ? rows[editor] : undefined;
  // A phone has no Back key of its own on the screen: the head carries it (a close cross on the first page).
  const layout = useLayout(), { compact } = layout;
  // An iPhone has no Back at all: the pages inside carry an arrow before the title.
  const nav = (back: boolean, go: () => void) => (
    <button class={`set-nav${back ? " back" : ""}`} data-focus="set-nav" aria-label={back ? t("wizBack") : t("sa_settings_close")} onClick={go}>
      <Icon name={back ? "chevron" : "close"} size={22} />
    </button>
  );

  // Two columns: the sections stay on the left, their page or its names on the right (Android SettingsColumns.kt).
  const two = columnsFit(layout);
  const names = useRef<(id: string) => void>(() => undefined);
  const sections = useRef<HTMLDivElement>(null);
  const open = two ? sectionOf(page) : null;
  /** A line of the list: with a page open beside it only a mouse or a finger can press it, and the open one is marked. */
  const line = (id: string) => ({ id: `sheet-${id}`, idle: open !== null, open: open === id });
  const pick = (pg: Page, row?: string) => {
    land.current = row ?? null;
    if (pg !== page) { if (page) { setSub(null); setEditor(null); } p.onPage(pg); return; }
    setSub(null); setEditor(null);
    setTimeout(() => body.current?.querySelector<HTMLElement>("[data-focus]")?.focus(), 0);
  };
  const namesOf = (id: string): Peek | null => {
    const known = [...GROUPS, ...EXTRAS].find((g) => g.id === id);
    if (!known) return null; // the search, another profile, the way out
    const named = (keys: string[]): PeekRow[] => keys.map((k) => rows[k]).filter((r): r is RowDef => !!r && !r.hidden)
      .map((r) => ({ row: r.key, icon: r.icon, title: r.title, line: r.line, end: r.end, disabled: r.disabled, pinned: id !== "quick" && s.quickPinned.includes(r.key) }));
    const title = t(PAGE_TITLE[known.id] ?? known.title);
    switch (known.id) {
      case "quick": {
        const pinned = named(s.quickPinned);
        return pinned.length ? { title, rows: pinned } : { title, rows: [], note: { title: t("sa_settings_quick_empty_title"), body: t("sa_settings_quick_empty_hint") } };
      }
      case "design": return { title, rows: ([["skmate", "designFull", "designFullDesc"], ["drm", "designLite", "designLiteDesc"]] as const)
        .map(([v, name, what]) => ({ icon: "LAYERS", title: t(name), line: t(what), end: s.design === v ? <span class="set-tick"><SIcon name="CHECK" size={24} /></span> : undefined })) };
      case "profile": return { title, rows: [...p.book.profiles.map((x) => profileFace(x, x.id === p.book.activeId)), { icon: "ADD", title: t("sa_settings_profile_add") },
        { title: t("adultHeading") }, { icon: "LOCK", title: t("adultLockTitle"), end: <Toggle on={s.adultLock} /> }] };
      case "backup": return { title, rows: [{ icon: "FOLDER", title: t("sa_more_backup_save_here") }, { icon: "NETWORK", title: t("sa_more_backup_send_other") }, { icon: "NETWORK", title: t("sa_more_backup_restore_other") }] };
      case "sync": return { title, rows: [{ icon: "PHONE", title: t("sa_local_sync_mode"), line: t("sa_more_sync_mode_description"), end: <Toggle on={false} /> }, { icon: "SEARCH", title: t("sa_local_sync_connect"), line: t("sa_local_sync_connect_description") }] };
      case "help": return { title, rows: helpNames() };
      case "about": return { title, rows: [{ icon: "SEND", title: t("sa_about_social_chat") }, { icon: "SEND", title: t("sa_about_social_telegram") }, { icon: "CODE", title: t("sa_about_social_code") }] };
      default: return { title, rows: groupParts(known.id).reduce<PeekRow[]>((all, it) => all.concat(typeof it === "string" ? named([it]) : { title: t(it.h) }), []) };
    }
  };
  const onSectionFocus = (e: FocusEvent) => {
    const box = sections.current, el = e.target as HTMLElement;
    if (!box || !el.dataset.focus) return;
    lastFocus.current = el.dataset.focus;
    keepRowsWhole(box, el);
    names.current(el.dataset.focus.replace("sheet-", ""));
  };
  const onSide = (e: KeyboardEvent) => {
    const dir = e.key === "ArrowLeft" || e.keyCode === 37 ? "left" : e.key === "ArrowRight" || e.keyCode === 39 ? "right" : null;
    const on = document.activeElement as HTMLElement | null;
    if (!two || !dir || !on) return;
    const over = on.closest("[data-modal]");
    if (!over || !(over.classList.contains("st-sheet-layer") || over.classList.contains("set-editor"))) return; // a window over it all keeps its keys
    if (on instanceof HTMLInputElement && !(dir === "left" && on.selectionStart === 0 && on.selectionEnd === 0)) return;
    const what = sideStep({ dir, held: e.repeat, onPage: page !== null, beside: page !== null && dir === "left" && hasLeft(on, over) });
    if (what === "let") return;
    e.preventDefault(); e.stopPropagation();
    if (what === "back") step.current();
    // The search, or a line that opens a page: not another profile, not the way out.
    else if (what === "open") { const id = on.dataset.focus?.replace("sheet-", ""); if (id === "search" || [...GROUPS, ...EXTRAS].some((g) => g.id === id)) pick(id as Page); }
  };

  const list = (
    <>
      <Line {...line("search")} icon="SEARCH" title={t("navSearch")} onClick={() => pick("search")} />
      {GROUPS.filter((g) => { const items = GROUP_ITEMS[g.id]; return !items || items.length === 0 || items.some((it) => typeof it === "string" && rows[it] && !rows[it]!.hidden); }).map((g) => <Line key={g.id} {...line(g.id)} icon={g.icon} title={t(g.title)} onClick={() => pick(g.id)} />)}
      {EXTRAS.map((g) => <Line key={g.id} {...line(g.id)} icon={g.icon} title={t(g.title)} onClick={() => pick(g.id)} />)}
      <Line {...line("switch")} icon="PERSON" mark="profile" title={t("sa_more_profile_switch")} onClick={() => setPicking(true)} />
      {canExit() ? <Line {...line("exit")} icon="EXIT" mark="exit" title={t("sa_common_exit")} onClick={() => exitApp()} /> : null}
    </>
  );

  // In one column the arrow or the cross; in two the cross stands over the sections, the arrow over what is open inside a page.
  const tools = compact && !two ? nav(!!page, () => step.current()) : compact && (sub || editor || over) ? nav(true, () => step.current()) : page === "about" && !sub && !over ? <span class="set-version">{__APP_VERSION__.split("-")[0]}</span> : undefined;
  const rowsBox = (
    <div class="set-body-wrap">
      <div class={`st-sheet-body${page === "about" ? " flush" : ""}`} ref={body} onFocusIn={onFocusIn as never}>
        {page ? pageBody(page) : list}
        {compact && !two && page === "about" && !sub ? <div class="set-version set-version-foot">{__APP_VERSION__.split("-")[0]}</div> : null}
      </div>
      <div class="set-slot" ref={setSlot as never} />
      {editorRow?.editor ? <EditorLayer title={editorRow.title}>{editorRow.editor()}</EditorLayer> : null}
    </div>
  );

  return (
    <SheetCtx.Provider value={api}>
      <div ref={root} onKeyDown={onSide as never}>
        <Drawer
          variant="sheet" label={title} onClose={() => step.current()} back={compact ? undefined : { label: t("wizBack"), go: () => step.current() }} returnFocus={p.returnFocus}
          title={two ? undefined : title} tools={tools}
          className={[two ? "cols" : "", page && !sub ? `set-page-${page}` : ""].filter(Boolean).join(" ") || undefined}
        >
          {two ? <div class="set-sections" key="sections">
            <PanelHeader title={t("sa_common_nav_settings")} tools={compact ? nav(false, p.onClose) : undefined} />
            <div class="st-sheet-body" ref={sections} onFocusIn={onSectionFocus as never}>{list}</div>
          </div> : null}
          {two ? <div class="set-beside" key="beside">
            {page ? <><PanelHeader title={title} tools={tools} />{rowsBox}</>
              : <SettingsPeek first={sectionOf(left.current) ?? "quick"} tell={names} of={namesOf} onOpen={(id, row) => pick(id as Page, row)} />}
          </div> : rowsBox}
        </Drawer>
        <div class="set-dialogs" ref={setDialogs as never} />
      </div>
      {pinMenu && rows[pinMenu] ? (
        <PinMenu row={rows[pinMenu]!} pinned={s.quickPinned} inQuick={page === "quick"}
          onChange={(list, focusKey) => { set({ quickPinned: list }); setPinMenu(null); focus(`row-${focusKey}`); }}
          onClose={() => { const k = pinMenu; setPinMenu(null); focus(`row-${k}`); }} />
      ) : null}
      {ask ? (
        <Confirm title={ask.title} body={ask.body} confirm={ask.confirm} cancel={ask.cancel}
          onConfirm={() => { setAsk(null); ask.onConfirm(); if (lastFocus.current) focus(lastFocus.current); }}
          onCancel={() => { setAsk(null); ask.onCancel?.(); if (lastFocus.current) focus(lastFocus.current); }} />
      ) : null}
      {updating ? <UpdatePopup state={p.update.state} check={p.update.check} install={p.update.install} onClose={() => { setUpdating(false); focus("row-check_updates"); }} /> : null}
      {picking ? <ProfilePick book={p.book} onPick={(id) => { setPicking(false); if (id !== p.book.activeId) p.onSwitchProfile(id); else focus("sheet-switch"); }} onClose={() => { setPicking(false); focus(page && lastFocus.current ? lastFocus.current : "sheet-switch"); }} /> : null}
      {syncing ? <SyncDialog onClose={() => setSyncing(false)} /> : null}
    </SheetCtx.Provider>
  );
}

/** A group in the list (MorePages.kt GroupLine): 80 high, a 32 icon at 85%, one bold name. */
function Line(p: { id: string; icon: string; title: string; onClick: () => void; mark?: string; idle?: boolean; open?: boolean }) {
  return (
    <button class={`st-focusable st-line${p.open ? " open" : ""}`} data-focus={p.idle ? undefined : p.id} tabIndex={p.idle ? -1 : undefined} onClick={p.onClick}>
      <span class="st-line-icon duo-box">{DUO[p.mark ?? p.id.replace("sheet-", "")] ? <DuoMark name={p.mark ?? p.id.replace("sheet-", "")} size={40} /> : <SIcon name={p.icon} size={36} />}</span>
      <span class="st-line-text">{p.title}</span>
    </button>
  );
}

/** Hold OK on a row (SettingsScreen.kt SettingsRowMenu): pin to or unpin from Quick; inside Quick also move it up or down. */
function PinMenu(p: { row: RowDef; pinned: string[]; inQuick: boolean; onChange: (list: string[], focusKey: string) => void; onClose: () => void }) {
  const at = p.pinned.indexOf(p.row.key);
  const items: Array<{ icon: string; text: Key; run: () => void }> = [
    {
      icon: "STAR", text: at >= 0 ? "sa_settings_row_menu_unpin" : "sa_settings_row_menu_pin",
      run: () => {
        if (at < 0) { p.onChange([...p.pinned, p.row.key], p.row.key); return; }
        const rest = p.pinned.filter((k) => k !== p.row.key);
        // Unpinned inside Quick: the focus goes to the row sliding into its place.
        p.onChange(rest, p.inQuick ? (p.pinned[at + 1] ?? p.pinned[at - 1] ?? p.row.key) : p.row.key);
      },
    },
  ];
  if (p.inQuick && at > 0) items.push({ icon: "CHEVRON_UP", text: "sa_settings_row_menu_move_up", run: () => { const l = p.pinned.slice(); l.splice(at, 1); l.splice(at - 1, 0, p.row.key); p.onChange(l, p.row.key); } });
  if (p.inQuick && at >= 0 && at < p.pinned.length - 1) items.push({ icon: "CHEVRON_DOWN", text: "sa_settings_row_menu_move_down", run: () => { const l = p.pinned.slice(); l.splice(at, 1); l.splice(at + 1, 0, p.row.key); p.onChange(l, p.row.key); } });
  return <MenuCard title={p.row.title} items={items.map((i) => ({ icon: i.icon, text: t(i.text), run: i.run }))} onClose={p.onClose} />;
}

/** «Сменить профиль»: the profiles to sign in to (the Android profile gate's choice), the one in use ticked. */
function ProfilePick(p: { book: ProfileBook; onPick: (id: string) => void; onClose: () => void }) {
  return (
    <MenuCard title={t("sa_more_profile_switch")} onClose={p.onClose}
      items={p.book.profiles.map((x) => ({ icon: "PERSON", text: x.guest ? t("guestName") : x.name, checked: x.id === p.book.activeId, run: () => p.onPick(x.id) }))} />
  );
}

/** `StageMenu` 520 wide over the wash: the header, then the items (76 high, icon 28, a hairline under each). */
function MenuCard(p: { title: string; items: Array<{ icon: string; text: string; checked?: boolean; run: () => void }>; onClose: () => void }) {
  const root = useRef<HTMLDivElement>(null);
  useOwnBack(root, p.onClose);
  useEffect(() => { setTimeout(() => focusFirst(document, "pm-0"), 0); }, []);
  return (
    <OverSheet app>
      <div ref={root}>
        <div class="st-layer st-menu-layer center" data-modal onClick={p.onClose}>
          <div class="st-menu" role="dialog" aria-label={p.title} style={{ width: "520px" }} onClick={(e) => e.stopPropagation()}>
            <div class="st-menu-head"><span class="st-menu-text"><span class="st-menu-title" style={{ display: "block" }}>{p.title}</span></span></div>
            <div class="st-menu-list">
              {p.items.map((it, i) => (
                <button key={i} class="st-focusable st-menu-item" data-focus={`pm-${i}`} onClick={it.run}>
                  <SIcon name={it.icon} size={28} />
                  <span class="st-menu-item-text">{it.text}</span>
                  {it.checked ? <span class="st-check"><SIcon name="CHECK" size={22} /></span> : null}
                </button>
              ))}
            </div>
          </div>
        </div>
      </div>
    </OverSheet>
  );
}
