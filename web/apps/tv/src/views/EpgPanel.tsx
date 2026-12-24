import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, Popup, Presence, Toggle, useOwnBack } from "@skmate/ui";
import type { GuideData, SourceOutcome } from "@skmate/epg";
import { guidesForPlaylist, SHARED_GUIDES } from "@skmate/epg";
import { t } from "../i18n";
import type { PlaylistEntry } from "../state/playlists";
import { normalizeUrl } from "../state/playlists";
import type { Settings } from "../state/settings";
import { guideErrorText } from "../state/guideRest";
import { autoGuides as lightOnOld } from "../state/useGuide";
import { EPG_EVERY, RefreshRows } from "./refreshRows";
import type { GuideStatus } from "../state/useGuide";
import { clock } from "../time";
import { Confirm } from "./Confirm";
import { SHeading, SIcon, SNote, SRow, useSheet, OverSheet } from "./SettingsKit";
import { TextEntry } from "./TextEntry";

interface Props {
  settings: Settings;
  onChange: (s: Settings) => void;
  data: GuideData;
  status: GuideStatus;
  outcomes: SourceOutcome[];
  channelCount: number;
  /** This playlist's channels the guide is linked to (useGuide linkedHere). */
  linked?: number;
  active: PlaylistEntry | null;
  headerGuides: string[];
  onRefresh: () => void;
  onClear: () => void;
}

const DAY = 86_400_000;

/** "today at 12:30", "yesterday at 08:05", "24.11 at 19:00": when something happened, in plain words. */
export function when(ms: number, now = Date.now()): string {
  const d = new Date(ms);
  const midnight = new Date(now);
  midnight.setHours(0, 0, 0, 0);
  const time = clock(ms);
  if (ms >= midnight.getTime()) return t("whenToday", { t: time });
  if (ms >= midnight.getTime() - DAY) return t("whenYesterday", { t: time });
  const date = `${String(d.getDate()).padStart(2, "0")}.${String(d.getMonth() + 1).padStart(2, "0")}`;
  return t("whenDate", { d: date, t: time });
}

/** The guide in one line: when it was updated and how many channels of the playlist have a programme. */
/** [linked]: this playlist's channels with a guide (never more than [channelCount]; the guide may hold others'). */
export function guideLine(data: GuideData, channelCount: number, linked: number = Math.min(data.linked, channelCount)): string {
  return data.updatedAt === 0 ? t("epgNever") : t("epgUpdated", { when: when(data.updatedAt), linked, total: channelCount });
}

/** The public guides Android offers as one switch each (EpgCatalog.kt). */
export const EPG_CATALOG: Array<{ name: string; url: string }> = [
  { name: "TV Team", url: "http://epg.team/tvteam.xml.gz" },
  { name: "it999 RU (epg.one)", url: "http://epg.it999.ru/ru2.xml.gz" },
  { name: "it999 Edem", url: "http://epg.it999.ru/edem.xml.gz" },
  { name: "epg.one", url: "http://epg.one/epg.xml.gz" },
];

/** How many guides feed the channels now: those the playlist names (when automatic) and the viewer's own. */
export function epgSourceCount(s: Settings, active: PlaylistEntry | null, headerGuides: string[]): number {
  const auto = s.epgAuto && active ? lightOnOld(guidesForPlaylist(active.name, active.url, headerGuides, s.epgShared)) : [];
  return auto.length + s.epgSources.length;
}

