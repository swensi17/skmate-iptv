import { runGate, useLayout } from "@skmate/ui";
import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { PEEK_REST_MS, PEEK_ROWS } from "./settingsColumns";
import { RowFace, SHeading, SNote, type RowProps } from "./SettingsKit";

/** A row as its page shows it, its value or switch too; without an [icon] a heading over the rows after it. [row]: the one a press goes to. */
export interface PeekRow extends Partial<Pick<RowProps, "icon" | "line" | "end" | "pinned" | "disabled">> { title: string; row?: string }
export interface Peek { title?: string; rows: PeekRow[]; note?: { title: string; body?: string } }

/**
 * What a section holds and how it is set, while the cursor is on its line (Android SettingsPeek.kt): the rows of its page,
 * with nothing the focus can land on. A mouse or a finger scrolls it, and pressing a row opens the page and does what the row does. It keeps the line to itself, so passing the list draws
 * neither the sheet nor its rows again; [first] is there at once (the way back from a page), the others after a rest.
 */
export function SettingsPeek(p: { first: string | null; tell: { current: (id: string) => void }; of: (id: string) => Peek | null; onOpen: (id: string, row?: string) => void }) {
  const { input } = useLayout();
  const [id, setId] = useState(p.first);
  const shown = useRef(id);
  shown.current = id;
  const stop = useRef<() => void>(() => undefined);
  p.tell.current = (next) => {
    stop.current();
    if (next === shown.current) return;
    let off: (() => void) | undefined;
    // Not under a held ▲ ▼: the pause before a remote's first repeat is as long as this rest.
    const timer = setTimeout(() => { off = runGate.wait(() => setId(next)); }, PEEK_REST_MS);
    stop.current = () => { clearTimeout(timer); off?.(); };
  };
  useEffect(() => () => { stop.current(); p.tell.current = () => undefined; }, []);
  // A mouse and a finger leave no plate on the line whose rows these are: it is marked, without the list being drawn again.
  useLayoutEffect(() => {
    const line = id === null ? null : document.querySelector(`.set-sections [data-focus="sheet-${id}"]`);
    line?.setAttribute("data-shown", "");
    return () => line?.removeAttribute("data-shown");
  }, [id]);
  const it = id === null ? null : p.of(id);
  if (!it || id === null) return null;
  return (
    <div class="set-peek" aria-hidden="true" onClick={() => p.onOpen(id)}>
      {it.title ? <div class="st-sheet-head"><div class="st-sheet-title">{it.title}</div></div> : null}
      <div class="set-peek-rows">
        {it.note ? <SNote title={it.note.title} body={it.note.body} /> : null}
        {(input === "key" ? it.rows.slice(0, PEEK_ROWS) : it.rows).map((r, i) => (r.icon ? (
          <div class={`st-setting set-row${r.disabled ? " off" : ""}`} key={i} onClick={r.row ? (e) => { e.stopPropagation(); p.onOpen(id, r.row); } : undefined}>
            <RowFace icon={r.icon} title={r.title} line={r.line} end={r.end} pinned={r.pinned} />
          </div>
        ) : <SHeading key={i} text={r.title} first={i === 0} />))}
      </div>
    </div>
  );
}
