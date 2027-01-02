import { kinoWords } from "./kinoWords";
import { skipChoices } from "./skipChoices";
import { decodersOf, detectPlatform } from "../platform";
import { picksHere, trailerHere } from "../state/filmExtras";
import { packageVersion } from "../state/rollback";
import { RollbackList } from "./RollbackList";
import { lookOf, looksFor, withLook } from "../state/guideLook";
import { lookName } from "./LookTools";
import { chosenLook, isLite, LOOKS, pickLook, type Look } from "../platform/look";
import { LIVE_REWIND_CHOICES, liveRewindStepOf } from "./archiveSeek";
import { clearDownloads } from "../state/backup";
import { bigDropAll } from "../state/fetchPlaylist";
import { guideKv } from "../state/useGuide";
import { clearJournal, entriesNow, lineOf } from "../state/journal";
import { currentReport, sendReport } from "../state/report";
import { fullOrder, moveTile, PLAYER_TILES, tileOff, tilesHere, toggleTile } from "../state/playerTiles";
import { measureMemory, sizeLabel, type MemoryUse } from "../state/memory";
import { ColorWindow } from "./ColorWindow";
import type { ComponentChildren } from "preact";
import { useEffect, useMemo, useRef, useState } from "preact/hooks";
import { focusFirst, haptic, Icon, isCompact, Segmented, setHaptics, Stepper, Toggle } from "@skmate/ui";
import { festiveSeason } from "./Festive";
import { t, type Key } from "../i18n";
import { LANGUAGES } from "../i18n/languages";
import { SearchIndex, type Channel } from "@skmate/core";
import { itemPrefs, SOUND_OF_APP, SOUND_OF_STREAM } from "@skmate/player";
import { languageChoices } from "../i18n/trackLanguages";
import { historyKey } from "../state/history";
import { FOCUS_PRESETS } from "../state/look";
import { hasHomeRow, homeRowAnswer } from "../state/homeRow";
import type { PlaylistEntry } from "../state/playlists";
import { ACCENTS, accentColor, bufferFor, CHANNEL_ROWS, clampZoom, fewDays, type ChannelRows, type Settings, TONES, type UpdateCheck, updateCheckOf, withUpdateCheck } from "../state/settings";
import { BigStepper, ChoiceList, onOffText, SIcon, pl, SwitchList, tf, useSheet, useSheetBack, type Choice } from "./SettingsKit";
import { Presence } from "@skmate/ui";
import { TextEntry } from "./TextEntry";
import { canPickFolder } from "../platform/files";
import { folderLine, LogoFolderEditor } from "./LogoFolder";

/*
 * Every row of the Android settings groups, by its Android key (SettingsScreen.kt root rows, VideoPlayerSettingsScreen.kt
 * `vp_*` rows), and which rows each group page lists under which heading. A row knows its icon, its words, the value
 * line under it, what sits on its right, and what OK (and ◀ ▶) do; a row that edits in the sheet brings its editor.
 * Quick lists rows of the other groups by these keys, so a pinned row and its home row are the same row.
 */

export interface RowDef {
  key: string;
  icon: string;
  title: string;
  /** What is chosen now, or a short word the choice cannot do without. */
  line?: string;
  /** What the row does, in more words: not shown, the search finds the row by it. */
  find?: string;
  end?: ComponentChildren;
  ok?: () => void;
  step?: (d: number) => void;
  /** What OK opens over the rows (a choice list, a stepper, switches), under [title]. */
  editor?: () => ComponentChildren;
  hidden?: boolean;
  /** Can be held to pin to Quick (group-page rows; not the clock's look, not sub-page rows). */
  pin?: boolean;
  disabled?: boolean;
}

export interface Confirmation { title: string; body: string; confirm: string; cancel?: string; onConfirm: () => void; onCancel?: () => void }

export interface RowsCtx {
  s: Settings;
  /** No film poster comes here: TMDB is closed on this network and SkMate's server does not answer. */
  postersClosed?: boolean;
  set: (patch: Partial<Settings>) => void;
  playlists: PlaylistEntry[];
  epgCount: number;
  /** External players this computer has (the Windows app); none on a TV. */
  players: string[];
  throttled: boolean;
  /** The channels of the playlist in use (Запуск приложения › Выбранный канал). */
  channels: readonly Channel[];
  /** How many channels stand in "Recently watched", and the way to empty it. */
  recents: number;
  clearRecents: () => void;
  ask: (c: Confirmation) => void;
  openUpdate: () => void;
}

export type Item = string | { h: Key; first?: boolean };

const sw = (on: boolean) => <Toggle on={on} />;
const cyc = <T,>(list: readonly T[], cur: T, d: number, wrap = true): T => {
  const i = Math.max(0, list.indexOf(cur));
  const n = wrap ? (i + d + list.length) % list.length : Math.max(0, Math.min(list.length - 1, i + d));
  return list[n] as T;
};
const pct = (n: number) => tf("sa_common_percent", n);
const secs = (n: number) => tf("sa_settings_live_buffer_seconds", n);
const rewindLabel = (n: number) => secs(liveRewindStepOf({ liveRewindStep: n }));

/** "+1 ч 30 мин", "−30 мин", "Выкл." (SettingsScreen.kt epgShiftLabel). */
export function epgShiftLabel(min: number): string {
  if (min === 0) return t("sa_common_off");
  const sign = min < 0 ? "−" : "+";
  const a = Math.abs(min), h = Math.floor(a / 60), m = a % 60;
  if (h && m) return tf("sa_content_epg_shift_hours_minutes", sign, h, m);
  if (h) return tf("sa_content_epg_shift_hours", sign, h);
  return tf("sa_content_epg_shift_minutes", sign, m);
}

/** "UTC+05:00" (SettingsScreen.kt utcOffsetLabel). */
export function utcLabel(min: number): string {
  if (min === 0) return "UTC";
  const a = Math.abs(min);
  return `UTC${min < 0 ? "-" : "+"}${String(Math.floor(a / 60)).padStart(2, "0")}:${String(a % 60).padStart(2, "0")}`;
}

// Not a top-level loop: see moduleLoops.test.ts.
const OFFSETS: number[] = Array.from({ length: (840 + 720) / 15 + 1 }, (_, i) => i * 15 - 720);

const leadLabel = (n: number) => (n === 0 ? t("sa_settings_reminder_at_start") : tf("sa_content_remind_before", tf("sa_player_duration_minutes", n)));
const latencyLabel = (l: string, custom: number) =>
  l === "none" ? t("noBuffer") : l === "low" ? t("sa_settings_live_latency_low") : l === "stable" ? t("sa_settings_live_latency_stable") : l === "custom" ? secs(custom) : t("sa_settings_live_latency_balanced");
const vodBufferLabel = (n: number) => (n === 0 ? t("sa_settings_vod_network_auto") : n % 60 === 0 ? tf("sa_player_duration_minutes", n / 60) : secs(n));
const timeoutLabel = (n: number) => (n === 0 ? t("sa_common_never") : secs(n));

const ZOOMS: Array<{ v: Settings["zoomMode"]; k: Key }> = [
  { v: "fit", k: "sa_player_zoom_fit_screen" }, { v: "crop", k: "sa_player_zoom_fill_crop" }, { v: "135", k: "zoom135" }, { v: "stretch", k: "sa_player_zoom_stretch" },
  { v: "original", k: "sa_player_zoom_original" }, { v: "16_9", k: "sa_player_zoom_force_16_9" }, { v: "4_3", k: "sa_player_zoom_force_4_3" }, { v: "2_39", k: "sa_player_zoom_force_2_39" },
];
const THEMES: Array<{ v: Settings["theme"]; k: Key }> = [
  { v: "system", k: "sa_settings_theme_system" }, { v: "dark", k: "sa_settings_theme_dark" }, { v: "light", k: "sa_settings_theme_light" }, { v: "black", k: "themeBlack" },
];
const ACCENT_NAMES: Record<Settings["accent"], Key> = {
  teal: "sa_settings_accent_teal", blue: "sa_settings_accent_blue", violet: "sa_settings_accent_violet",
  green: "sa_settings_accent_green", amber: "sa_settings_accent_amber", ink: "sa_settings_accent_ink",
};
const ACCENT_ORDER: Array<Settings["accent"]> = ["teal", "blue", "violet", "green", "amber", "ink"];
const FOCUS_WIDTHS: Key[] = ["sa_settings_focus_width_thin", "sa_settings_focus_width_normal", "sa_settings_focus_width_thick", "sa_settings_focus_width_extra"];
const NAV_SIZES: Key[] = ["sa_settings_nav_size_compact", "sa_settings_nav_size_normal", "sa_settings_nav_size_wide", "sa_settings_nav_size_extra_wide"];
const LOOK_NAMES: Record<Look, Key> = { auto: "sa_settings_auto", light: "lookLight", full: "lookFull" };
const SPEEDS: Array<{ v: Settings["motionSpeed"]; k: Key }> = [
  { v: "fast", k: "sa_motion_speed_fast" }, { v: "normal", k: "sa_motion_speed_normal" }, { v: "slow", k: "sa_motion_speed_slow" },
];
const STARTUPS: Array<{ v: Settings["startup"]; k: Key }> = [
  { v: "home", k: "sa_settings_startup_home" }, { v: "last", k: "sa_settings_startup_last_channel" },
  { v: "favorites", k: "sa_settings_startup_favorites" }, { v: "channel", k: "sa_settings_startup_specific_channel" },
];
const EVERY: Array<{ v: UpdateCheck; k: Key }> = [
  { v: "never", k: "sa_common_never" },
  { v: "start", k: "sa_update_every_start" }, { v: "6h", k: "sa_update_every_6h" }, { v: "day", k: "sa_update_every_day" },
];

const MINI_AT: Array<[string, Key]> = [
  ["tl", "sa_player_mini_top_left"], ["tc", "sa_player_mini_top_center"], ["tr", "sa_player_mini_top_right"],
  ["bl", "sa_player_mini_bottom_left"], ["bc", "sa_player_mini_bottom_center"], ["br", "sa_player_mini_bottom_right"],
];

/** A playlist's own value in a per-playlist list: "Имя  ·  значение". */
function PerPlaylist<V>(p: {
  playlists: PlaylistEntry[]; valueOf: (id: string) => V | undefined; label: (v: V | undefined) => string;
  options: (name: string) => Array<Choice<V | undefined>>; onPick: (id: string, v: V | undefined) => void;
}) {
  const [at, setAt] = useState<string | null>(null);
  const sheet = useSheet();
  useSheetBack(at !== null, () => setAt(null)); // Back from a playlist's values: to the playlists first
  if (at === null) {
    return (
      <ChoiceList key="pick" idPrefix="ppl" value={null as string | null}
        options={p.playlists.map((x) => ({ value: x.id as string | null, label: `${x.name}  ·  ${p.label(p.valueOf(x.id))}` }))}
        onPick={(id) => setAt(id)} onClose={sheet.closeEditor} />
    );
  }
  const entry = p.playlists.find((x) => x.id === at);
  return (
    <>
      <div class="set-editor-sub">{entry?.name ?? ""}</div>
      <ChoiceList key={at} idPrefix="ppv" value={p.valueOf(at)} options={p.options(entry?.name ?? "")}
        onPick={(v) => { p.onPick(at, v); setAt(null); }} onClose={() => setAt(null)} />
    </>
  );
}