const bare = (url: string) => url.replace(/^https?:\/\//, "");

/** [list] with [made] in the place of the guide [id] (null: a new one, last): the order is which guide a channel is filled from first. */
export function withGuide<G extends { id: string; url: string }>(list: readonly G[], id: string | null, made: G): G[] {
  const at = id === null ? -1 : list.findIndex((x) => x.id === id);
  const out = at < 0 ? [...list, made] : list.map((x, i) => (i === at ? made : x));
  return out.filter((x) => x === made || x.url !== made.url);
}

/** `RowActionsPopup`: the guide's name and its actions. */
function Actions(p: { title: string; actions: Array<{ icon: string; text: string; danger?: boolean; run: () => void }>; onClose: () => void }) {
  const root = useRef<HTMLDivElement>(null);
  useOwnBack(root, p.onClose);
  useEffect(() => { setTimeout(() => focusFirst(document, "eact-0"), 0); }, []);
  return (
    <OverSheet app>
      <div ref={root}>
        <Popup title={p.title} width={600} onClose={p.onClose} returnFocus>
          {p.actions.map((a, i) => (
            <button key={a.text} class={`st-focusable st-option${a.danger ? " danger" : ""}`} data-focus={`eact-${i}`} onClick={() => { p.onClose(); a.run(); }}>
              <span class={`st-option-lead${a.danger ? " set-danger" : ""}`}><SIcon name={a.icon} size={28} /></span>
              <span class="st-option-body"><span class="st-option-title">{a.text}</span></span>
            </button>
          ))}
        </Popup>
      </div>
    </OverSheet>
  );
}

/**
 * Источники EPG (EpgSourcesScreen.kt in the sheet): one row per guide — the ones the playlist names, then the viewer's
 * own — with how it did under the name (OK: Обновить / Изменить / Удалить), the catalogue of public guides as one switch
 * each, and "Добавить EPG".
 */
export function EpgPanel(p: Props) {
  const { settings: s } = p;
  const sheet = useSheet();
  const [error, setError] = useState<string | null>(null);
  const [acting, setActing] = useState<{ id: string; name: string; url: string; own: boolean } | null>(null);
  const [typing, setTyping] = useState<{ id: string | null; url: string } | null>(null);
  const [asking, setAsking] = useState<string | null>(null);
  const autoGuides = s.epgAuto && p.active ? lightOnOld(guidesForPlaylist(p.active.name, p.active.url, p.headerGuides, s.epgShared)) : [];
  const syncing = p.status.kind === "syncing";
  const doomed = s.epgSources.find((x) => x.id === asking);

  const lineOf = (url: string): { text: string; error?: boolean } => {
    if (syncing) return { text: t("sa_settings_epg_sources_syncing_label") };
    const o = p.outcomes.find((x) => x.source.url === url);
    if (!o || o.spare) return { text: p.data.updatedAt > 0 ? guideLine(p.data, p.channelCount, p.linked) : t("sa_settings_epg_sources_not_synced") };
    if (!o.ok) return { text: guideErrorText(url, o.error ?? "") ?? bare(url), error: true };
    return { text: o.linked > 0 ? t("epgSrcOk", { linked: o.linked }) : t("epgSrcNone") };
  };
  /** An error there are no words for is shown as it is. */
  const errorOf = (url: string) => { const e = p.outcomes.find((x) => x.source.url === url && !x.ok)?.error; return e && guideErrorText(url, e) === null ? e : null; };

  const save = (id: string | null, url: string) => {
    const clean = normalizeUrl(url);
    if (!clean) { setError(t("epgBadUrl")); return; }
    setError(null);
    p.onChange({ ...s, epgSources: withGuide(s.epgSources, id, { id: `own:${clean}`, name: bare(clean).split("/")[0] ?? clean, url: clean }) });
    setTimeout(() => sheet.focus(`epg-own:${clean}`), 0);
  };
  const remove = (id: string) => {
    const at = s.epgSources.findIndex((x) => x.id === id);
    const rest = s.epgSources.filter((x) => x.id !== id);
    const next = rest[Math.min(at, rest.length - 1)]; // the one now in its place
    p.onChange({ ...s, epgSources: rest });
    setTimeout(() => sheet.focus(next ? `epg-${next.id}` : "epg-add"), 0);
  };
  const isShared = (url: string) => SHARED_GUIDES.some((g) => g.url === url);
  /** A catalog guide is on when added by hand, or when it is a shared guide still left on (one switch, one truth). */
  const catalogOn = (url: string) => s.epgSources.some((x) => x.url === url) || (isShared(url) && s.epgShared && autoGuides.some((g) => g.url === url));
  const toggleCatalog = (url: string, name: string) => {
    if (isShared(url)) {
      const on = catalogOn(url);
      p.onChange({ ...s, epgShared: !on, epgSources: s.epgSources.filter((x) => x.url !== url) });
      return;
    }
    const on = s.epgSources.some((x) => x.url === url);
    p.onChange({ ...s, epgSources: on ? s.epgSources.filter((x) => x.url !== url) : [...s.epgSources, { id: `own:${url}`, name, url }] });
  };
  const row = (id: string, name: string, url: string, own: boolean) => {
    const st = lineOf(url);
    const err = errorOf(url);
    return (
      <SRow key={id} id={`epg-${id}`} icon="EPG" title={name} line={st.text}
        end={err ? <span class="set-err-end">{err}</span> : undefined}
        onOk={() => setActing({ id, name, url, own })} />
    );
  };

  return (
    <div class="epg-panel">
      <RefreshRows id="epg-refresh" value={s.epgEvery} choices={EPG_EVERY} busy={syncing}
        onPick={(v) => p.onChange({ ...s, epgEvery: v })} onNow={p.onRefresh} />
      {autoGuides.length + s.epgSources.length === 0 ? <SNote title={t("sa_settings_epg_sources_empty")} /> : null}
      {autoGuides.map((g) => row(`auto:${g.url}`, g.name, g.url, false))}
      {s.epgSources.map((x) => row(x.id, x.name, x.url, true))}
      <SHeading text={t("sa_settings_epg_catalog")} />
      <SNote title="" body={t("sa_settings_epg_catalog_description")} />
      {EPG_CATALOG.map((g) => (
        <SRow key={g.url} id={`epgc-${g.url}`} icon="EPG" title={g.name} end={<Toggle on={catalogOn(g.url)} />}
          onOk={() => toggleCatalog(g.url, g.name)} />
      ))}
      <SRow id="epg-add" icon="ADD" title={t("sa_content_epg_add")} line={error ?? undefined} className={error ? "pl-bad" : undefined} onOk={() => setTyping({ id: null, url: "" })} />
      {acting ? (
        <Actions title={acting.name} onClose={() => setActing(null)} actions={[
          { icon: "REFRESH", text: t("sa_settings_sources_resync"), run: p.onRefresh },
          ...(acting.own ? [
            { icon: "PENCIL", text: t("sa_common_edit"), run: () => setTyping({ id: acting.id, url: acting.url }) },
            { icon: "TRASH", text: t("sa_common_delete"), danger: true, run: () => setAsking(acting.id) },
          ] : []),
        ]} />
      ) : null}
      <Presence show={typing !== null}>
        {(out) => (
          <TextEntry icon="epg" title={t(typing?.id ? "epgLinkTitle" : "sa_content_epg_add")} hint={t("epgLinkHint")} value={typing?.url ?? ""} closing={out}
            onCancel={() => { const back = typing?.id ? `epg-${typing.id}` : "epg-add"; setTyping(null); setTimeout(() => sheet.focus(back), 0); }}
            onDone={(v) => { const id = typing?.id ?? null; setTyping(null); if (v.trim()) save(id, v); else setTimeout(() => sheet.focus(id ? `epg-${id}` : "epg-add"), 0); }} />
        )}
      </Presence>
      {doomed ? <Confirm title={t("epgDeleteTitle")} body={doomed.url} confirm={t("sa_common_delete")} onConfirm={() => { setAsking(null); remove(doomed.id); }} onCancel={() => setAsking(null)} /> : null}
    </div>
  );
}
