import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, isBack, Option, Popup, PopupButton, useOwnBack, VirtualList } from "@skmate/ui";
import { t } from "../i18n";
import { arrange, EXTENSIONS, isPacked, maxBytes, sizeText, type FileKind, type FsEntry, type FsProvider } from "../platform/files";
import { OverSheet, SIcon } from "./SettingsKit";
import { Spinner } from "./Spinner";
import "./explorer.css";

/*
 * The file explorer: where a TV lets the app list folders (Tizen) this is the "choose a file" dialog, a popup in the look
 * of the settings. First the places (Downloads, Documents, every USB drive), then folders and the files the kind wants,
 * folders first, a file's size under its name. OK on a folder opens it, on a file reads it; the first row of a folder and
 * Back both go one level up, and Back at the places closes it. A file that cannot be used says why and the list stays.
 */

const ROW_H = 96;
const ROWS = 5;

interface Level { title: string; path: string }
type Row = FsEntry & { up?: boolean };

function placeName(e: FsEntry): string {
  return e.root === "downloads" ? t("fxDownloads") : e.root === "documents" ? t("fxDocuments") : e.root === "usb" ? `${t("fxUsb")} ${e.name}` : e.name;
}

export function FileExplorer(p: {
  provider: FsProvider;
  kind: FileKind;
  closing?: boolean;
  /** Gets the file's name and text; says what is wrong with it (the explorer stays open) or null (it closes). */
  onPick: (name: string, text: string) => Promise<string | null> | string | null;
  onClose: () => void;
}) {
  const exts = EXTENSIONS[p.kind];
  const [stack, setStack] = useState<Level[]>([]);
  const [entries, setEntries] = useState<FsEntry[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const left = useRef<string | null>(null);
  const root = useRef<HTMLDivElement>(null);
  const path = stack.length ? stack[stack.length - 1]!.path : "";

  useEffect(() => {
    let live = true;
    setEntries(null);
    const job = path === "" ? p.provider.roots() : p.provider.list(path);
    job.then((list) => { if (live) { setEntries(path === "" ? list : arrange(list, exts)); setError(null); } })
      .catch(() => { if (live) { setEntries([]); setError(t("fxFolderFail")); } });
    return () => { live = false; };
  }, [path]);

  const up = () => {
    if (stack.length === 0) { p.onClose(); return; }
    left.current = path;
    setStack(stack.slice(0, -1));
  };
  // Back inside a folder goes up. One listener for the window's whole life, so it stays ahead of the popup's own
  // (which closes the window); it reads the current state through a ref.
  const latest = useRef({ depth: 0, busy: false, up });
  latest.current = { depth: stack.length, busy, up };
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const now = latest.current;
      if (!isBack(e) || now.depth === 0 || now.busy) return;
      e.preventDefault(); e.stopImmediatePropagation();
      now.up();
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, []);
  useOwnBack(root, p.onClose);

  const rows: Row[] = entries === null ? [] : [...(stack.length ? [{ name: "..", path: "", dir: true, up: true } as Row] : []), ...entries];

  const open = async (r: Row) => {
    if (busy) return;
    if (r.up) { up(); return; }
    if (r.dir) { setStack([...stack, { title: placeName(r), path: r.path }]); return; }
    if ((r.size ?? 0) > maxBytes(p.kind)) { setError(t("fxTooBig")); return; }
    setBusy(true); setError(null);
    let text: string;
    try { text = await (p.kind === "picture" ? p.provider.picture(r.path) : isPacked(p.kind, r.name) ? p.provider.packed(r.path) : p.provider.read(r.path)); } catch (e) { setBusy(false); setError(t(e instanceof Error && e.message === "big" ? "fxTooBig" : "fxReadFail")); return; }
    const err = await p.onPick(r.name, text);
    setBusy(false);
    if (err) setError(err); else p.onClose();
  };

  const here = stack.map((l) => l.title).join(" › ");
  const first = left.current ? Math.max(0, rows.findIndex((r) => r.path === left.current)) : 0;
  useEffect(() => { if (entries !== null && rows.length === 0) setTimeout(() => focusFirst(document, "fx-close"), 0); }, [entries]);

  return (
    <OverSheet app>
      <div ref={root}>
        <Popup title={t(p.kind === "backup" ? "fxBackup" : p.kind === "picture" ? "fxPicture" : "fxPlaylist")} body={here || t("fxPlaces")} width={1000} className="fx" onClose={p.onClose} closing={p.closing} returnFocus
          buttons={<PopupButton id="fx-close" primary={false} text={t("sa_settings_close")} onClick={p.onClose} />}>
          <div class="fx-body" aria-busy={entries === null || busy}>
            {entries === null || busy ? (
              <div class="fx-state"><Spinner class="on" label={busy ? t("playlistLoading") : undefined} /></div>
            ) : rows.length === 0 ? (
              <div class="fx-state">{t("fxEmpty")}</div>
            ) : (
              <VirtualList key={path} items={rows} rowHeight={ROW_H} height={ROW_H * ROWS} pageSize={ROWS} autofocus initialIndex={first}
                idOf={(r, i) => `fx-${i}`}
                renderRow={(r) => (
                  <Option id={`fx-${rows.indexOf(r)}`} title={r.up ? t("fxUp") : r.root ? placeName(r) : r.name}
                    subtitle={r.up ? (stack.length > 1 ? stack[stack.length - 2]!.title : t("fxPlaces")) : r.dir ? t("fxFolder") : sizeText(r.size)}
                    lead={<SIcon name={r.up ? "BACK" : r.dir ? "FOLDER" : p.kind === "backup" ? "BACKUP" : p.kind === "picture" ? "IMAGE" : "PLAYLIST"} size={34} />}
                    onClick={() => void open(r)} />
                )} />
            )}
            {error ? <div class="fx-error"><SIcon name="INFO" size={22} /><span>{error}</span></div> : null}
          </div>
        </Popup>
      </div>
    </OverSheet>
  );
}