/** Every row, by key. Built on each render from the current settings (a few dozen small objects). */
export function buildRows(c: RowsCtx, close: () => void): Record<string, RowDef> {
  const { s, set } = c;
  const list: RowDef[] = [];
  const add = (r: RowDef) => { list.push({ pin: true, ...r }); };
  const choice = <T,>(options: ReadonlyArray<Choice<T>>, value: T, pick: (v: T) => void) => () => (
    <ChoiceList options={options} value={value} onPick={(v) => { pick(v); close(); }} onClose={close} />
  );

  // ---- Быстрые настройки (the six rows that are only in Quick; any other row can be pinned there too)
  // The first time the preview is turned on it comes with sound; once the viewer has set the sound, their choice holds.
  const preview = (on: boolean) => set(on && !s.previewAudioSet ? { preview: on, previewAudio: true } : { preview: on });
  const previewSound = () => set({ previewAudio: !s.previewAudio, previewAudioSet: true });
  add({ key: "quick_live_preview", icon: "LIVE_TV", title: t("sa_settings_quick_live_preview"), find: t("sa_settings_line_quick_live_preview"), end: sw(s.preview), ok: () => preview(!s.preview) });
  add({ key: "quick_preview_sound", icon: "AUDIO", title: t("sa_settings_quick_preview_sound"), find: t("sa_settings_line_preview_sound"), end: sw(s.previewAudio), ok: previewSound });
  add({ key: "quick_channel_numbers", icon: "LIVE_TV", title: t("sa_settings_quick_channel_numbers"), line: t("sa_settings_line_quick_channel_numbers"), end: sw(s.directTune), ok: () => set({ directTune: !s.directTune }) });
  add({ key: "quick_hdr", icon: "VIDEO", title: t("sa_settings_quick_prefer_sdr"), find: t("sa_settings_line_prefer_sdr"), end: sw(s.preferSdr), ok: () => set({ preferSdr: !s.preferSdr }) });
  add({ key: "quick_autoplay", icon: "AUTOPLAY_NEXT", title: t("sa_settings_quick_autoplay"), line: t("sa_settings_line_quick_autoplay"), end: sw(s.autoPlayNext), ok: () => set({ autoPlayNext: !s.autoPlayNext }) });
  add({ key: "quick_check_update", icon: "DOWNLOADS", title: t("sa_settings_quick_check_update"), find: t("sa_settings_line_when_app_opens"), end: sw(s.updateOnStart), ok: () => set({ updateOnStart: !s.updateOnStart }) });

  // ---- Источники каналов
  add({ key: "tab_SOURCES", icon: "PLAYLIST", title: t("sa_settings_playlists"), line: pl("sa_more_playlist_count", c.playlists.length) });
  add({ key: "tab_EPG", icon: "EPG", title: t("sa_settings_epg_sources"), line: pl("sa_settings_epg_feed_count", c.epgCount) });
  add({
    key: "epg_offset", icon: "EPG", title: t("sa_content_epg_time_offset"), line: epgShiftLabel(s.epgOffsetMin),
    editor: () => <BigStepper value={epgShiftLabel(s.epgOffsetMin)} onDone={close}
      onStep={(d) => set({ epgOffsetMin: Math.max(-720, Math.min(840, s.epgOffsetMin + d * 30)) })} />,
  });
  const reminders: Array<Choice<Settings["reminderMode"]>> = [
    { value: "ask", label: t("sa_settings_reminder_ask") }, { value: "switch", label: t("sa_settings_reminder_switch") }, { value: "notify", label: t("sa_settings_reminder_notify") },
  ];
  add({ key: "reminders", icon: "BELL", title: t("sa_settings_reminders"), line: reminders.find((r) => r.value === s.reminderMode)?.label, editor: choice(reminders, s.reminderMode, (v) => set({ reminderMode: v })) });
  add({ key: "reminder_lead", icon: "CLOCK", title: t("sa_settings_reminder_lead"), line: leadLabel(s.reminderLead),
    editor: choice(([0, 1, 5] as const).map((n) => ({ value: n, label: leadLabel(n) })), s.reminderLead, (v) => set({ reminderLead: v })) });
  add({
    key: "guide_days", icon: "EPG", title: t("sa_settings_epg_guide_days"),
    // A slow TV begins with fewer days than it had: said where the week is turned back on.
    line: pl("sa_settings_epg_guide_days_value", s.guideDays) + (fewDays(s.guideDays) ? `. ${t("guideWeekHere")}` : ""),
    editor: () => <BigStepper value={pl("sa_settings_epg_guide_days_value", s.guideDays)} onDone={close}
      onStep={(d) => set({ guideDays: Math.max(1, Math.min(14, s.guideDays + d)) })} />,
  });
  const tzLabel = s.catchupTz === "auto" ? t("sa_settings_catchup_timezone_automatic") : s.catchupTz === "device" ? t("sa_settings_device") : utcLabel(s.catchupOffsetMin);
  add({
    key: "catchup", icon: "CATCHUP", title: t("sa_settings_catchup"), line: tzLabel,
    editor: () => (
      <>
        <ChoiceList idPrefix="tz" value={s.catchupTz} onClose={close}
          options={[{ value: "auto", label: t("sa_settings_catchup_timezone_automatic") }, { value: "device", label: t("sa_settings_device") }, { value: "manual", label: t("sa_settings_manual") }] as Array<Choice<Settings["catchupTz"]>>}
          onPick={(v) => { set({ catchupTz: v }); if (v !== "manual") close(); }} />
        {s.catchupTz === "manual" ? (
          <BigStepper value={utcLabel(s.catchupOffsetMin)} onDone={close} onStep={(d) => set({ catchupOffsetMin: Math.max(-720, Math.min(840, s.catchupOffsetMin + d * 15)) })} />
        ) : null}
      </>
    ),
  });
  const tzOf = (v: "device" | number | undefined) => (v === undefined ? t("sa_settings_live_preroll_follow") : v === "device" ? t("sa_settings_device") : utcLabel(v));
  const tzOverrides = Object.keys(s.catchupPerPlaylist).filter((id) => c.playlists.some((p) => p.id === id)).length;
  add({
    key: "catchup_sources", icon: "CATCHUP", title: t("sa_settings_catchup_timezone_per_playlist"), hidden: c.playlists.length === 0,
    line: tzOverrides === 0 ? t("sa_common_off") : pl("sa_settings_live_preroll_overrides", tzOverrides),
    editor: () => (
      <PerPlaylist<"device" | number> playlists={c.playlists} valueOf={(id) => s.catchupPerPlaylist[id]} label={tzOf}
        options={() => [{ value: undefined, label: t("sa_settings_live_preroll_follow") }, { value: "device" as const, label: t("sa_settings_device") },
          ...OFFSETS.map((m) => ({ value: m, label: utcLabel(m) }))]}
        onPick={(id, v) => { const next = { ...s.catchupPerPlaylist }; if (v === undefined) delete next[id]; else next[id] = v; set({ catchupPerPlaylist: next }); }} />
    ),
  });

  // ---- Внешний вид
  const themeAt = (d: number) => set({ theme: cyc([...THEMES.map((x) => x.v), ...TONES.map((x) => x.id)], s.theme, d) });
  add({ key: "theme", icon: "THEME", title: t("sa_settings_theme"), line: TONES.find((x) => x.id === s.theme)?.name ?? t(THEMES.find((x) => x.v === s.theme)?.k ?? "sa_settings_theme_system"), ok: () => themeAt(1), step: themeAt });
  const dark = document.documentElement.getAttribute("data-theme") !== "light";
  const accentNow = accentColor(s, dark) ?? ACCENTS.ink[dark ? "dark" : "light"];
  add({
    key: "accent", icon: "PALETTE", title: t("sa_settings_accent"), find: t("sa_settings_line_accent"),
    end: <span class="set-swatch-end"><i class="set-swatch" style={{ background: accentNow }} /><span class="set-hex" style={{ color: accentNow }}>{accentNow.toUpperCase()}</span></span>,
    step: (d) => set({ accent: cyc(ACCENT_ORDER, s.accent, d), accentHex: "" }),
    editor: () => (
      <ColorWindow title={t("sa_settings_accent")} value={s.accentHex || s.accent}
        own={ACCENT_ORDER.map((a) => ({ value: a, label: t(ACCENT_NAMES[a]), hex: ACCENTS[a][dark ? "dark" : "light"] }))}
        onApply={(v) => { if (v.charAt(0) === "#") set({ accentHex: v }); else set({ accent: v as Settings["accent"], accentHex: "" }); close(); }}
        onClose={close} />
    ),
  });
  add({
    key: "focus_highlight", icon: "FOCUS_HIGHLIGHT", title: t("sa_settings_focus_highlight"), find: t("sa_settings_focus_highlight_description"),
    end: <span class="set-swatch-end"><i class="set-swatch sm" style={{ background: s.focusColor || accentNow }} /><span class="set-hex">{t(FOCUS_WIDTHS[s.focusWidth] ?? FOCUS_WIDTHS[1]!)}</span><span class="set-chev">›</span></span>,
    // The colour popup's presets and the four widths (SettingsScreen.kt FocusHighlightPopup). The colour paints
    // the plate under the chosen item, the width is that of the frame round it (ui.css, --st-edge).
    editor: () => (
      <ColorWindow title={t("sa_settings_focus_highlight")} value={s.focusColor ? s.focusColor.toUpperCase() : "accent"}
        own={FOCUS_PRESETS.map((f) => ({ value: f.hex ? f.hex.toUpperCase() : "accent", label: t(f.key as Key), hex: f.hex || accentNow }))}
        onApply={(v) => { set({ focusColor: v === "accent" ? "" : v }); close(); }}
        onClose={close} />
    ),
  });
  // The highlight's thickness, apart from its colour (the colour window has the colours only).
  add({
    key: "focus_width", icon: "FOCUS_HIGHLIGHT", title: t("sa_settings_focus_thickness"), line: t(FOCUS_WIDTHS[s.focusWidth] ?? FOCUS_WIDTHS[1]!),
    end: <Stepper value={t(FOCUS_WIDTHS[s.focusWidth] ?? FOCUS_WIDTHS[1]!)} onStep={(d) => set({ focusWidth: (((s.focusWidth + d) % 4 + 4) % 4) as Settings["focusWidth"] })} />,
    step: (d) => set({ focusWidth: (((s.focusWidth + d) % 4 + 4) % 4) as Settings["focusWidth"] }),
  });
  // In season only (25 November – 14 January): the snow and the lights on the channels screen (views/Festive.tsx).
  add({ key: "festive", icon: "THEME", title: t("sa_settings_festive"), find: t("sa_settings_festive_desc"), end: sw(s.festive), hidden: !festiveSeason(),
    ok: () => set({ festive: !s.festive }) });
  add({ key: "tab_GLASS_EFFECT", icon: "LAYERS", title: t("sa_settings_glass_bg_title"), line: `Stage · ${pct(s.glassOpacity)}` });
  // Logo size right in the list too: ◀ ▶ on the row, the channel list behind shows it at once.
  add({
    key: "logo_size", icon: "ZOOM", title: t("setLogoSize"), find: t("setLogoSizeHint"),
    end: <Stepper value={pct(s.logoSize || 100)} onStep={(d) => set({ logoSize: Math.max(70, Math.min(130, (s.logoSize || 100) + d * 10)) })} />,
    step: (d) => set({ logoSize: Math.max(70, Math.min(130, (s.logoSize || 100) + d * 10)) }),
    editor: () => <BigStepper value={pct(s.logoSize || 100)} onDone={close} onStep={(d) => set({ logoSize: Math.max(70, Math.min(130, (s.logoSize || 100) + d * 10)) })} />,
  });
  // Text size right in the list (2.7.1): ◀ ▶ on the row, no page to open.
  add({
    key: "font_size", icon: "TEXT_SIZE", title: t("sa_settings_font_size"), find: t("sa_settings_line_fonts"),
    end: <Stepper value={pct(s.fontSize)} onStep={(d) => set({ fontSize: Math.max(60, Math.min(140, s.fontSize + d * 5)) })} />,
    step: (d) => set({ fontSize: Math.max(60, Math.min(140, s.fontSize + d * 5)) }),
    editor: () => <BigStepper value={pct(s.fontSize)} onDone={close} onStep={(d) => set({ fontSize: Math.max(60, Math.min(140, s.fontSize + d * 5)) })} />,
  });
  add({ key: "fonts", icon: "TEXT_SIZE", title: t("sa_settings_title_fonts"), line: `${fontName(s.fontFamily)} · ${pct(s.fontSize)}` });
  add({
    key: "popup_size", icon: "PIP", title: t("sa_settings_popup_size"), find: t("sa_settings_line_popup_size"), end: <Stepper value={pct(s.popupSize)} onStep={(d) => set({ popupSize: Math.max(50, Math.min(120, s.popupSize + d * 5)) })} />,
    step: (d) => set({ popupSize: Math.max(50, Math.min(120, s.popupSize + d * 5)) }),
    editor: () => <BigStepper value={pct(s.popupSize)} onDone={close} onStep={(d) => set({ popupSize: Math.max(50, Math.min(120, s.popupSize + d * 5)) })} />,
  });
  // UI zoom: below 85 % Android asks first (settings_low_zoom_warning).
  const zoomTo = (n: number) => {
    const next = clampZoom(n);
    if (next < 85 && clampZoom(s.uiScale) >= 85) {
      c.ask({ title: t("sa_settings_low_zoom_warning_title"), body: tf("sa_settings_low_zoom_warning", next), confirm: t("sa_settings_low_zoom_accept"), onConfirm: () => set({ uiScale: next }) });
      return;
    }
    set({ uiScale: next });
  };
  add({
    key: "ui_zoom", icon: "ZOOM", title: t("sa_settings_ui_zoom"), find: t("sa_settings_ui_zoom_description"),
    end: <Stepper value={pct(clampZoom(s.uiScale))} onStep={(d) => zoomTo(s.uiScale + d * 5)} />, step: (d) => zoomTo(s.uiScale + d * 5),
    editor: () => <BigStepper value={pct(clampZoom(s.uiScale))} onDone={close} onStep={(d) => zoomTo(s.uiScale + d * 5)} />,
  });
  // How much is drawn. Kept beside the settings (platform/look.ts); an empty change draws the app again with it at once.
  const drawn = chosenLook(), drawnAs = LOOKS.map((v) => ({ value: v, label: t(LOOK_NAMES[v]) }));
  const lookTo = (v: Look) => { pickLook(v); set({}); };
  add({
    key: "interface_look", icon: "LAYERS", title: t("lookTitle"), find: drawnAs.map((x) => x.label).join(" "),
    line: drawn === "auto" ? t(isLite() ? "lookNowLight" : "lookNowFull") : undefined,
    end: isCompact() ? <span class="set-hex">{t(LOOK_NAMES[drawn])}</span> : <Segmented options={drawnAs.map((x) => x.label)} selected={LOOKS.indexOf(drawn)} />,
    step: (d) => lookTo(cyc(LOOKS, drawn, d)), editor: choice(drawnAs, drawn, lookTo),
  });
  const animOn = s.motion !== "off";
  const motionAuto = s.motion === "auto" || (s.motion === "off" && c.throttled);
  add({ key: "animations", icon: "MOTION", title: t("sa_settings_animations"), find: t("sa_settings_line_animations"), end: sw(animOn),
    ok: () => set({ motion: animOn ? "off" : "auto" }) });
  add({ key: "motion_speed", icon: "MOTION", title: t("sa_settings_motion_speed"), line: t(SPEEDS.find((x) => x.v === s.motionSpeed)?.k ?? "sa_motion_speed_normal"),
    ok: () => set({ motionSpeed: cyc(SPEEDS.map((x) => x.v), s.motionSpeed, 1) }) });
  add({ key: "motion_auto", icon: "MOTION", title: t("sa_settings_motion_auto"), line: s.motion === "auto" && c.throttled ? t("sa_settings_motion_auto_off_now") : undefined, find: t("sa_settings_motion_auto_desc"),
    end: sw(motionAuto), ok: () => set({ motion: s.motion === "auto" ? "on" : "auto" }) });
  add({ key: "tab_WEATHER", icon: "WEATHER", title: t("sa_settings_title_date_time_weather"),
    line: s.weatherOn ? [s.weatherPlace, s.tempUnit === "f" ? "°F" : "°C"].filter(Boolean).join(" · ") : t("sa_common_off") });

  // ---- Вид экрана
  add({ key: "navigation", icon: "MENU", title: t("sa_settings_navigation"),
    line: `${t(s.navStyle === "floating" ? "sa_settings_nav_floating" : "sa_settings_nav_docked")} · ${t(NAV_SIZES[s.navSize] ?? NAV_SIZES[0]!)}`,
    editor: () => (
      <SwitchListish items={[
        { label: t("sa_settings_nav_floating"), on: s.navStyle === "floating", ok: () => set({ navStyle: "floating" }) },
        { label: t("sa_settings_nav_docked"), on: s.navStyle === "docked", ok: () => set({ navStyle: "docked" }) },
        { label: t("sa_settings_size"), value: t(NAV_SIZES[s.navSize] ?? NAV_SIZES[0]!), ok: () => set({ navSize: (s.navSize + 1) % 4 }) },
        { label: t("sa_settings_nav_length"), value: t(s.navLength === 1 ? "sa_settings_nav_length_full" : "sa_settings_nav_length_fit"), ok: () => set({ navLength: s.navLength === 1 ? 0 : 1 }) },
      ]} note={t("sa_web_tvbox_no_effect")} />
    ) });
  const layoutAt = (d: number) => set({ liveLayout: cyc(["stage", "separate"] as const, s.liveLayout, d) });
  add({ key: "nav_empty", icon: "MOVIES", title: t("navEmpty"), find: t("navEmptyDesc"), end: sw(s.emptySections), ok: () => set({ emptySections: !s.emptySections }) });
  add({ key: "nav_vod", icon: "SERIES", title: kinoWords().apart as string, end: sw(s.vodApart), ok: () => set({ vodApart: !s.vodApart }) });
  add({ key: "live_layout", icon: "LIVE_TV", title: t("sa_settings_live_layout"), line: t(s.liveLayout === "stage" ? "sa_settings_live_layout_stage" : "sa_settings_seg_separate"), ok: () => layoutAt(1), step: layoutAt });
  const narrow = isCompact(), waysHere = looksFor(narrow), way = lookOf(s, narrow);
  const wayAt = (d: number) => set(withLook(s, cyc(waysHere, way, d)));
  add({ key: "live_opens_in", icon: "LIVE_TV", title: t("homeGuideView"), line: lookName(way, narrow), find: [t("sa_settings_live_opens_in"), ...waysHere.map((x) => lookName(x, narrow))].join(" "), step: wayAt,
    editor: choice(waysHere.map((value) => ({ value, label: lookName(value, narrow) })), way, (v) => set(withLook(s, v))) });
  // Two versions, each with a line of what it is: turning it over at once left people in a screen they had not asked for.
  add({ key: "design", icon: "PALETTE", title: t("designTitle"), line: t(s.design === "drm" ? "designLite" : "designFull"),
    editor: () => (
      <ChoiceList idPrefix="design" value={s.design} onClose={close}
        options={[{ value: "skmate", label: t("designFull"), desc: t("designFullDesc") }, { value: "drm", label: t("designLite"), desc: t("designLiteDesc") }] as Array<Choice<Settings["design"]>>}
        onPick={(v) => { close(); if (v !== s.design) set({ design: v }); }} />
    ) });
  add({ key: "tab_CH_NAV", icon: "CH_NAV", title: t("sa_settings_ch_paging"), line: onOffText(s.chNav) });
  add({ key: "tab_PANEL_WIDTH", icon: "PANEL_WIDTH", title: t("sa_settings_panel_width"), line: t((["previewSizeNormal", "previewSizeLarge", "previewSizeHuge"] as const)[s.previewSize | 0] ?? "previewSizeNormal") });
  add({ key: "tab_GUIDE_WIDTH", icon: "EPG", title: t("sa_settings_guide_width"), line: t("sa_settings_subtitle_default") });
  // The fixed categories of the channel list (Все каналы, Недавно просмотренные, Архив): each can be hidden.
  add({ key: "cat_all", icon: "LIST", title: t("homeAll"), find: t("sa_settings_cat_show_description"), end: sw(s.catAll), ok: () => set({ catAll: !s.catAll }) });
  add({ key: "cat_recent", icon: "HISTORY", title: t("homeRecent"), find: t("sa_settings_cat_show_description"), end: sw(s.catRecent), ok: () => set({ catRecent: !s.catRecent }) });
  add({ key: "cat_archive", icon: "EPG", title: t("homeArchive"), find: t("sa_settings_cat_show_description"), end: sw(s.catArchive), ok: () => set({ catArchive: !s.catArchive }) });
  add({ key: "browsing_lists", icon: "LIST_GRID", title: t("sa_settings_browsing_lists"), find: t("sa_settings_line_browsing") });
  // Not built in the web app (Android only): hidden, so no row leads to an empty page.
  add({ key: "tab_CONTENT_MENUS", icon: "MENU", title: t("sa_settings_content_menus_title"), line: t("sa_settings_line_content_menus"), hidden: true });

  // ---- Категории
  add({ key: "tab_CUSTOMIZE", icon: "SORT", title: t("sa_settings_customize"), line: t("sa_settings_line_customize"), hidden: true });
  // 2.5.4: «Метаданные (TMDB)» sits after the categories row (SettingsScreen.kt tab_METADATA).
  add({ key: "tab_METADATA", icon: "IMAGE", title: t("sa_settings_metadata"), line: t(s.metadataOn ? "sa_settings_metadata_provider_plus_tmdb" : "sa_settings_metadata_provider_only") });

  // Each only where it works (state/filmExtras.ts): no collections in the light build, no trailer in an installed package.
  add({ key: "film_trailer", icon: "PLAY", title: t("setFilmTrailer"), find: "tmdb youtube", end: sw(s.filmTrailer), hidden: !trailerHere(), ok: () => set({ filmTrailer: !s.filmTrailer }) });
  add({ key: "film_picks", icon: "MOVIES", title: t("setFilmPicks"), find: "tmdb", end: sw(s.filmPicks), hidden: !picksHere(), ok: () => set({ filmPicks: !s.filmPicks }) });

  // ---- Настройки плеера
  const extParts = [s.extLive && t("sa_common_nav_live_tv"), s.extMovies && t("sa_common_nav_movies"), s.extSeries && t("sa_common_nav_series")].filter(Boolean) as string[];
  const setExtLive = (on: boolean) => set({ extLive: on, externalPlayer: on && c.players[0] ? (c.players[0] as Settings["externalPlayer"]) : "off" });
  add({
    key: "vp_external", icon: "PLAY", title: t("sa_settings_external_player"),
    line: extParts.length === 0 ? t("sa_common_off") : extParts.length === 3 ? t("sa_common_on") : extParts.join(", "),
    editor: () => <SwitchList items={[
      { label: t("sa_common_nav_live_tv"), on: s.extLive, toggle: () => setExtLive(!s.extLive) },
      { label: t("sa_common_nav_movies"), on: s.extMovies, toggle: () => set({ extMovies: !s.extMovies }) },
      { label: t("sa_common_nav_series"), on: s.extSeries, toggle: () => set({ extSeries: !s.extSeries }) },
    ]} />,
  });
  add({ key: "vp_list_wrap", icon: "LIST_GRID", title: t("listWrapTitle"), find: t("listWrapDesc"), end: sw(s.listWrap), ok: () => set({ listWrap: !s.listWrap }) });
  add({ key: "vp_big_program", icon: "TEXT_SIZE", title: t("bigProgTitle"), find: t("bigProgDesc"), end: sw(s.bigProgram), ok: () => set({ bigProgram: !s.bigProgram }) });
  const lines: Array<Choice<Settings["channelLines"]>> = [{ value: "list", label: t("sa_settings_channel_view_list") }, { value: "compact", label: t("sa_settings_channel_view_compact") }];
  const line = s.channelView === "tiles" ? s.channelLines : s.channelView;
  add({ key: "vp_channel_view", icon: "GRID", title: t("sa_settings_channel_view"), line: lines.find((o) => o.value === line)?.label, editor: choice(lines, line, (v) => set(s.channelView === "tiles" ? { channelLines: v } : { channelView: v })) });
  const previewSizes = [t("previewSizeNormal"), t("previewSizeLarge"), t("previewSizeHuge")];
  add({ key: "vp_preview_size", icon: "GRID", title: t("previewSizeTitle"), line: previewSizes[s.previewSize | 0] ?? previewSizes[0], editor: choice(previewSizes.map((label, value) => ({ value, label })), s.previewSize | 0, (v) => set({ previewSize: v })) });
  const daysLooks = [t("daysLookFull"), t("daysLookWord"), t("daysLookClock"), t("daysLookOff")];
  add({ key: "vp_days_look", icon: "GRID", title: t("daysLookTitle"), line: daysLooks[s.daysLook] ?? daysLooks[0], editor: choice(daysLooks.map((label, value) => ({ value, label })), s.daysLook, (v) => set({ daysLook: v })) });
  const daysColors = [t("daysColorBlue"), t("daysColorGrey"), t("daysColorNone")];
  add({ key: "vp_days_color", icon: "GRID", title: t("daysColorTitle"), line: daysColors[s.daysColor] ?? daysColors[0], editor: choice(daysColors.map((label, value) => ({ value, label })), s.daysColor, (v) => set({ daysColor: v })) });
  const rowsLabel = (n: ChannelRows) => (n === 0 ? t("sa_settings_channel_rows_auto") : String(n));
  add({ key: "vp_channel_rows", icon: "GRID", title: t("sa_settings_channel_rows"), line: rowsLabel(s.channelRows), editor: choice(CHANNEL_ROWS.map((n) => ({ value: n, label: rowsLabel(n), recommended: n === 0 })), s.channelRows, (v) => set({ channelRows: v })) });
  add({ key: "vp_columns", icon: "LIST_GRID", title: t("sa_settings_player_panel_columns"), find: t("sa_settings_player_panel_columns_description"), end: sw(s.threeColumns), ok: () => set({ threeColumns: !s.threeColumns }) });
  add({ key: "vp_info_clock", icon: "CLOCK", title: t("sa_settings_info_clock"), find: t("sa_settings_info_clock_description"), end: sw(s.infoClock), ok: () => set({ infoClock: !s.infoClock }) });
  const places = [t("setClockCornerRight"), t("setClockCornerLeft"), t("setClockCornerBottomRight")];
  const place = places[s.infoClockPlace] ? s.infoClockPlace : 0;
  add({ key: "vp_info_clock_place", icon: "MOVE", title: t("setClockCorner"), line: places[place], hidden: !s.infoClock,
    editor: choice(places.map((label, value) => ({ value, label, recommended: value === 0 })), place, (v) => set({ infoClockPlace: v })) });
  add({ key: "vp_zap_spinner", icon: "AUTOPLAY_NEXT", title: t("setZapSpinner"), find: t("setZapSpinnerDesc"), end: sw(s.zapSpinner), ok: () => set({ zapSpinner: !s.zapSpinner }) });
  const logoFrom: Array<Choice<Settings["logoSource"]>> = [{ value: "auto", label: t("sa_settings_auto"), recommended: true }, { value: "playlist", label: t("setLogoSourcePlaylist") }, { value: "guide", label: t("setLogoSourceGuide") }];
  add({ key: "logo_source", icon: "IMAGE", title: t("setLogoSource"), line: logoFrom.find((o) => o.value === s.logoSource)?.label ?? t("sa_settings_auto"),
    editor: () => <><div class="set-editor-sub">{t("setLogoSourceDesc")}</div>{choice(logoFrom, s.logoSource, (v) => set({ logoSource: v }))()}</> });
  const plates: Array<Choice<Settings["logoPlate"]>> = [{ value: "none", label: t("sa_settings_clock_bg_none"), recommended: true }, { value: "light", label: t("sa_settings_clock_bg_light") }, { value: "dark", label: t("sa_settings_clock_bg_dark") }];
  add({ key: "logo_plate", icon: "IMAGE", title: t("setLogoPlate"), line: plates.find((o) => o.value === s.logoPlate)?.label, editor: choice(plates, s.logoPlate, (v) => set({ logoPlate: v })) });
  add({ key: "logo_folder", icon: "FOLDER", title: t("setLogoFolder"), find: t("setLogoFolderHint"), line: folderLine(), hidden: !canPickFolder(), editor: () => <LogoFolderEditor close={close} /> });
  const limits: Array<Choice<number>> = [10, 20, 30].map((n) => ({ value: n, label: String(n) }));
  limits.push({ value: 0, label: t("gssAll"), recommended: true });
  add({ key: "recent_limit", icon: "HISTORY", title: t("recentLimit"), line: s.recentLimit > 0 ? String(s.recentLimit) : t("gssAll"), editor: choice(limits, s.recentLimit, (v) => set({ recentLimit: v })) });
  // The list itself, not only where it is shown: the way to clear it was in a channel's menu alone, and nobody found it (#4620).
  add({ key: "recent_clear", icon: "HISTORY", title: t("recentClear"), line: c.recents > 0 ? String(c.recents) : t("recentEmpty"), disabled: c.recents === 0, pin: false,
    ok: () => c.ask({ title: t("recentClear"), body: t("groupRecent"), confirm: t("recentClear"), onConfirm: c.clearRecents }) });
  add({ key: "vp_info_first", icon: "TEXT_SIZE", title: t("setInfoShowFirst"), find: t("setInfoShowFirstDesc"), end: sw(s.infoShowFirst), ok: () => set({ infoShowFirst: !s.infoShowFirst }) });
  add({ key: "vp_info_stream", icon: "INFO", title: t("setInfoStream"), find: t("setInfoStreamDesc"), end: sw(s.infoStream), ok: () => set({ infoStream: !s.infoStream }) });
  add({ key: "vp_info_story", icon: "TEXT_SIZE", title: t("sa_settings_info_story"), find: t("sa_settings_info_story_description"), end: sw(s.infoStory), ok: () => set({ infoStory: !s.infoStory }) });
  const textSizes = ["100%", "120%", "140%", "160%"];
  const textAt = (d: number) => set({ infoText: ((s.infoText | 0) + d + textSizes.length) % textSizes.length });
  add({ key: "vp_info_text", icon: "TEXT_SIZE", title: t("sa_settings_info_text"), line: textSizes[s.infoText | 0] ?? textSizes[0], ok: () => textAt(1), step: textAt, pin: false });
  // Samsung only: the one TV whose player can send it (a browser drops it), for providers that admit one app only.
  const agents: Array<[string, string]> = [["", t("sa_settings_user_agent_playlist")], ["VLC/3.0.21 LibVLC/3.0.21", "VLC"], ["Kodi/21.2 (Linux; Android 12.0) Android/12.0.0 Sys_CPU/aarch64", "Kodi"],
    ["Mozilla/5.0 (Linux; Android 11; SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36", "Chrome Android"], ["okhttp/4.12.0", "OkHttp"], ["Lavf/60.16.100", "FFmpeg"]];
  const agentAt = Math.max(0, agents.findIndex(([v]) => v === s.userAgent));
  const agentStep = (d: number) => set({ userAgent: agents[(agentAt + d + agents.length) % agents.length]![0] });
  add({ key: "vp_user_agent", icon: "NETWORK", title: t("sa_settings_user_agent"), line: agents[agentAt]![1], ok: () => agentStep(1), step: agentStep, pin: false, hidden: detectPlatform() !== "tizen" });
  add({ key: "vp_clock", icon: "CLOCK", title: t("sa_settings_player_clock"), find: t("sa_settings_player_clock_description"), end: sw(s.playerClock), ok: () => set({ playerClock: !s.playerClock }) });
  const look = (key: string, icon: string, title: Key, opts: Key[] | string[], field: "clockSize" | "clockWeight" | "clockBg" | "clockColor" | "clockAlpha" | "clockCorner", hidden = false) => {
    const labels = (opts as string[]).map((o) => (o.startsWith("sa_") ? t(o as Key) : o));
    const at = (d: number) => set({ [field]: (s[field] + d + labels.length) % labels.length } as Partial<Settings>);
    add({ key, icon, title: t(title), line: labels[s[field]] ?? labels[0], ok: () => at(1), step: at, hidden: !s.playerClock || hidden, pin: false });
  };
  add({ key: "vp_recents", icon: "HISTORY", title: t("setPlayerRecents"), find: t("setPlayerRecentsDesc"), end: sw(s.playerRecents), ok: () => set({ playerRecents: !s.playerRecents }) });
  add({ key: "recent_pictures", icon: "IMAGE", title: t("recentPictures"), find: t("recentPicturesDesc"), end: sw(s.recentPictures), ok: () => set({ recentPictures: !s.recentPictures }), hidden: !s.playerRecents || !s.metadataOn });
  add({ key: "recent_preview", icon: "LIVE_TV", title: t("recentPreview"), find: t("recentPreviewDesc"), end: sw(s.recentPreview), ok: () => set({ recentPreview: !s.recentPreview }) });
  add({ key: "home_row", icon: "HOME", title: t("homeRow"), line: (s.homeRow && homeRowAnswer()) || undefined, find: t("homeRowDesc"), end: sw(s.homeRow), ok: () => set({ homeRow: !s.homeRow }), hidden: !hasHomeRow() });
  look("clock_corner", "MOVE", "setClockCorner", ["setClockCornerRight", "setClockCornerLeft", "setClockCornerBottomRight", "setClockCornerBottomLeft"].map((k) => t(k as Key)), "clockCorner");
  look("clock_size", "ZOOM", "sa_settings_clock_size", ["sa_settings_clock_size_s", "sa_settings_clock_size_m", "sa_settings_clock_size_l"], "clockSize");
  look("clock_weight", "THEME", "sa_settings_clock_weight", ["sa_settings_clock_weight_regular", "sa_settings_clock_weight_bold"], "clockWeight");
  look("clock_bg", "PALETTE", "sa_settings_clock_bg", ["sa_settings_clock_bg_none", "sa_settings_clock_bg_dark", "sa_settings_clock_bg_light", "sa_settings_clock_bg_blue"], "clockBg");
  look("clock_color", "PALETTE", "sa_settings_clock_color", ["sa_settings_clock_color_white", "sa_settings_clock_color_yellow", "sa_settings_clock_color_blue"], "clockColor");
  look("clock_alpha", "THEME", "sa_settings_clock_transparency", [0, 25, 50, 75].map(pct), "clockAlpha", s.clockBg === 0);

  // ---- Качество картинки
  const pickZoom = (v: Settings["zoomMode"]) => set({ zoomMode: v, aspect: v === "crop" ? "cover" : v === "stretch" ? "fill" : "fit" });
  // 2.7.0: the TV's decoder switch is the first row here again (VideoPlayerSettingsScreen.kt vp_hw). A web page cannot pick the
  // decoder of the TV's player, so the row is shown as it is on Android and says where it works.
  add({ key: "vp_hw", icon: "VIDEO", title: t("sa_settings_hardware_decoding"), line: t("sa_web_not_here_title"), disabled: true, pin: false });
  add({ key: "vp_zoom", icon: "ASPECT", title: t("sa_settings_default_zoom"), line: t(ZOOMS.find((z) => z.v === s.zoomMode)?.k ?? "sa_player_zoom_fit_screen"),
    editor: choice(ZOOMS.map((z) => ({ value: z.v, label: t(z.k), recommended: z.v === "fit" })), s.zoomMode, pickZoom) });
  const zooms = itemPrefs.zoomCount();
  add({
    key: "vp_reset_zoom", icon: "ASPECT", title: t("sa_settings_title_saved_zoom"), line: zooms > 0 ? String(zooms) : t("sa_settings_reset_player_choices_none"),
    ok: () => c.ask({ title: t("sa_settings_reset_saved_zoom_confirm"), body: t("sa_settings_reset_saved_zoom_confirm_description"), confirm: t("sa_common_reset"), onConfirm: () => { itemPrefs.clearZoom(); set({}); } }),
  });
  add({ key: "vp_afr", icon: "VIDEO", title: t("sa_settings_auto_frame_rate"), find: t("sa_settings_vp_cat_frame_rate_summary"), end: sw(s.afr), ok: () => set({ afr: !s.afr }) });
  add({ key: "vp_afr_pause", icon: "PAUSE", title: t("sa_settings_afr_pause"), line: s.afrPause === 0 ? t("sa_common_off") : secs(s.afrPause),
    editor: choice([0, 1, 2, 3, 4, 5].map((n) => ({ value: n, label: n === 0 ? t("sa_common_off") : secs(n) })), s.afrPause, (v) => set({ afrPause: v })) });
  add({ key: "vp_afr_resolution", icon: "ASPECT", title: t("sa_settings_afr_resolution"), line: t("sa_settings_line_films_only"), end: sw(s.afrResolution), ok: () => set({ afrResolution: !s.afrResolution }) });

  // ---- Эфир и буфер
  const setLatency = (v: Settings["liveLatency"], custom = s.liveCustomSec) => set({ liveLatency: v, liveCustomSec: custom, buffer: bufferFor(v, custom) });
  const latencyOptions = (follow: boolean): Array<Choice<string | undefined>> => [
    ...(follow ? [{ value: undefined, label: t("sa_settings_live_preroll_follow") }] : []),
    { value: "none", label: t("noBuffer") }, { value: "low", label: t("sa_settings_live_latency_low") }, { value: "balanced", label: t("sa_settings_live_latency_balanced"), recommended: true },
    { value: "stable", label: t("sa_settings_live_latency_stable") }, { value: "custom", label: t("sa_settings_live_latency_custom") },
  ];
  const lowWarning = (yes: () => void, no?: () => void) => c.ask({
    title: t("sa_settings_low_latency_warning"), body: t("sa_settings_low_latency_warning_description"), confirm: t("sa_settings_low_latency_understand"), onConfirm: yes, onCancel: no,
  });
  // Android vp_live_left_right (VideoPlayerSettingsScreen): with the controls hidden ◀ ▶ rewind a channel with an archive,
  // instead of opening the channel list and the recently watched.
  add({ key: "vp_live_left_right", icon: "CATCHUP", title: t("sa_settings_live_left_right"), find: t("sa_settings_live_left_right_desc"),
    end: sw(s.liveLeftRightRewinds), ok: () => set({ liveLeftRightRewinds: !s.liveLeftRightRewinds }) });
  // Android vp_rewind_step: how far the first ◀ ▶ press goes in a channel's archive (asked for in the chat: a minute).
  add({ key: "vp_rewind_step", icon: "CATCHUP", title: t("sa_settings_live_rewind_step"), line: rewindLabel(s.liveRewindStep),
    editor: choice(LIVE_REWIND_CHOICES.map((n) => ({ value: n, label: rewindLabel(n), recommended: n === 30 })), liveRewindStepOf(s), (v) => set({ liveRewindStep: v })) });
  add({
    key: "vp_live_latency", icon: "LIVE_TV", title: t("sa_settings_live_latency"), line: latencyLabel(s.liveLatency, s.liveCustomSec),
    editor: () => <LatencyEditor s={s} options={latencyOptions(false)} close={close} setLatency={setLatency} lowWarning={lowWarning} />,
  });
  const latOverrides = Object.keys(s.latencyPerPlaylist).filter((id) => c.playlists.some((p) => p.id === id)).length;
  add({
    key: "vp_latency_sources", icon: "LIVE_TV", title: t("sa_settings_live_latency_per_playlist"), hidden: c.playlists.length === 0,
    line: latOverrides === 0 ? t("sa_common_off") : pl("sa_settings_live_preroll_overrides", latOverrides),
    editor: () => (
      <PerPlaylist<string> playlists={c.playlists} valueOf={(id) => s.latencyPerPlaylist[id]}
        label={(v) => (v === undefined ? t("sa_settings_live_preroll_follow") : latencyLabel(v, s.liveCustomSec))} options={() => latencyOptions(true)}
        onPick={(id, v) => { const next = { ...s.latencyPerPlaylist }; if (v === undefined) delete next[id]; else next[id] = v; set({ latencyPerPlaylist: next }); }} />
    ),
  });
  const timeouts = (follow: boolean): Array<Choice<number | undefined>> => [
    ...(follow ? [{ value: undefined, label: t("sa_settings_live_preroll_follow") }] : []),
    ...[15, 30, 60, 0].map((n) => ({ value: n as number | undefined, label: timeoutLabel(n), recommended: n === 30 })),
  ];
  add({ key: "vp_tune_timeout", icon: "LIVE_TV", title: t("sa_settings_live_tune_timeout"), line: timeoutLabel(s.tuneTimeout),
    editor: choice(timeouts(false), s.tuneTimeout as number | undefined, (v) => set({ tuneTimeout: v ?? 30 })) });
  const toOverrides = Object.keys(s.tuneTimeoutPerPlaylist).filter((id) => c.playlists.some((p) => p.id === id)).length;
  add({
    key: "vp_tune_timeout_sources", icon: "LIVE_TV", title: t("sa_settings_live_tune_timeout_per_playlist"), hidden: c.playlists.length === 0,
    line: toOverrides === 0 ? t("sa_common_off") : pl("sa_settings_live_preroll_overrides", toOverrides),
    editor: () => (
      <PerPlaylist<number> playlists={c.playlists} valueOf={(id) => s.tuneTimeoutPerPlaylist[id]}
        label={(v) => (v === undefined ? t("sa_settings_live_preroll_follow") : timeoutLabel(v))} options={() => timeouts(true)}
        onPick={(id, v) => { const next = { ...s.tuneTimeoutPerPlaylist }; if (v === undefined) delete next[id]; else next[id] = v; set({ tuneTimeoutPerPlaylist: next }); }} />
    ),
  });
  // The TV's own decoder (NATIVE) or the page's players; hls.js also tells the frame rate and bitrate (chat).
  const engines: Array<{ value: Settings["engine"]; label: string }> = [
    { value: "auto", label: t("sa_settings_auto") }, { value: "native", label: "NATIVE" }, { value: "hls", label: "HLS" }, { value: "mpegts", label: "MPEG-TS" },
    // Samsung's own player: on some TVs (Tizen 2.4) channels open sooner on it than in the page (#4736).
    ...(detectPlatform() === "tizen" ? [{ value: "avplay" as const, label: "AVPLAY (SAMSUNG)" }] : []),
  ];
  add({ key: "vp_engine", icon: "PLAY_CIRCLE", title: t("setEngine"), line: engines.find((o) => o.value === s.engine)?.label ?? t("sa_settings_auto"),
    editor: choice(engines.map((o) => ({ ...o, recommended: o.value === "auto" })), s.engine, (v) => set({ engine: v })) });
  // Android vp_audio_lang: the sound track that begins by itself; one picked in the player for a channel or a film goes before it.
  const sounds = [{ value: SOUND_OF_APP, label: t("audioLangApp"), recommended: true }, { value: SOUND_OF_STREAM, label: t("audioLangStream") }, ...languageChoices().map((x) => ({ value: x.code, label: x.name }))];
  add({ key: "vp_audio_lang", icon: "AUDIO", title: t("sa_settings_preferred_audio_language"), line: sounds.find((o) => o.value === s.audioLang)?.label ?? s.audioLang, find: t("pfAudioTrack"),
    editor: choice(sounds, s.audioLang, (v) => set({ audioLang: v })) });
  // The TV's own output decides (#4928): said where people look for a switch.
  add({ key: "vp_surround", icon: "AUDIO", title: t("surroundTitle"), line: t("surroundDesc"), find: "Pass Through", hidden: detectPlatform() === "browser" });
  const skips: Array<Choice<Settings["skipParts"]>> = skipChoices().map((x) => ({ value: x.v, label: x.name, ...(x.note ? { desc: x.note } : {}), recommended: x.v === "auto" }));
  add({ key: "vp_skip", icon: "AUTOPLAY_NEXT", title: kinoWords().skipSet as string, line: skips.find((x) => x.value === s.skipParts)?.label, editor: choice(skips, s.skipParts, (v) => set({ skipParts: v })) });
  add({ key: "vp_vod_buffer", icon: "DOWNLOADS", title: t("sa_settings_vod_buffer"), line: vodBufferLabel(s.vodBuffer),
    editor: choice([0, 10, 20, 30, 60, 120, 300].map((n) => ({ value: n, label: vodBufferLabel(n), recommended: n === 0 })), s.vodBuffer, (v) => set({ vodBuffer: v })) });
  add({ key: "vp_channel_numbers", icon: "LIVE_TV", title: t("sa_settings_channel_numbers"), find: t("sa_settings_line_channel_numbers"), end: sw(s.showNumbers), ok: () => set({ showNumbers: !s.showNumbers }) });
  add({ key: "vp_number_on_logo", icon: "LIVE_TV", title: t("sa_settings_number_on_logo"), find: t("sa_settings_line_number_on_logo"), end: sw(s.numberOnLogo), ok: () => set({ numberOnLogo: !s.numberOnLogo }), hidden: !s.showNumbers });
  add({ key: "vp_number_per_group", icon: "LIVE_TV", title: t("sa_settings_number_per_category"), find: t("sa_settings_number_per_category_desc"), end: sw(s.numberPerGroup), ok: () => set({ numberPerGroup: !s.numberPerGroup }), hidden: !s.showNumbers });
  add({ key: "vp_live_preview", icon: "LIVE_TV", title: t("sa_settings_quick_live_preview"), find: t("sa_settings_line_live_preview"), end: sw(s.preview), ok: () => preview(!s.preview) });
  add({ key: "vp_open_now", icon: "LIVE_TV", title: t("openNowTitle"), find: t("openNowDesc"), end: sw(s.openAtOnce), ok: () => set({ openAtOnce: !s.openAtOnce }), hidden: s.preview });
  add({ key: "vp_panel_dwell", icon: "LIVE_TV", title: t("sa_settings_panel_dwell"), find: t("sa_settings_panel_dwell_desc"), end: sw(s.panelDwell === true), ok: () => set({ panelDwell: s.panelDwell !== true }), hidden: !s.preview });
  add({ key: "vp_preview_audio", icon: "AUDIO", title: t("sa_settings_preview_audio"), find: t("sa_settings_line_preview_sound"), end: sw(s.previewAudio), ok: previewSound, hidden: !s.preview });
  // screens 2.5.4 (Android VideoPlayerSettingsScreen vp_programme_posters): a film's poster from TMDB in the logo's place.
  add({ key: "vp_programme_posters", icon: "IMAGE", title: t("sa_settings_programme_posters"),
    line: c.postersClosed && s.programmePosters && s.metadataOn ? t("postersClosed") : undefined, find: t("sa_settings_programme_posters_description"),
    end: sw(s.programmePosters), ok: () => set({ programmePosters: !s.programmePosters }) });
  add({ key: "vp_seek_posters", icon: "IMAGE", title: t("sa_settings_seek_posters"), find: t("sa_settings_seek_posters_description"),
    end: sw(s.seekPosters), ok: () => set({ seekPosters: !s.seekPosters }) });
  // 2.5.8 (Android vp_info_hide): how long the channel info stays up; the same setting as the player panel's.
  add({ key: "vp_info_hide", icon: "CLOCK", title: t("sa_settings_info_hide"), line: t("seconds", { n: s.osdSeconds }),
    editor: choice(([3, 5, 8, 15, 30] as const).map((n) => ({ value: n, label: t("seconds", { n }), recommended: n === 5 })), s.osdSeconds, (v) => set({ osdSeconds: v })) });

  // ---- Мультиэкран
  const oneOnly = decodersOf(detectPlatform()) < 2;
  const tiles = (n: number) => {
    if (n > 2 && !s.multiviewWarned) {
      c.ask({ title: t("sa_settings_multiview_warning_title"), body: t("sa_settings_multiview_warning_description"), confirm: t("sa_settings_multiview_use_anyway"),
        cancel: t("sa_settings_multiview_keep_two"), onConfirm: () => set({ multiviewTiles: n, multiviewWarned: true }), onCancel: () => set({ multiviewTiles: 2 }) });
      return;
    }
    set({ multiviewTiles: n });
  };
  add({ key: "vp_multiview", icon: "LIST_GRID", title: t("sa_settings_multiview"), line: oneOnly ? t("tbMvDecoder") : undefined, find: t("sa_settings_vp_cat_multiview_summary_mobile"), end: sw(s.multiview), ok: () => set({ multiview: !s.multiview }) });
  add({ key: "vp_multiview_tiles", icon: "LIST_GRID", title: t("sa_settings_multiview_tiles_max"), line: tf("sa_settings_multiview_tiles_max_value", Math.max(2, s.multiviewTiles)), hidden: !s.multiview || oneOnly,
    editor: choice([2, 3, 4].map((n) => ({ value: n, label: tf("sa_settings_multiview_tiles_max_value", n) })), Math.max(2, s.multiviewTiles), (v) => tiles(v)) });
  // Mini player: only where one exists (the browser's picture-in-picture; a Samsung or LG TV has none, so the row is not shown).
  const miniHere = typeof document !== "undefined" && (document as unknown as { pictureInPictureEnabled?: boolean }).pictureInPictureEnabled === true;
  add({ key: "vp_mini", icon: "PIP", title: t("sa_settings_mini_player_root"), line: `${pct(s.miniSize)}, ${t(MINI_AT.find(([v]) => v === s.miniPos)?.[1] ?? "sa_player_mini_bottom_right")}`, hidden: !miniHere, editor: () => <MiniEditor s={s} set={set} close={close} /> });

  // ---- Запись (screens 2.5.4, RecordingSettingsScreen.kt): Android's rows; the line says they are for Android TV.
  add({ key: "rec_reserve", icon: "LIVE_TV", title: t("sa_settings_recording_reserve"), line: t("sa_web_not_here_title"), find: t("sa_settings_recording_reserve_description"), pin: false });
  add({ key: "rec_watching", icon: "PLAY", title: t("sa_settings_record_watching"), line: t("sa_web_not_here_title"), find: t("sa_settings_record_watching_description"), pin: false });
  add({ key: "rec_pre_roll", icon: "HISTORY", title: t("sa_settings_recording_pre_roll"), line: t("sa_web_not_here_title"), find: t("sa_settings_recording_pre_roll_description"), pin: false });
  add({ key: "rec_post_roll", icon: "HISTORY", title: t("sa_settings_recording_post_roll"), line: t("sa_web_not_here_title"), find: t("sa_settings_recording_post_roll_description"), pin: false });

  // ---- Общие настройки
  add({ key: "tab_SPORTS", icon: "SPORTS", title: t("sa_sports_title"), line: t("sa_sports_leagues"), hidden: true });
  const lang = s.language === "auto" ? t("sa_settings_language_system_default") : LANGUAGES.find((l) => l.code === s.language)?.name ?? s.language;
  add({ key: "tab_LANGUAGE", icon: "LANGUAGE", title: t("sa_settings_language"), line: lang });
  add({ key: "app_startup", icon: "POWER", title: t("sa_settings_app_startup"),
    line: s.startup === "channel" && s.startupChannelName ? s.startupChannelName : t(STARTUPS.find((x) => x.v === s.startup)?.k ?? "sa_settings_startup_home"),
    editor: () => <StartupEditor s={s} set={set} channels={c.channels} close={close} /> });
  // A phone only (a TV, a remote and a mouse never vibrate): the light buzz under the finger (packages/ui haptics).
  const touchHere = typeof document !== "undefined" && document.documentElement.dataset.layout === "compact";
  const buttons = tilesHere(), tilesOff = (s.playerTilesOff ?? []).concat(s.multiview ? [] : ["tb-mv"]);
  add({ key: "vp_tiles_edit", icon: "GRID", title: t("ptTitle"), find: t("ptDesc"), end: <span class="set-hex">{buttons.filter((x) => !tileOff(tilesOff, x)).length} / {buttons.length}</span>, editor: () => <TilesEditor s={s} set={set} close={close} /> });
  add({ key: "app_memory", icon: "TRASH", title: t("memTitle"), find: t("memDesc"), editor: () => <MemoryEditor ask={c.ask} close={close} /> });
  add({ key: "app_journal", icon: "CODE", title: t("jrTitle"), find: t("jrDesc"), editor: () => <JournalEditor ask={c.ask} close={close} language={s.language} /> });
  add({ key: "app_haptics", icon: "MOTION", title: t("sa_settings_haptics"), find: t("sa_settings_haptics_desc"), end: sw(s.haptics), hidden: !touchHere,
    ok: () => { setHaptics(!s.haptics); if (!s.haptics) haptic("select"); set({ haptics: !s.haptics }); } });
  add({ key: "check_updates", icon: "REFRESH", title: t("sa_settings_check_updates"), find: t("sa_settings_check_now"), ok: c.openUpdate });
  // In a TV package only: a browser always opens what the site has.
  add({ key: "update_back", icon: "HISTORY", title: t("setRollback"), line: t("memClearDesc"), find: t("setRollbackDesc"), hidden: !packageVersion(), pin: false,
    editor: () => <RollbackList onClose={close} /> });
  add({ key: "update_auto", icon: "REFRESH", title: t("sa_settings_update_auto"), find: t("sa_settings_update_auto_desc"), end: sw(s.autoUpdate), ok: () => set({ autoUpdate: !s.autoUpdate }) });
  const looks = updateCheckOf(s);
  add({ key: "update_every", icon: "CLOCK", title: t("sa_settings_update_every"), line: t(EVERY.find((x) => x.v === looks)?.k ?? "sa_update_every_6h"), find: t("sa_settings_update_startup"),
    editor: choice(EVERY.map((x) => ({ value: x.v, label: t(x.k) })), looks, (v) => set(withUpdateCheck(v))) });
  add({ key: "update_window", icon: "CLOCK", title: t("sa_settings_update_window"), line: t(s.updateWindow === "night" ? "sa_update_window_night" : "sa_update_window_any"),
    ok: () => set({ updateWindow: s.updateWindow === "night" ? "any" : "night" }) });
  add({ key: "tab_NETWORK", icon: "NETWORK", title: t("sa_common_proxy"), line: s.proxyOn && s.proxy ? hostOf(s.proxy) : t("sa_common_off") });
  add({ key: "tab_DNS", icon: "DNS", title: t("sa_settings_dns"), line: s.dnsOn ? (s.dnsServer ? hostOf(s.dnsServer) : t("sa_common_on")) : t("sa_common_off") });
  add({ key: "vp_logging", icon: "CODE", title: t("sa_settings_detailed_playback_logging"), find: t("sa_settings_line_logging"), end: sw(s.playbackLog), ok: () => set({ playbackLog: !s.playbackLog }) });

  const out: Record<string, RowDef> = {};
  for (const r of list) out[r.key] = r;
  return out;
}

