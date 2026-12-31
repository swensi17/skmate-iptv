import { runGate } from "@skmate/ui";
import { useEffect, useRef, useState } from "preact/hooks";
import { PEEK_REST_MS, PEEK_ROWS } from "./settingsColumns";
import { SHeading, SIcon, SNote } from "./SettingsKit";

/** A row as the peek names it; without an [icon] it is a heading over the rows after it. */
export interface PeekRow { icon?: string; title: string }
export interface Peek { title?: string; rows: PeekRow[]; note?: { title: string; body?: string } }

/**
 * What a section holds, by name, while the cursor is on its line (Android SettingsPeek.kt). Names and marks only: no
 * values, no switches, and nothing the focus can land on. It keeps the line to itself, so passing the list draws
 * neither the sheet nor its rows again; [first] is there at once (the way back from a page), the others after a rest.
 */
export function SettingsPeek(p: { first: string | null; tell: { current: (id: string) => void }; of: (id: string) => Peek | null; onOpen: (id: string) => void }) {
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
  const it = id === null ? null : p.of(id);
  if (!it || id === null) return null;
  return (
    <div class="set-peek" aria-hidden="true" onClick={() => p.onOpen(id)}>
      {it.title ? <div class="st-sheet-head"><div class="st-sheet-title">{it.title}</div></div> : null}
      <div class="set-peek-rows">
        {it.note ? <SNote title={it.note.title} body={it.note.body} /> : null}
        {it.rows.slice(0, PEEK_ROWS).map((r, i) => (r.icon ? (
          <div class="st-setting set-row" key={i}>
            <span class="st-setting-icon"><SIcon name={r.icon} size={38} /></span>
            <span class="st-setting-body"><span class="st-setting-title">{r.title}</span></span>
          </div>
        ) : <SHeading key={i} text={r.title} first={i === 0} />))}
      </div>
    </div>
  );
}
