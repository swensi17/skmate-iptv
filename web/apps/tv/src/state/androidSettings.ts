import { LIVE_REWIND_CHOICES } from "../views/archiveSeek";
import { LANGUAGES } from "../i18n/languages";
import { bufferFor, clampZoom, DEFAULTS, ONCE, type Settings } from "./settings";

/*
 * The settings of an Android backup that this app has too, by the names in its file (SettingsRepository.kt). A name or a
 * value unknown here is passed over, and what is here stays. What belongs to the other device (its players, decoders,
 * sound output, folders) is not taken at all.
 */

type To = (v: unknown) => Partial<Settings> | null;

const yes = (key: keyof Settings): To => (v) => (typeof v === "boolean" ? { [key]: v } as Partial<Settings> : null);
const num = (key: keyof Settings, min: number, max: number): To => (v) => (typeof v === "number" && isFinite(v) && v >= min && v <= max ? { [key]: v } as Partial<Settings> : null);
const one = (key: keyof Settings, all: readonly unknown[]): To => (v) => (all.indexOf(v) >= 0 ? { [key]: v } as Partial<Settings> : null);
/** A value by its name there. */
const by = <K extends keyof Settings>(key: K, names: Record<string, Settings[K]>): To => (v) => (typeof v === "string" && Object.prototype.hasOwnProperty.call(names, v) ? { [key]: names[v] } as unknown as Partial<Settings> : null);
const color = (key: keyof Settings, also: readonly string[] = [""]): To => (v) => (typeof v === "string" && (also.indexOf(v) >= 0 || /^#[0-9a-f]{6}$/i.test(v)) ? { [key]: v } as Partial<Settings> : null);

const FONTS: Record<string, string> = {};
for (const f of ["LORA", "SYSTEM_SANS", "MONOSPACE", "PLAYFAIR_DISPLAY", "DANCING_SCRIPT", "POPPINS", "PLUS_JAKARTA_SANS"]) FONTS[f] = f;

const MAP: Record<string, To> = {
  theme_mode: by("theme", { SYSTEM: "system", DARK: "dark", LIGHT: "light", OLED: "black", MIDNIGHT: "midnight", VIOLET: "violet", FOREST: "forest", COFFEE: "coffee" }),
  accent_color: by("accent", { TEAL: "teal", BLUE: "blue", VIOLET: "violet", GREEN: "green", AMBER: "amber", INK: "ink" }),
  accent_custom: color("accentHex"),
  focus_highlight_color: color("focusColor"),
  animation_level: by("motion", { FULL: "auto", OFF: "off" }),
  main_font_family: by("fontFamily", FONTS),
  font_size_percent: num("fontSize", 60, 140),
  popup_font_size_percent: num("popupFontSize", 50, 120),
  popup_size_percent: num("popupSize", 50, 120),
  ui_zoom_percent: (v) => (typeof v === "number" && v >= 50 && v <= 150 ? { uiScale: clampZoom(v) } : null),
  list_logo_scale: num("logoSize", 70, 130),
  channel_logo_source: by("logoSource", { AUTO: "auto", PLAYLIST: "playlist", GUIDE: "guide" }),
  live_view: by("liveOpensIn", { LIST: "list", GUIDE: "guide" }),
  live_preview: yes("preview"),
  live_preview_audio: yes("previewAudio"),
  live_preview_audio_set: yes("previewAudioSet"),
  programme_posters: yes("programmePosters"),
  seek_poster: yes("seekPosters"),
  film_picks: yes("filmPicks"),
  film_trailer: yes("filmTrailer"),
  cat_all: yes("catAll"),
  cat_recent: yes("catRecent"),
  cat_archive: yes("catArchive"),
  direct_tune: yes("directTune"),
  cyclic_scroll: yes("listWrap"),
  back_to_channel: yes("backToLive"),
  live_left_right_rewinds: yes("liveLeftRightRewinds"),
  auto_play_next: yes("autoPlayNext"),
  skip_parts: one("skipParts", ["auto", "ads", "intros", "ask", "off"]),
  seek_step_sec: num("seekStep", 1, 600),
  live_rewind_step_sec: one("liveRewindStep", LIVE_REWIND_CHOICES),
  info_hide_secs: one("osdSeconds", [3, 5, 8, 15, 30]),
  live_latency_mode: by("liveLatency", { NONE: "none", LOW: "low", BALANCED: "balanced", STABLE: "stable", CUSTOM: "custom" }),
  live_latency_custom_secs: num("liveCustomSec", 1, 60),
  default_zoom: (v) => {
    const mode = ({ FIT: "fit", FILL: "crop", STRETCH: "stretch", SCALE_135: "135", ORIGINAL: "original", FORCE_16_9: "16_9", FORCE_4_3: "4_3", FORCE_239: "2_39" } as Record<string, Settings["zoomMode"]>)[String(v)];
    return mode ? { zoomMode: mode, aspect: mode === "crop" ? "cover" : mode === "stretch" ? "fill" : "fit" } : null;
  },
  player_clock: yes("playerClock"),
  player_corner_clock: yes("infoClock"),
  player_corner_clock_pos: one("infoClockPlace", [0, 1, 2]),
  player_recents: yes("playerRecents"),
  player_about: yes("infoStory"),
  player_stream_facts: yes("infoStream"),
  player_programme_first: yes("infoShowFirst"),
  player_info_text: (v) => (typeof v === "number" && v >= 100 && v <= 160 ? { infoText: Math.round((v - 100) / 20) } : null),
  player_panel_columns: yes("threeColumns"),
  player_panel_dwell: yes("panelDwell"),
  channel_spinner: yes("zapSpinner"),
  festive_decor_281: yes("festive"),
  multiview_enabled: yes("multiview"),
  multiview_tiles: one("multiviewTiles", [1, 2, 3, 4]),
  multiview_warning_accepted: yes("multiviewWarned"),
  reminder_mode: by("reminderMode", { ASK: "ask", SWITCH: "switch", NOTIFY: "notify" }),
  reminder_lead_min: one("reminderLead", [0, 1, 5]),
  epg_offset_minutes: num("epgOffsetMin", -720, 840),
  guide_days_to_keep: num("guideDays", 1, 14),
  catchup_timezone: by("catchupTz", { AUTOMATIC: "auto", DEVICE: "device", MANUAL: "manual" }),
  catchup_offset_minutes: num("catchupOffsetMin", -720, 840),
  weather_enabled: yes("weatherOn"),
  weather_location: (v) => (typeof v === "string" ? { weatherPlace: v } : null),
  weather_fahrenheit: (v) => (typeof v === "boolean" ? { tempUnit: v ? "f" : "c" } : null),
  clock_time_color: color("clockTimeColor", ["", "accent"]),
  clock_date_color: color("clockDateColor", ["", "accent"]),
  clock_weather_color: color("clockWeatherColor", ["", "accent"]),
  nav_films_apart: yes("vodApart"),
  ch_nav_enabled: yes("chNav"),
  ui_language: (v) => (v === "" ? { language: "auto" } : LANGUAGES.some((l) => l.code === v) ? { language: v as Settings["language"] } : null),
};

/** Puts [from], the settings of an Android backup, and its [guides] to the settings in [items]. */
export function fromAndroidSettings(items: Record<string, string>, from: Record<string, unknown>, guides: Settings["epgSources"]): void {
  const KEY = "skmate.settings.v1", had = items[KEY];
  let now: Partial<Settings> = {};
  try { now = (JSON.parse(had ?? "null") as Partial<Settings> | null) ?? {}; } catch { /* unreadable: from the defaults */ }
  let next: Partial<Settings> = { ...now };
  for (const name of Object.keys(from)) if (Object.prototype.hasOwnProperty.call(MAP, name)) next = { ...next, ...(MAP[name] as To)(from[name]) };
  if (from.live_latency_mode !== undefined && next.liveLatency) next.buffer = bufferFor(next.liveLatency, next.liveCustomSec ?? DEFAULTS.liveCustomSec);
  const own = Array.isArray(next.epgSources) ? next.epgSources.slice() : [];
  for (const g of guides) if (!own.some((x) => x.url === g.url)) own.push(g);
  if (own.length > 0) next.epgSources = own;
  if (Object.keys(next).length === 0) return;
  // Settings kept here for the first time: none of the one-time changes of old defaults is for them (settings.ts save).
  if (had === undefined) for (const k of ONCE) items[k] ??= "1";
  items[KEY] = JSON.stringify(next);
}