function hostOf(url: string): string {
  try { return new URL(url).host || url; } catch { return url; }
}

/** The font names Android shows (donottranslate: not translated). */
export const FONTS: Array<[string, string]> = [
  ["LORA", "Lora"], ["SYSTEM_SANS", "System"], ["MONOSPACE", "Monospace"], ["PLAYFAIR_DISPLAY", "Playfair Display"],
  ["DANCING_SCRIPT", "Dancing Script"], ["POPPINS", "Poppins"], ["PLUS_JAKARTA_SANS", "Plus Jakarta Sans"],
];
export const fontName = (id: string) => FONTS.find((f) => f[0] === id)?.[1] ?? "Plus Jakarta Sans";

/** Live delay: the four choices; Low asks first; Custom opens a 1–60 s stepper (below 8 s it warns when it closes). */
function LatencyEditor(p: {
  s: Settings; options: Array<Choice<string | undefined>>; close: () => void;
  setLatency: (v: Settings["liveLatency"], custom?: number) => void; lowWarning: (yes: () => void, no?: () => void) => void;
}) {
  const [custom, setCustom] = useState<number | null>(null);
  if (custom !== null) {
    const done = () => {
      p.setLatency("custom", custom);
      if (custom < 8) p.lowWarning(() => p.close(), () => { p.setLatency("balanced"); p.close(); });
      else p.close();
    };
    return (
      <>
        <div class="set-editor-sub">{t("sa_settings_custom_live_buffer")}</div>
        <BigStepper value={tf("sa_settings_live_buffer_seconds", custom)} onDone={done} onStep={(d) => setCustom(Math.max(1, Math.min(60, custom + d)))} />
      </>
    );
  }
  return (
    <ChoiceList value={p.s.liveLatency as string | undefined} options={p.options} onClose={p.close}
      onPick={(v) => {
        if (v === "low" || v === "none") { p.close(); p.lowWarning(() => p.setLatency(v)); return; }
        if (v === "custom") { setCustom(p.s.liveCustomSec || 8); return; }
        p.setLatency(v as Settings["liveLatency"]); p.close();
      }} />
  );
}

