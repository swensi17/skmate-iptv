import { kindOf, PLAYLIST_KINDS, type PlaylistKind } from "@skmate/core";
import { fromEntries } from "../state/library";
import { useEffect, useRef, useState } from "preact/hooks";
import { PL_EVERY, RefreshRows } from "./refreshRows";
import { focusFirst, Icon, Popup, Presence, Toggle, useLayout, useOwnBack } from "@skmate/ui";
import { t } from "../i18n";
import { desktop, type CompanionPayload } from "../state/desktop";
import { isLocal, maybePlaylist, nameOfFile } from "../state/localFiles";
import { freeName, isLibrary, nameFromUrl, splitLists, stalkerSource, xtreamUrl, type PlaylistStore } from "../state/playlists";
import type { Status } from "../state/usePlaylists";
import { EditPlaylist, kindWords } from "./EditPlaylist";
import { LinkDialog } from "./LinkDialog";
import { ASK_MS, readCopiedPlaylist } from "../platform/clipboard";
import { ChoiceList, EditorLayer, SIcon, SHeading, SNote, SRow, useSheet, useSheetBack, OverSheet } from "./SettingsKit";
import { useFilePicker } from "./useFilePicker";
import { useNaming } from "./useNaming";
import { canPickFiles } from "../platform/files";
import { OURS, setKinoOff, useKinoOff } from "../state/kino";
import { kinoWords } from "./kinoWords";
import { AddSourceForm, FormRow, KIND_MARK, SourceWindow, type Kind } from "./AddSource";

interface Props {
  store: PlaylistStore;
  status: Status;
  /** How many channels the playlist in use has now (0 while it loads). */
  channelCount: number;
  /** How much of it is films and series, 0 to 1. */
  filmShare: number;
  onAdd: (input: string, name?: string, kind?: PlaylistKind) => string | null;
  onAddFile: (fileName: string, text: string, kind?: PlaylistKind, name?: string) => Promise<string | null>;
  onSelect: (id: string) => void;
  onEdit: (id: string, name: string, url: string, kind?: PlaylistKind) => string | null;
  onAskDelete: (id: string) => void;
  /** Settings › playlist update (2.6.9) and "Update now". */
  every: number;
  onEvery: (v: number) => void;
  onRefresh: () => void;
}

/** The line under a playlist's name: where it comes from, never the whole link (it may carry a login or a token). */
function sourceOf(url: string): string {
  if (isLocal(url)) return t("plFileSub");
  try { return new URL(url).host; } catch { return ""; }
}

/**
 * Adding a source (ManageSourcesScreen.kt): where the viewer has a phone to fill the form on (the Windows app) a first
 * page asks "From your phone" or "Type it here" (AddSourceChooserScreen.kt); elsewhere the form opens at once. The form
 * is a window over the screen (AddSourceScreen.kt in StageFormPage); once a playlist is added it closes by itself and
 * the list shows the new one in use.
 */
function AddSource(p: {
  closing: boolean; busy: boolean; chooser: boolean; /** A library of films is added, not a playlist of channels. */ library: boolean; onPhone: () => void; onChooser: () => void; onClose: () => void; onDone: () => void;
  onAdd: (link: string, name?: string, kind?: PlaylistKind) => string | null; onAddFile: Props["onAddFile"]; names: PlaylistStore["list"];
}) {
  const [kind, setKind] = useState<Kind>("m3u");
  const KINO = kinoWords(), what = p.library ? KINO.add as string : t("sa_setup_add_source"), as: PlaylistKind | undefined = p.library ? "movies" : undefined;
  return (
    <SourceWindow closing={p.closing} parents={p.chooser ? [t("sa_settings_playlists")] : [what]} onClose={p.onClose}
      title={p.chooser ? what : t("sa_settings_add_type_here")}
      icon={p.library ? "movies" : p.chooser ? "playlist" : KIND_MARK[kind]} description={p.library ? KINO.addHint : t("sa_setup_byo_source_description")}>
      {p.chooser ? (
        <ChooserRows library={p.library} onPhone={p.onPhone} onType={p.onChooser}
          onFile={async (fileName, text, name) => { const err = await p.onAddFile(fileName, text, as, name); if (!err) p.onDone(); return err; }}
          onLink={(link, name) => { const err = p.onAdd(link, name, as); if (!err) p.onDone(); return err; }} names={p.names} />
      ) : (
        <AddSourceForm idPrefix="pl" library={p.library} busy={p.busy} onKind={setKind}
          onSubmit={(link, name, has) => { const err = p.onAdd(link, name, has); if (!err) p.onDone(); return err; }}
          onFile={async (fileName, text, has, name) => { const err = await p.onAddFile(fileName, text, has, name); if (!err) p.onDone(); return err; }} />
      )}
    </SourceWindow>
  );
}

