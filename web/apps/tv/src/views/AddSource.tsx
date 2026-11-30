import { Fragment } from "preact";
import type { ComponentChildren } from "preact";
import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, Icon, isBack, isCompact, Popup, Presence, useOwnBack, type IconName } from "@skmate/ui";
import { t, type Key } from "../i18n";
import { detectPlatform } from "../platform";
import { desktop } from "../state/desktop";
import { canonicalMac, normalizeUrl, stalkerSource, xtreamUrl } from "../state/playlists";
import { SIcon, OverSheet } from "./SettingsKit";
import { TextEntry } from "./TextEntry";

/*
 * Add a source in two steps. First the kind, a menu of big rows (M3U playlist, Xtream, Stalker where it works). Then
 * its form: the kind chosen (OK goes back to the menu, as Back does), a name of the viewer's own (may stay empty) and
 * only what the source cannot work without, one row per value (the pencil, the name, the text or its dim example; OK opens the entry, ▶ jumps to the button), a wrong portal
 * address or MAC said right under its row, anything else under the rows, and the one button, "Start import", dim and
 * out of the focus path until the form can be sent. In Settings it is a window in the middle of the screen
 * (StageFormPage with LocalFormWindow), in the wizard a page.
 */

export type Kind = "m3u" | "xtream" | "stalker";

/** The large mark of the source page by kind (AddSourceScreen.kt): a playlist, an account, a set-top box portal. */
export const KIND_MARK: Record<Kind, IconName> = { m3u: "playlist", xtream: "person", stalker: "live_tv" };
type FieldId = "url" | "server" | "user" | "pass" | "portal" | "mac";

const RIGHT = (e: KeyboardEvent) => e.key === "ArrowRight" || e.keyCode === 39;

/** What each field asks for: its name, the example shown while it is empty, the text of its entry panel, whether it is a secret. */
const FIELDS: Record<FieldId, { title: Key; example: Key | null; secret?: boolean; mode?: "url" }> = {
  url: { title: "sa_setup_playlist_url_local_file", example: "sa_setup_playlist_example", mode: "url" },
  server: { title: "sa_setup_server_url", example: "sa_setup_server_example", mode: "url" },
  user: { title: "sa_setup_username", example: null },
  pass: { title: "sa_setup_password", example: null, secret: true },
  portal: { title: "sa_setup_portal_url", example: "sa_setup_portal_example", mode: "url" },
  mac: { title: "sa_setup_mac_address", example: "sa_setup_mac_example" },
};
const FIELDS_OF: Record<Kind, FieldId[]> = { m3u: ["url"], xtream: ["server", "user", "pass"], stalker: ["portal", "mac"] };
const KIND_LABEL: Record<Kind, Key> = { m3u: "sa_setup_m3u", xtream: "sa_setup_xtream", stalker: "sa_setup_stalker_mac" };
const KIND_HINT: Record<Kind, Key> = { m3u: "plKindHintM3u", xtream: "plKindHintXtream", stalker: "plKindHintStalker" };
const KIND_ICON: Record<Kind, string> = { m3u: "PLAYLIST", xtream: "PERSON", stalker: "NETWORK" };

/** A whole "M3U" link of an Xtream account (get.php?username=…&password=…) is the account itself: split it (XtreamM3uLink). */
function splitXtream(typed: string): { server: string; user: string; pass: string } | null {
  try {
    const u = new URL(typed.trim());
    if (!/\/get\.php$/i.test(u.pathname)) return null;
    const user = u.searchParams.get("username");
    const pass = u.searchParams.get("password");
    return user && pass ? { server: `${u.protocol}//${u.host}`, user, pass } : null;
  } catch {
    return null;
  }
}

/** One row of the form (StageSettingRow / StageFieldRow, side = false), on the wizard's row metrics. */
export function FormRow(p: { id: string; icon: string; title: string; line?: string; end?: ComponentChildren; onClick: () => void; onKey?: (e: KeyboardEvent) => void }) {
  return (
    <button class="st-focusable sw-row src-row" data-focus={p.id} onClick={p.onClick} onKeyDown={p.onKey as never}>
      <span class="sw-row-icon"><SIcon name={p.icon} size={36} /></span>
      <span class="sw-row-body">
        <span class="sw-row-title">{p.title}</span>
        {p.line ? <span class="sw-row-line">{p.line}</span> : null}
      </span>
      {p.end ? <span class="sw-row-end">{p.end}</span> : null}
    </button>
  );
}