/** Mini player (MiniPlayerSettingsDialog.kt): the size 10–50 % and where it sits, as the screen is laid out. */
function MiniEditor(p: { s: Settings; set: (x: Partial<Settings>) => void; close: () => void }) {
  return (
    <div class="set-mini">
      <div class="set-label">{t("sa_settings_size")}</div>
      <BigStepper value={pct(p.s.miniSize)} onDone={p.close} onStep={(d) => p.set({ miniSize: Math.max(10, Math.min(50, p.s.miniSize + d * 5)) })} />
      <div class="set-label">{t("sa_settings_position")}</div>
      <div class="set-pills">
        {MINI_AT.map(([v, k]) => (
          <button key={v} class={`st-focusable set-pill${p.s.miniPos === v ? " on" : ""}`} data-focus={`set-mini-${v}`} onClick={() => p.set({ miniPos: v })}>{t(k)}</button>
        ))}
      </div>
    </div>
  );
}

/** A popup-like list in the sheet whose lines are radios or values that change on OK (the Navigation popup's rows). */
function SwitchListish(p: { items: Array<{ label: string; on?: boolean; value?: string; swatch?: string; ok: () => void }>; note?: string }) {
  useEffect(() => { setTimeout(() => focusFirst(document, "set-nav-0"), 0); }, []);
  return (
    <div class="set-choices">
      {p.items.map((it, i) => (
        <button key={i} class={`st-focusable set-choice${it.on ? " on" : ""}`} data-focus={`set-nav-${i}`} onClick={it.ok}>
          {it.swatch ? <i class="set-swatch sm set-choice-swatch" style={{ background: it.swatch }} /> : null}
          <span class="set-choice-body"><span class="set-choice-label">{it.label}</span></span>
          {it.value !== undefined ? <span class="set-choice-value">{it.value}</span> : <span class="set-tick">{it.on ? <TickIcon /> : null}</span>}
        </button>
      ))}
      {p.note ? <div class="set-editor-note">{p.note}</div> : null}
    </div>
  );
}