/** "From your phone", "From the clipboard", "From a file" and "Type it here", each with its short line (AddSourceChooserScreen.kt). */
function ChooserRows(p: { library: boolean; onPhone: () => void; onType: () => void; onFile: (fileName: string, text: string, name?: string) => Promise<string | null>; onLink: (link: string, name: string) => string | null; names: PlaylistStore["list"] }) {
  const { compact, size } = useLayout();
  // On the phone itself there is nothing to scan from a TV: it types and pastes right here (the same as in Wizard.tsx).
  const here = compact && size === "phone" && !desktop();
  useEffect(() => { const h = setTimeout(() => focusFirst(document, here ? "pl-ch-paste" : "pl-ch-phone"), 30); return () => clearTimeout(h); }, []);
  const [pasteErr, setPasteErr] = useState<string | null>(null);
  const [pasting, setPasting] = useState(false);
  const from = useRef("pl-ch-file");
  const naming = useNaming(setPasteErr, () => focusFirst(document, from.current));
  const file = useFilePicker("playlist", (fileName, text) => {
    if (!maybePlaylist(text)) return p.onFile(fileName, text);
    from.current = "pl-ch-file";
    naming.ask(nameOfFile(fileName), (name) => p.onFile(fileName, text, name));
    return null;
  }, setPasteErr);
  // What was copied on this TV: a link as a playlist address, an M3U text as a playlist file.
  const paste = async () => {
    if (pasting) return;
    setPasting(true); setPasteErr(null);
    const got = await (compact ? readCopiedPlaylist(ASK_MS) : readCopiedPlaylist());
    setPasting(false);
    if (!got) { setPasteErr(t("pasteNone")); return; }
    from.current = "pl-ch-paste";
    if (got.kind === "link") naming.ask(nameFromUrl(got.link), (name) => p.onLink(got.link, name));
    else naming.ask(freeName(t("plMine"), p.names), (name) => p.onFile("playlist.m3u", got.text, name));
  };
  const end = <span class="sw-chevron"><Icon name="chevron" size={20} /></span>;
  return (
    <div class="src-form">
      {here ? null : <FormRow id="pl-ch-phone" icon="PHONE" title={t("sa_setup_from_phone")} line={t("sa_settings_line_add_from_phone")} end={end} onClick={p.onPhone} />}
      <FormRow id="pl-ch-paste" icon="DOWNLOADS" title={t("pasteFrom")} line={pasting ? t("playlistLoading") : t(compact ? "cardPasteLine" : "pasteFromLine")}
        onClick={() => void paste()} />
      {canPickFiles() ? <FormRow id="pl-ch-file" icon="FOLDER" title={t("plFilePick")} line={t("plKindHintFile")} onClick={file.open} /> : null}
      {file.node}
      {naming.node}
      {pasteErr ? <div class="src-field-error"><span>{pasteErr}</span></div> : null}
      <FormRow id="pl-ch-type" icon="PENCIL" title={t("sa_settings_add_type_here")} line={p.library ? undefined : t(compact ? "cardTypeLine" : "sa_settings_line_add_type_here")} end={end} onClick={p.onType} />
    </div>
  );
}