function Field(p: { id: string; label: string; value: string; example: string; secret?: boolean; open: boolean; shown: boolean; onOpen: () => void; onKey: (e: KeyboardEvent) => void }) {
  const text = p.secret && !p.shown ? "•".repeat(Math.min(p.value.length, 24)) : p.value;
  return (
    <button class={`st-focusable sw-row sw-field src-row${p.open ? " st-lit" : ""}`} data-focus={p.id} onClick={p.onOpen} onKeyDown={p.onKey as never}>
      <span class="sw-field-icon"><SIcon name="PENCIL" size={32} /></span>
      <span class="sw-row-body">
        <span class="sw-row-title">{p.label}</span>
        <span class={p.value ? "sw-field-value" : "sw-field-ph"}>{p.value ? text : p.example}</span>
      </span>
    </button>
  );
}

/** What is wrong with the row above, on its text's line: an alert mark and the reason (AddSourceScreen.kt fieldError). */
function FieldError({ text }: { text: string }) {
  return <div class="src-field-error"><SIcon name="INFO" size={22} /><span>{text}</span></div>;
}

export function AddSourceForm(p: {
  idPrefix: string;
  /** A playlist is loading: adding another now would only restart it. */
  busy?: boolean;
  /** Gets the link and the typed name ("" none), and says what was wrong, if anything. */
  onSubmit: (link: string, name?: string) => string | null;
  /** A playlist from a file of this device (a browser has a file dialog; the TVs' own browsers have none). */
  onFile?: (name: string, text: string) => Promise<string | null>;
  /** The kind chosen now (the page beside the form shows its mark). */
  onKind?: (kind: Kind) => void;
}) {
  const id = (s: string) => `${p.idPrefix}-${s}`;
  const canPickFile = !!p.onFile && detectPlatform() === "browser";
  const picker = useRef<HTMLInputElement>(null);
  // A portal wants a MAG box's headers, which only the Windows app can send (desktop/stalker.cjs).
  const kinds: Kind[] = ["m3u", "xtream", ...(desktop() ? ["stalker" as const] : [])];
  const [kind, setKind] = useState<Kind>("m3u");
  useEffect(() => { p.onKind?.(kind); }, [kind]);
  /** The first step: which kind of source. */
  const [choosing, setChoosing] = useState(true);
  const [name, setName] = useState("");
  const [naming, setNaming] = useState(false);
  const [v, setV] = useState<Record<FieldId, string>>({ url: "", server: "", user: "", pass: "", portal: "", mac: "" });
  const [editing, setEditing] = useState<FieldId | null>(null);
  const [shown, setShown] = useState(false);
  const [sent, setSent] = useState<string | null>(null);

  useEffect(() => { const h = setTimeout(() => focusFirst(document, choosing ? id(`kind-${kind}`) : id(`f-${FIELDS_OF[kind][0]}`)), 30); return () => clearTimeout(h); }, [choosing]);

  // Back on the form returns to the kinds (before the window's own Back, which would close it); an open entry keeps its own.
  const inForm = !choosing && editing === null && !naming;
  useEffect(() => {
    if (!inForm) return;
    const onKey = (e: KeyboardEvent) => {
      if (!isBack(e) || (document.activeElement instanceof HTMLInputElement && e.key === "Backspace")) return;
      e.preventDefault(); e.stopImmediatePropagation();
      setChoosing(true); setSent(null);
    };
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, [inForm]);

  // What is wrong with what was typed; nothing for an empty field (AddSourceScreen.kt `errors`).
  const hasScheme = (s: string) => s.includes("://");
  const errorScheme = t("sa_setup_error_address_scheme");
  const portalBad = kind === "stalker" && v.portal.trim() !== "" && !normalizeUrl(v.portal);
  const macBad = kind === "stalker" && v.mac.trim() !== "" && !canonicalMac(v.mac);
  const schemeBad = (kind === "xtream" && v.server.trim() !== "" && !hasScheme(v.server.trim()))
    || (kind === "m3u" && v.url.trim() !== "" && !hasScheme(v.url.trim()));
  const footerErrors = [...(schemeBad ? [errorScheme] : []), ...(sent ? [sent] : [])];

  const filled = kind === "m3u" ? v.url.trim() !== ""
    : kind === "xtream" ? v.server.trim() !== "" && v.user.trim() !== "" && v.pass.trim() !== ""
      : !!normalizeUrl(v.portal) && !!canonicalMac(v.mac);
  const canStart = filled && !schemeBad && !portalBad && !macBad && !p.busy;

  const submit = () => {
    if (!canStart) return;
    const link = kind === "m3u" ? normalizeUrl(v.url) : kind === "xtream" ? xtreamUrl(v.server, v.user, v.pass) : stalkerSource(v.portal, v.mac);
    if (!link) { setSent(t(kind === "m3u" ? "playlistBadUrl" : kind === "xtream" ? "xtBad" : "sa_setup_error_portal_address")); return; }
    const err = p.onSubmit(link, name.trim() || undefined);
    setSent(err);
    if (!err) setV((x) => ({ ...x, url: "", pass: "" }));
  };

  const typed = (field: FieldId, value: string) => {
    const split = field === "server" ? splitXtream(value) : null;
    setV((x) => (split ? { ...x, server: split.server, user: split.user, pass: split.pass } : { ...x, [field]: value }));
    setSent(null);
    setEditing(null);
    setTimeout(() => focusFirst(document, id(`f-${field}`)), 0);
  };
  const cancel = () => {
    const f = editing;
    setEditing(null);
    setTimeout(() => focusFirst(document, id(`f-${f}`)), 0);
  };
  const toGo = (e: KeyboardEvent, secret?: boolean) => {
    if (!RIGHT(e)) return;
    if (secret) { e.preventDefault(); e.stopPropagation(); setShown((s) => !s); return; } // a secret's ▶ shows or hides it
    if (canStart) { e.preventDefault(); e.stopPropagation(); focusFirst(document, id("go")); }
  };

  const pickFile = (input: HTMLInputElement) => {
    const file = input.files?.[0];
    input.value = ""; // the same file chosen again is read again
    if (!file || !p.onFile) return;
    const reader = new FileReader();
    reader.onload = () => { void p.onFile?.(file.name, String(reader.result ?? "")).then(setSent); };
    reader.onerror = () => setSent(t("srcFileBad"));
    reader.readAsText(file);
  };

  const errorOf = (f: FieldId): string | null => (f === "portal" && portalBad ? t("sa_setup_error_portal_address") : f === "mac" && macBad ? t("sa_setup_mac_invalid") : null);

  const chevron = <span class="sw-chevron"><Icon name="chevron" size={20} /></span>;
  if (choosing) {
    return (
      <div class="src-form src-kinds">
        {kinds.map((k) => (
          <FormRow key={k} id={id(`kind-${k}`)} icon={KIND_ICON[k]} title={t(KIND_LABEL[k])} line={t(KIND_HINT[k])} end={chevron}
            onClick={() => { setKind(k); setSent(null); setChoosing(false); }} />
        ))}
      </div>
    );
  }
  return (
    <div class="src-form">
      <FormRow id={id("type")} icon={KIND_ICON[kind]} title={t("sa_settings_source_type")} line={t(KIND_LABEL[kind])} end={chevron}
        onClick={() => { setChoosing(true); setSent(null); }} />
      <Field id={id("name")} label={t("playlistName")} value={name} example="" open={naming} shown onOpen={() => setNaming(true)} onKey={(e) => toGo(e)} />
      {FIELDS_OF[kind].map((f) => (
        <Fragment key={`${kind}-${f}`}>
          <Field id={id(`f-${f}`)} label={t(FIELDS[f].title)} value={v[f]} example={FIELDS[f].example ? t(FIELDS[f].example!) : ""} secret={FIELDS[f].secret}
            open={editing === f} shown={shown} onOpen={() => setEditing(f)} onKey={(e) => toGo(e, FIELDS[f].secret)} />
          {errorOf(f) ? <FieldError text={errorOf(f)!} /> : null}
        </Fragment>
      ))}
      {kind === "m3u" && canPickFile ? (
        <>
          <FormRow id={id("file")} icon="DOWNLOADS" title={t("plFilePick")} line={t("plKindHintFile")} onClick={() => picker.current?.click()} onKey={(e) => toGo(e)} />
          <input ref={picker} type="file" accept=".m3u,.m3u8,.txt,audio/x-mpegurl,application/vnd.apple.mpegurl" style={{ display: "none" }}
            onChange={(e) => pickFile(e.currentTarget as HTMLInputElement)} />
        </>
      ) : null}
      <div class="src-foot">
        {footerErrors.map((e) => <div key={e} class="src-error"><SIcon name="INFO" size={24} /><span>{e}</span></div>)}
        <button class={`src-go${canStart ? "" : " off"}`} data-focus={canStart ? id("go") : undefined} tabIndex={canStart ? 0 : -1}
          aria-disabled={!canStart || undefined} aria-busy={p.busy} onClick={submit}>
          <SIcon name="DOWNLOADS" size={26} />
          <span>{p.busy ? t("playlistLoading") : t("sa_setup_start_import")}</span>
        </button>
      </div>
      <Presence show={naming}>
        {(out) => (
          <TextEntry title={t("playlistName")} hint="" label={t("playlistName")} value={name} closing={out}
            onDone={(x) => { setName(x.slice(0, 60)); setNaming(false); setTimeout(() => focusFirst(document, id("name")), 0); }}
            onCancel={() => { setNaming(false); setTimeout(() => focusFirst(document, id("name")), 0); }} />
        )}
      </Presence>
      <Presence show={editing !== null}>
        {(out) => editing ? (
          <TextEntry title={t(FIELDS[editing].title)} hint={isCompact() ? "" : t("sa_settings_form_field_help")} label={t(FIELDS[editing].title)} value={v[editing]} closing={out}
            type={FIELDS[editing].secret ? "password" : "text"} inputMode={FIELDS[editing].mode} onDone={(x) => typed(editing, x)} onCancel={cancel} />
        ) : null}
      </Presence>
    </div>
  );
}

/**
 * The source form (StageFormPage, 2.7.9). On a TV a page of its own, as TV boxes lay out a setup step: on the left, on
 * the sheet's fill, a large mark of the source's kind, the path, the title and a line saying what it is for; on the
 * right the fields, in the middle of their side. On a phone the window it was before, under the path. Back closes it.
 */
export function SourceWindow(p: {
  closing: boolean;
  parents: string[];
  title: string;
  /** The page's mark (a TV); the form's kind decides it. */
  icon?: IconName;
  /** One or two lines under the title (a TV). */
  description?: string;
  onClose: () => void;
  children: ComponentChildren;
}) {
  const root = useRef<HTMLDivElement>(null);
  useOwnBack(root, p.onClose);
  return (
    <OverSheet app>
      <div ref={root}>
        <Popup className="src-window" label={p.title} onClose={p.onClose} closing={p.closing} returnFocus>
          <div class="src-side">
            <Icon name={p.icon ?? "playlist"} size={120} />
            {p.parents.length > 0 ? <div class="src-side-path">{p.parents.join(" › ")}</div> : null}
            <div class={`src-side-title${p.parents.length > 0 ? "" : " first"}`}>{p.title}</div>
            {p.description ? <div class="src-side-text">{p.description}</div> : null}
          </div>
          <div class="src-main">
            <div class="src-path">
              {p.parents.map((x) => <Fragment key={x}><span class="src-path-parent">{x}</span><span class="src-path-sep">›</span></Fragment>)}
              <span class="src-path-title">{p.title}</span>
            </div>
            <div class="src-body">{p.children}</div>
          </div>
        </Popup>
      </div>
    </OverSheet>
  );
}