/** Android caps the startup channel picker at 300 rows (SettingsViewModel.kt startupChannelResults). */
const PICK_MAX = 300;

/**
 * «Кнопки плеера»: each button of the player's bar with its own icon.
 * OK shows or hides it (a hidden one is dimmed). The small arrows move it, and held they keep moving it. OK held on a
 * row picks it up: ▲ ▼ (held too) carry it, OK puts it down. A mouse drags a row up or down. The list stays open.
 */
function TilesEditor(p: { s: Settings; set: RowsCtx["set"]; close: () => void }) {
  const here = useMemo(() => tilesHere(), []);
  const order = fullOrder(p.s.playerTiles ?? []).filter((id) => here.includes(id));
  // Several channels at once have a switch of their own: while it is off the button is not in the player either.
  const off = (p.s.playerTilesOff ?? []).concat(p.s.multiview ? [] : ["tb-mv"]);
  const [grab, setGrab] = useState<string | null>(null);
  // The order as it is this very moment: a held key comes faster than the list is drawn again.
  const live = useRef(order);
  live.current = order;
  /** The same with the buttons this device has not: their places are kept. */
  const whole = useRef<string[]>([]);
  whole.current = fullOrder(p.s.playerTiles ?? []);
  const grabRef = useRef<string | null>(null);
  grabRef.current = grab;
  const press = useRef<{ id: string; picked: boolean } | null>(null);
  const skipUp = useRef(false);
  const arrowHeld = useRef<{ id: string; d: -1 | 1 } | null>(null);
  const drag = useRef<{ id: string; y: number; h: number; done: number; moved: boolean } | null>(null);
  const dragged = useRef(false);
  useEffect(() => { setTimeout(() => focusFirst(document, `pt-${order[0]}`), 0); }, []);

  const toggle = (id: string) => {
    const show = tileOff(off, id);
    // Several channels at once, off by their own switch, count as hidden here.
    const next = toggleTile(p.s.playerTilesOff ?? [], id, show, here.filter((x) => x !== "tb-mv" || p.s.multiview));
    p.set({ playerTilesOff: next, ...(show && id === "tb-mv" ? { multiview: true } : {}) });
  };
  /** One place up or down; false at an end. */
  const move = (id: string, d: -1 | 1): boolean => {
    const next = moveTile(whole.current, id, d, here);
    if (next.join() === whole.current.join()) return false;
    whole.current = next;
    live.current = next.filter((x) => here.includes(x));
    p.set({ playerTiles: next });
    return true;
  };
  const refocus = (key: string) => setTimeout(() => focusFirst(document, key), 40);
  const arrowKey = (id: string, d: -1 | 1) => {
    const at = live.current.indexOf(id);
    return `pt-${id}-${d < 0 ? (at > 0 ? "u" : "d") : (at < live.current.length - 1 ? "d" : "u")}`;
  };

  // Held keys and the mouse drag, wherever the focus is while the list is being redrawn.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const up = e.key === "ArrowUp" || e.keyCode === 38, down = e.key === "ArrowDown" || e.keyCode === 40;
      const g = grabRef.current;
      if (g && (up || down)) {
        e.preventDefault(); e.stopPropagation();
        move(g, up ? -1 : 1);
        refocus(`pt-${g}`);
        return;
      }
      const a = arrowHeld.current;
      if (a && e.repeat && (e.key === "Enter" || e.keyCode === 13)) {
        e.preventDefault(); e.stopPropagation();
        if (move(a.id, a.d)) refocus(arrowKey(a.id, a.d)); else arrowHeld.current = null;
      }
    };
    const onMove = (e: MouseEvent) => {
      const d = drag.current;
      if (!d) return;
      const steps = Math.trunc((e.clientY - d.y) / d.h);
      if (steps === d.done) return;
      for (let n = d.done; n !== steps; n += steps > n ? 1 : -1) move(d.id, steps > n ? 1 : -1);
      d.done = steps; d.moved = true; dragged.current = true;
    };
    const onUp = () => { const d = drag.current; drag.current = null; if (d?.moved) { refocus(`pt-${d.id}`); setTimeout(() => { dragged.current = false; }, 0); } };
    document.addEventListener("keydown", onKey, true);
    document.addEventListener("mousemove", onMove);
    document.addEventListener("mouseup", onUp);
    return () => { document.removeEventListener("keydown", onKey, true); document.removeEventListener("mousemove", onMove); document.removeEventListener("mouseup", onUp); };
  }, []);

  return (
    <div class="set-choices" onKeyDown={(e) => {
      if (e.key !== "ArrowLeft" && e.keyCode !== 37) return;
      e.preventDefault(); e.stopPropagation();
      const arrow = (e.target as HTMLElement).closest<HTMLElement>("[data-arrow]");
      if (grab) setGrab(null);
      else if (arrow) focusFirst(document, `pt-${arrow.dataset.arrow}`); else p.close();
    }}>
      {order.map((id, i) => {
        const def = PLAYER_TILES.find((x) => x.id === id);
        if (!def) return null;
        const hidden = tileOff(off, id);
        const arrowProps = (d: -1 | 1) => ({
          onKeyDown: (e: KeyboardEvent) => {
            if (e.key !== "Enter" && e.keyCode !== 13) return;
            e.preventDefault(); // no click: the key moves it, and held, keeps moving it
            if (e.repeat) return; // the held ones come through the list's own handler
            arrowHeld.current = { id, d };
            if (move(id, d)) refocus(arrowKey(id, d));
          },
          onKeyUp: () => { arrowHeld.current = null; },
          onClick: () => { if (move(id, d)) refocus(arrowKey(id, d)); },
        });
        return (
          <div key={id} class={`set-trow${grab === id ? " grab" : ""}`}>
            <button class={`st-focusable set-choice${hidden ? " off" : ""}`} data-focus={`pt-${id}`}
              onKeyDown={(e) => {
                if (e.key !== "Enter" && e.keyCode !== 13) return;
                e.preventDefault(); // the release decides: a short press shows or hides, a held one picks the row up
                if (!e.repeat) {
                  if (grab === id) { setGrab(null); skipUp.current = true; return; }
                  press.current = { id, picked: false };
                } else if (press.current?.id === id && !press.current.picked && !grab) {
                  press.current.picked = true; setGrab(id);
                }
              }}
              onKeyUp={(e) => {
                if (e.key !== "Enter" && e.keyCode !== 13) return;
                const pr = press.current; press.current = null;
                if (skipUp.current) { skipUp.current = false; return; }
                if (pr && pr.id === id && !pr.picked) toggle(id);
              }}
              onBlur={() => { if (grabRef.current === id && !document.hasFocus()) setGrab(null); }}
              onMouseDown={(e) => { drag.current = { id, y: e.clientY, h: (e.currentTarget as HTMLElement).offsetHeight || 84, done: 0, moved: false }; }}
              onClick={() => { if (!dragged.current) toggle(id); }}>
              <span class="set-ticon"><Icon name={def.icon} size={34} /></span>
              <span class="set-choice-body"><span class="set-choice-label">{t(def.label)}</span>
                {id === "tb-audio" || id === "tb-subs" ? <span class="set-choice-desc">{t("ptWhenChoice")}</span> : null}</span>
            </button>
            {i > 0 ? <button class="st-focusable set-tarrow u" data-arrow={id} data-focus={`pt-${id}-u`} aria-label={t("sa_settings_row_menu_move_up")} {...arrowProps(-1)}><SIcon name="CHEVRON_UP" size={22} /></button> : null}
            {i < order.length - 1 ? <button class="st-focusable set-tarrow d" data-arrow={id} data-focus={`pt-${id}-d`} aria-label={t("sa_settings_row_menu_move_down")} {...arrowProps(1)}><SIcon name="CHEVRON_DOWN" size={22} /></button> : null}
          </div>
        );
      })}
      <button class="st-focusable set-choice set-reset" data-focus="pt-reset" onClick={() => p.set({ playerTiles: [], playerTilesOff: [] })}>
        <span class="set-ticon"><SIcon name="REFRESH" size={34} /></span>
        <span class="set-choice-body"><span class="set-choice-label">{t("ptReset")}</span></span>
      </button>
    </div>
  );
}