/** `RowActionsPopup` (SettingsStage.kt): StagePopup 600 wide, the item's name as its title, one option per action. */
function ActionsPopup(p: { title: string; actions: Array<{ icon: string; text: string; danger?: boolean; run: () => void }>; onClose: () => void }) {
  const root = useRef<HTMLDivElement>(null);
  useOwnBack(root, p.onClose);
  useEffect(() => { setTimeout(() => focusFirst(document, "act-0"), 0); }, []);
  return (
    <OverSheet app>
      <div ref={root}>
        <Popup title={p.title} width={600} onClose={p.onClose} returnFocus>
          {p.actions.map((a, i) => (
            <button key={a.text} class={`st-focusable st-option${a.danger ? " danger" : ""}`} data-focus={`act-${i}`} onClick={() => { p.onClose(); a.run(); }}>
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
 * Плейлисты (ManageSourcesScreen.kt in the sheet): "Показывать плейлист" when there are several, one row per playlist
 * (its source and channels under the name, "По умолчанию" on the one in use; OK opens its actions), then "Добавить
 * плейлист". The web app has no "all playlists at once", nor off / info / re-sync / clean names: Edit and Delete only.
 */
export function PlaylistsPanel(p: Props) {
  // A playlist from a phone, as on Android: the phone opens this computer's address and sends the form (Windows app).
  const [editing, setEditing] = useState<string | null>(null);
  const [remote, setRemote] = useState(false);
  /** "Add a library" was pressed: what comes, from here or from a phone, goes among the films. */
  const [library, setLibrary] = useState(false);
  const off = useKinoOff(), KINO = kinoWords();
  const [remoteError, setRemoteError] = useState<string | null>(null);
  // null: closed; "choose": the two ways (a phone or here); "type": the form.
  const [adding, setAdding] = useState<"choose" | "type" | null>(null);
  const [actions, setActions] = useState<string | null>(null);
  const [choosing, setChoosing] = useState(false);
  const sheet = useSheet();
  const back = (id: string) => sheet.focus(id);
  useSheetBack(choosing, () => { setChoosing(false); back("pl-show"); });
  const take = async (x: CompanionPayload) => {
    let err: string | null;
    const as: PlaylistKind | undefined = library ? "movies" : undefined;
    if (x.type === "m3u" && x.playlistContent.trim()) err = await p.onAddFile(x.playlistFileName || "playlist.m3u", x.playlistContent, as, x.name.trim() || (x.playlistFileName ? undefined : freeName(t("plMine"), p.store.list)));
    else if (x.type === "m3u") err = p.onAdd(x.server, x.name.trim() || undefined, as);
    else {
      const link = x.type === "xtream" ? xtreamUrl(x.server, x.user, x.pass) : stalkerSource(x.portalUrl, x.mac);
      err = link ? p.onAdd(link, x.name.trim() || undefined) : t(x.type === "xtream" ? "xtBad" : "stkMacBad");
    }
    setRemoteError(err);
    if (!err) setRemote(false);
  };

  // Added and read: what is in it is asked at once (#5222), unless the form already said; auto is the first answer.
  const [fresh, setFresh] = useState<string | null>(null);
  const [asking, setAsking] = useState<string | null>(null);
  const newOne = p.store.list.find((x) => x.id === fresh);
  useEffect(() => {
    if (!newOne) return;
    if (p.status.kind === "error" || newOne.kind || !fromEntries(newOne.url)) { setFresh(null); return; }
    if (p.status.kind !== "idle" || p.store.activeId !== newOne.id || p.channelCount === 0) return;
    // Films alone, or all but: a library, whichever button it came by.
    if (p.filmShare >= 0.9) { setFresh(null); p.onEdit(newOne.id, newOne.name, newOne.url, "movies"); return; }
    const id = setTimeout(() => { setFresh(null); setAsking(newOne.id); }, 400);
    return () => clearTimeout(id);
  }, [newOne, p.status.kind, p.store.activeId, p.channelCount]);
  const asked = p.store.list.find((x) => x.id === asking) ?? null;

  // A playlist was added: the focus goes to it. One was deleted: to the one in use, or to "Add" when none is left.
  const count = useRef(p.store.list.length);
  useEffect(() => {
    const before = count.current;
    count.current = p.store.list.length;
    if (before === p.store.list.length) return;
    if (p.store.list.length > before) setFresh(p.store.list[p.store.list.length - 1]?.id ?? null);
    const id = p.store.activeId ?? p.store.list[0]?.id;
    back(id ? `pl-${id}` : "pl-add-open");
  }, [p.store.list.length]);

  // A playlist of films is not one to show the channels of: its films are in their sections.
  const { live } = splitLists(p.store.list), films = p.store.list.filter((x) => isLibrary(x));
  const lineOf = (id: string, url: string): { text: string; error?: boolean } => {
    const where = sourceOf(url);
    if (p.store.activeId !== id) return { text: where };
    if (p.status.kind === "loading") return { text: t("playlistLoading") };
    if (p.status.kind === "error") return { text: p.status.message, error: true };
    return { text: t("sa_settings_sources_default") };
  };
  const active = p.store.list.find((x) => x.id === p.store.activeId) ?? null;
  const acting = p.store.list.find((x) => x.id === actions) ?? null;
  return (
    <div class="pl-panel">
      {p.store.list.length === 0 ? <SNote title={t("sa_settings_sources_empty")} /> : null}
      {live.length > 1 ? (
        <SRow id="pl-show" icon="LIST" title={t("sa_settings_show_playlist")} line={active?.name ?? ""} marked={choosing} onOk={() => setChoosing(true)} />
      ) : null}
      {p.store.list.filter((x) => !isLibrary(x)).map((pl) => {
        const st = lineOf(pl.id, pl.url);
        return (
          <SRow key={pl.id} id={`pl-${pl.id}`} icon="PLAYLIST" title={pl.name} line={st.text} className={st.error ? "pl-bad" : undefined}
            onOk={() => setActions(pl.id)} />
        );
      })}
      {p.store.list.length > 0 ? (
        <RefreshRows id="pl-refresh" value={p.every} choices={PL_EVERY} busy={p.status.kind === "loading"} onPick={p.onEvery} onNow={p.onRefresh} />
      ) : null}
      <SRow id="pl-add-open" icon="ADD" title={t("emptyAdd")} onOk={() => { setLibrary(false); setAdding("choose"); }} />
      <SHeading text={KINO.libraries as string} />
      {OURS.map((x) => <SRow key={x} id={`pl-kino-${x}`} icon="MOVIES" title={KINO[`from-${x}`] as string} end={<Toggle on={off.indexOf(x) < 0} />} onOk={() => setKinoOff(x, off.indexOf(x) < 0)} />)}
      {films.map((x) => <SRow key={x.id} id={`pl-${x.id}`} icon="MOVIES" title={x.name} line={lineOf(x.id, x.url).text} end={<Toggle on={off.indexOf(x.id) < 0} />} onOk={() => setActions(x.id)} />)}
      <SRow id="pl-add-library" icon="ADD" title={KINO.add as string} line={KINO.addHint} onOk={() => { setLibrary(true); setAdding("choose"); }} />
      {choosing ? (
        <EditorLayer title={t("sa_settings_show_playlist")}>
          <ChoiceList value={p.store.activeId} options={live.map((x) => ({ value: x.id as string | null, label: x.name }))}
            onPick={(id) => { if (id) p.onSelect(id); setChoosing(false); back("pl-show"); }} onClose={() => { setChoosing(false); back("pl-show"); }} />
        </EditorLayer>
      ) : null}
      {acting ? (
        <ActionsPopup title={acting.name} onClose={() => setActions(null)} actions={[
          ...(isLibrary(acting) ? [{ icon: "MOVIES", text: KINO[off.indexOf(acting.id) < 0 ? "off" : "on"] as string, run: () => setKinoOff(acting.id, off.indexOf(acting.id) < 0) }] : []),
          ...(p.store.activeId !== acting.id && live.some((x) => x.id === acting.id) ? [{ icon: "PLAYLIST", text: t("sa_settings_show_playlist"), run: () => p.onSelect(acting.id) }] : []),
          { icon: "PENCIL", text: t("sa_settings_sources_edit"), run: () => setEditing(acting.id) },
          { icon: "TRASH", text: t("sa_settings_sources_delete"), danger: true, run: () => p.onAskDelete(acting.id) },
        ]} />
      ) : null}
      {asked ? (
        <ActionsPopup title={`${asked.name}: ${t("channelsCount", { n: p.channelCount })}. ${t("plHas")}`} onClose={() => { setAsking(null); back(`pl-${asked.id}`); }}
          actions={PLAYLIST_KINDS.map((k) => ({ icon: k === "live" ? "LIVE_TV" : k === "movies" ? "MOVIES" : "PLAYLIST", text: kindWords(k),
            run: () => { if (k !== kindOf(asked.kind)) p.onEdit(asked.id, asked.name, asked.url, k); } }))} />
      ) : null}
      {editing !== null && p.store.list.some((x) => x.id === editing) ? (
        <EditPlaylist entry={p.store.list.find((x) => x.id === editing)!} onSave={(name, url, kind) => p.onEdit(editing, name, url, kind)}
          onClose={() => { const id = editing; setEditing(null); back(`pl-${id}`); }} />
      ) : null}
      <Presence show={adding !== null}>
        {(out) => (
          <AddSource closing={out} busy={p.status.kind === "loading"} chooser={adding === "choose"} library={library}
            onPhone={() => { setAdding(null); setRemoteError(null); setRemote(true); }} onChooser={() => setAdding("type")}
            onClose={() => { if (adding === "type") { setAdding("choose"); return; } setAdding(null); setTimeout(() => back(library ? "pl-add-library" : "pl-add-open"), 0); }}
            onDone={() => setAdding(null)}
            onAdd={p.onAdd} onAddFile={p.onAddFile} names={p.store.list} />
        )}
      </Presence>
      {remote ? (
        <LinkDialog mode="add" title={t("fromPhone")} hints={[t("fromPhoneHint")]} onClose={() => setRemote(false)} onManual={() => { setRemote(false); setAdding("type"); }}
          onEvent={(e) => { if (e.kind === "payload") void take(e.payload); }}>
          {remoteError ? <div class="status error" style={{ textAlign: "center" }}>{remoteError}</div> : null}
        </LinkDialog>
      ) : null}
    </div>
  );
}