/**
 * Запуск приложения (StartupDialogHost + StartupChannelPickerDialog): the four choices; «Выбранный канал» then lists
 * the playlist's channels (number and name, searchable, at most 300), the chosen one ticked.
 */
/** «Память приложения» (Android AppStorage): what the app keeps, what is free, and the button that clears the cache. */
function MemoryEditor(p: { ask: RowsCtx["ask"]; close: () => void }) {
  const [use, setUse] = useState<MemoryUse | null>(null);
  useEffect(() => { void guideKv().then(measureMemory).then(setUse, () => undefined); }, []);
  const size = (n: number) => sizeLabel(n, [t("memB"), t("memKB"), t("memMB")]);
  const row = (label: string, n: number | null | undefined) => ({ value: "info", label: `${label}: ${n === undefined || n === null ? t("memCounting") : size(n)}` });
  const cache = use ? use.guide + use.playlists : 0;
  const options = [
    row(t("memTotal"), use ? use.guide + use.playlists + use.settings : undefined),
    row(t("memGuide"), use?.guide),
    row(t("memPlaylists"), use?.playlists),
    row(t("memSettings"), use?.settings),
    ...(use && use.free !== null ? [row(t("memFree"), use.free)] : []),
    { value: "clear", label: t("memClear"), desc: t("memClearDesc") },
  ];
  return (
    <ChoiceList key={use ? "ready" : "wait"} idPrefix="mem" value="none" options={options} onClose={p.close}
      onPick={(v) => {
        if (v !== "clear") return;
        p.ask({ title: t("memClear"), body: t("memClearAsk", { size: size(cache) }), confirm: t("memClear"), onConfirm: () => { clearDownloads(); const again = () => location.reload(); void bigDropAll().then(again, again); } });
      }} />
  );
}

/** «Журнал и отчёт»: the last errors on this TV; the report goes only when the person presses Send, and shows what goes first. */
function JournalEditor(p: { ask: RowsCtx["ask"]; close: () => void; language: string }) {
  const [view, setView] = useState(false);
  const [state, setState] = useState<"idle" | "sending">("idle");
  const list = entriesNow();
  // Back in the journal's lines goes to the journal's menu, not out of it.
  useSheetBack(view, () => setView(false));
  if (view) {
    const lines = list.slice().reverse().slice(0, 40).map((e) => ({ value: "line", label: lineOf(e) }));
    return <ChoiceList key="lines" idPrefix="jrv" value="none" onClose={() => setView(false)} onPick={() => undefined}
      options={lines.length > 0 ? lines : [{ value: "line", label: t("jrEmpty") }]} />;
  }
  const send = () => {
    p.ask({ title: t("jrSend"), body: t("jrAsk", { n: list.length }), confirm: t("jrSend"), onConfirm: () => {
      setState("sending");
      void sendReport(currentReport(p.language)).then((r) => {
        setState("idle");
        p.ask("code" in r
          ? { title: t("jrSend"), body: t("jrDone", { code: r.code }), confirm: "OK", onConfirm: () => undefined }
          : { title: t("jrSend"), body: t("jrFail", { why: r.error }), confirm: "OK", onConfirm: () => undefined });
      });
    } });
  };
  return (
    <ChoiceList key="menu" idPrefix="jr" value="none" onClose={p.close}
      options={[
        { value: "send", label: state === "sending" ? t("jrSending") : t("jrSend"), desc: t("jrSendDesc") },
        { value: "view", label: t("jrView"), desc: t("jrViewDesc", { n: list.length }) },
        { value: "clear", label: t("jrClear"), desc: "" },
      ]}
      onPick={(v) => { if (v === "send" && state === "idle") send(); else if (v === "view") setView(true); else if (v === "clear") { clearJournal(); p.close(); } }} />
  );
}

function StartupEditor(p: { s: Settings; set: (x: Partial<Settings>) => void; channels: readonly Channel[]; close: () => void }) {
  const [picking, setPicking] = useState(false);
  // Back in the channel list goes to the start-screen choice, not out of it.
  useSheetBack(picking, () => setPicking(false));
  if (picking) return <StartupChannels {...p} back={() => setPicking(false)} />;
  return (
    <ChoiceList key="mode" idPrefix="su" value={p.s.startup} options={STARTUPS.map((x) => ({ value: x.v, label: t(x.k) }))} onClose={p.close}
      onPick={(v) => { if (v === "channel") { setPicking(true); return; } p.set({ startup: v }); p.close(); }} />
  );
}

/** «Выбранный канал»: the playlist's channels by number and name, searchable, at most 300 (StartupChannelPickerDialog). */
function StartupChannels(p: { s: Settings; set: (x: Partial<Settings>) => void; channels: readonly Channel[]; close: () => void; back: () => void }) {
  const [query, setQuery] = useState("");
  const [typing, setTyping] = useState(false);
  const sheet = useSheet();
  const q = query.trim();
  // The same name search as the channel list (layout and look-alike letters do not matter), numbered as in the list.
  const index = useMemo(() => new SearchIndex(p.channels, (c) => c.name), [p.channels]);
  const numbers = useMemo(() => new Map(p.channels.map((c, i) => [c.id, i + 1])), [p.channels]);
  const found = useMemo(() => (q === "" ? p.channels.slice(0, PICK_MAX) : index.search(q).map((r) => r.item).slice(0, PICK_MAX))
    .map((c) => ({ c, n: numbers.get(c.id) ?? 0 })), [q, index, numbers]);
  const chosen = p.s.startup === "channel" ? p.s.startupChannel : "";
  return (
    <>
      <div class="set-choices">
        <button class="st-focusable set-choice" data-focus="set-su-search" onClick={() => setTyping(true)}>
          <span class="set-choice-body"><span class="set-choice-label">{query || t("sa_common_search_hint")}</span></span>
        </button>
      </div>
      {found.length === 0 ? <div class="set-editor-note">{q ? tf("sa_content_no_channels_found", query.trim()) : t("sa_content_no_channels_here")}</div> : (
        <ChoiceList key={`pick-${q}`} idPrefix="suc" value={chosen} onClose={p.back}
          options={found.map((x) => ({ value: historyKey(x.c), label: `${x.n}  ${x.c.name}` }))}
          onPick={(key) => {
            const c = p.channels.find((x) => historyKey(x) === key);
            p.set({ startup: "channel", startupChannel: key, startupChannelName: c?.name ?? "" });
            p.close();
          }} />
      )}
      <Presence show={typing}>
        {(out) => (
          <TextEntry title={t("sa_settings_startup_specific_channel")} hint={t("sa_common_search_hint")} value={query} closing={out}
            onCancel={() => { setTyping(false); setTimeout(() => sheet.focus("set-su-search"), 0); }}
            onDone={(v) => { setQuery(v); setTyping(false); setTimeout(() => sheet.focus("set-su-search"), 0); }} />
        )}
      </Presence>
    </>
  );
}

function TickIcon() {
  return <svg viewBox="0 0 256 256" width={24} height={24} fill="currentColor" aria-hidden="true"><path d="M229.66,77.66l-128,128a8,8,0,0,1-11.32,0l-56-56a8,8,0,0,1,11.32-11.32L96,188.69,218.34,66.34a8,8,0,0,1,11.32,11.32Z" /></svg>;
}

/** Which rows each group page lists, under which headings (SettingsScreen.kt partDefs, VideoPlayerSettingsScreen.kt parts). */
export const GROUP_ITEMS: Record<string, Item[]> = {
  sources: [{ h: "sa_settings_sources_title", first: true }, "tab_SOURCES", "tab_EPG"],
  guide: [{ h: "sa_settings_part_guide_catchup", first: true }, "epg_offset", "reminders", "reminder_lead", "guide_days", "catchup", "catchup_sources",
    "tab_GUIDE_WIDTH", { h: "sa_settings_part_programme" }, "vp_programme_posters", "vp_seek_posters"],
  design: ["design"],
  appearance: [{ h: "sa_settings_part_theme", first: true }, "theme", "accent", "focus_highlight", "focus_width", "festive", "tab_GLASS_EFFECT",
    { h: "sa_settings_part_text" }, "fonts", "font_size", "logo_source", "logo_plate", "logo_folder", "logo_size", "popup_size", "ui_zoom",
    { h: "sa_settings_part_animation" }, "interface_look", "animations", "motion_speed", "motion_auto"],
  layout: [{ h: "sa_settings_part_navigation", first: true }, "navigation", "nav_empty", "nav_vod", "live_layout", "live_opens_in", "tab_CH_NAV",
    { h: "sa_settings_part_lists" }, "tab_PANEL_WIDTH", "browsing_lists", "tab_CONTENT_MENUS", "tab_WEATHER",
    { h: "sa_settings_part_categories" }, "cat_all", "cat_archive",
    { h: "sa_settings_part_channels_list" }, "vp_channel_numbers", "vp_number_on_logo", "vp_big_program", "vp_days_look", "vp_days_color", "vp_number_per_group", "vp_live_preview", "vp_open_now", "vp_panel_dwell", "vp_preview_audio", "vp_preview_size", "vp_columns", "vp_channel_view", "vp_channel_rows", "vp_list_wrap",
    { h: "groupRecent" }, "cat_recent", "vp_recents", "recent_pictures", "recent_preview", "home_row", "recent_limit", "recent_clear",
    { h: "sa_common_nav_movies" }, "film_trailer", "film_picks"],
  content: ["tab_CUSTOMIZE", "tab_SPORTS"],
  player: [{ h: "sa_settings_vp_cat_player", first: true }, "vp_engine", "vp_audio_lang", "vp_surround", "vp_external", "vp_mini", "vp_skip", "vp_vod_buffer",
    { h: "sa_settings_vp_cat_controls" }, "vp_tiles_edit", "vp_clock", "clock_corner", "clock_size", "clock_weight", "clock_bg", "clock_color", "clock_alpha", "vp_info_clock", "vp_info_clock_place", "vp_info_first", "vp_info_stream", "vp_info_story", "vp_info_text", "vp_info_hide"],
  picture: [{ h: "sa_settings_vp_cat_picture", first: true }, "vp_zoom", "vp_reset_zoom", { h: "sa_settings_vp_cat_frame_rate" }, "vp_afr", "vp_afr_pause", "vp_afr_resolution"],
  live: [{ h: "sa_settings_vp_cat_live_tuning", first: true }, "vp_live_preview", "vp_panel_dwell", "vp_live_latency", "vp_latency_sources", "vp_zap_spinner", "vp_tune_timeout", "vp_tune_timeout_sources", "vp_user_agent", "vp_live_left_right", "vp_rewind_step"],
  watching: [{ h: "sa_settings_vp_cat_multiview", first: true }, "vp_multiview", "vp_multiview_tiles",
    // screens 2.5.4 (Android a8ce6c4 RecordingSettingsRows): a TV browser cannot record a stream, so each opens the page
    // that says it is only in the Android TV app.
    { h: "sa_recording_settings_group" }, "rec_reserve", "rec_watching", "rec_pre_roll", "rec_post_roll"],
  app: [{ h: "sa_settings_app_group", first: true }, "tab_LANGUAGE", "app_startup", "app_haptics", "app_memory", "app_journal",
    { h: "sa_settings_part_updates" }, "check_updates", "update_every", "update_auto", "update_window", "update_back",
    { h: "sa_settings_group_network" }, "tab_NETWORK", "tab_DNS",
    { h: "sa_settings_part_diagnostics" }, "vp_logging"],
};

