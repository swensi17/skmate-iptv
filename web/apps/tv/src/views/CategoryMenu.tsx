import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, Menu, MenuItem, Option, Popup, PopupButton } from "@skmate/ui";
import { SIcon } from "./SettingsKit";
import { t } from "../i18n";
import { restorePlan, type CategoryState } from "../state/categories";

/*
 * The long-press menu of a provider category on Home (Android shell/components/CategoryContextMenu.kt, LiveScreen.kt
 * categoryMoveState): Move (the order of the categories, MoveOrderOverlay), Hide, "Restore to playlist default" (asks
 * what it will change first), Cancel. Built-in entries (Favourites, All ...) have no menu, as on Android.
 */

/** The menu card; the keys are the page's own (Up/Down walk, OK presses, Back is the owner's). */
export function CategoryMenu(p: {
  name: string; closing: boolean; onMove: () => void; onHide: () => void; onRestore: () => void; onClose: () => void;
}) {
  return (
    <Menu title={p.name} width={520} onClose={p.onClose} closing={p.closing} className="home-menu">
      <MenuItem id="cat-move" lead={<SIcon name="MOVE" size={28} />} text={t("kp_move")} onClick={p.onMove} />
      <MenuItem id="cat-hide" lead={<SIcon name="EYE_OFF" size={28} />} text={t("kp_hide")} onClick={p.onHide} />
      <MenuItem id="cat-restore" lead={<SIcon name="REFRESH" size={28} />} text={t("kp_restore_playlist")} onClick={p.onRestore} />
      <MenuItem id="cat-cancel" lead={<SIcon name="CLOSE" size={28} />} text={t("sa_common_cancel")} onClick={p.onClose} />
      <FocusOn id="cat-move" />
    </Menu>
  );
}

/** What restoring will change (RestoreConfirmPopup): the lines, then Restore (only when there is something) and Cancel. */
export function RestoreConfirm(p: { name: string; state: CategoryState; closing: boolean; onRestore: () => void; onClose: () => void }) {
  const plan = restorePlan(p.state);
  const nothing = plan.hidden === 0 && !plan.order;
  return (
    <Menu title={p.name} width={520} onClose={p.onClose} closing={p.closing} className="home-menu">
      <div class="st-menu-note">{t(nothing ? "kp_restore_nothing" : "kp_restore_question")}</div>
      {plan.hidden > 0 ? <div class="st-menu-bullet">{t(plan.hidden === 1 ? "kp_restore_hidden_one" : "kp_restore_hidden", { n: plan.hidden })}</div> : null}
      {plan.order ? <div class="st-menu-bullet">{t("kp_restore_order")}</div> : null}
      {nothing ? null : <MenuItem id="rc-restore" lead={<SIcon name="REFRESH" size={28} />} text={t("kp_restore_playlist")} onClick={p.onRestore} />}
      <MenuItem id="rc-cancel" lead={<SIcon name="CLOSE" size={28} />} text={t("sa_common_cancel")} onClick={p.onClose} />
      <FocusOn id={nothing ? "rc-cancel" : "rc-restore"} />
    </Menu>
  );
}

/** Above this many rows only those around the cursor are drawn: a group of thousands must not freeze a TV. */
const MOVE_WINDOW_FROM = 150;
const MOVE_WINDOW = 61;

/**
 * Reordering (MoveOrderOverlay.kt): the row carried starts as the long-pressed one; Up / Down carry it (OK puts it down
 * or picks it up again; a row that is not carried is only walked to), Save and Back keep the order, Cancel drops it. "To the top" / "To the bottom" send the row last carried there at once.
 * [names] are the rows' keys, [labels] what they read (the names themselves by default).
 */
export function MoveOrder(p: { title: string; names: readonly string[]; labels?: ReadonlyMap<string, string>; start: number; closing: boolean; onSave: (order: string[]) => void; onCancel: () => void }) {
  const [list, setList] = useState<string[]>(() => p.names.slice());
  const [picked, setPicked] = useState<number | null>(p.start);
  const root = useRef<HTMLDivElement>(null);
  const at = useRef(p.start);
  const [center, setCenter] = useState(p.start);
  const from = list.length > MOVE_WINDOW_FROM ? Math.max(0, Math.min(center - (MOVE_WINDOW >> 1), list.length - MOVE_WINDOW)) : 0;
  const rows = list.length > MOVE_WINDOW_FROM ? list.slice(from, from + MOVE_WINDOW) : list;
  const focusRow = (i: number) => { at.current = i; setCenter(i); setTimeout(() => root.current?.querySelector<HTMLElement>(`[data-focus="mv-${i}"]`)?.focus(), 0); };
  useEffect(() => { focusRow(p.start); }, []);
  const go = (to: number) => {
    const clamped = Math.max(0, Math.min(list.length - 1, to));
    if (picked !== null && picked !== clamped) {
      const next = list.slice();
      next.splice(clamped, 0, next.splice(picked, 1)[0] as string);
      setList(next); setPicked(clamped);
    }
    focusRow(clamped);
  };
  const jump = (to: number) => {
    const here = at.current;
    const next = list.slice();
    next.splice(to, 0, next.splice(here, 1)[0] as string);
    setList(next); setPicked(to);
    focusRow(to);
  };
  /** "Save" stands under the list, outside its box. */
  const toSave = () => focusFirst(root.current?.closest(".st-popup") ?? document, "mv-save");
  // A finger has no Up and Down: a tap takes a row, the next tap says where it goes.
  const touch = document.documentElement.getAttribute("data-input") === "touch";
  const tap = (i: number) => {
    at.current = i;
    if (touch && picked !== null && picked !== i) {
      const next = list.slice();
      next.splice(i, 0, next.splice(picked, 1)[0] as string);
      setList(next); setPicked(null);
      return;
    }
    setPicked(picked === i ? null : i);
  };
  // Among the buttons ◀ ▶ go to the next one and ▲ back to the row: the rows above are wider and would take the focus.
  const onButtonKey = (e: KeyboardEvent) => {
    const side = e.key === "ArrowLeft" || e.keyCode === 37 ? -1 : e.key === "ArrowRight" || e.keyCode === 39 ? 1 : 0;
    const up = e.key === "ArrowUp" || e.keyCode === 38;
    if (side === 0 && !up) return;
    e.preventDefault(); e.stopPropagation();
    if (up) { focusRow(at.current); return; }
    const ids = ["mv-top", "mv-bottom", "mv-cancel", "mv-save"];
    const here = ids.indexOf((document.activeElement as HTMLElement | null)?.dataset.focus ?? "");
    const next = ids[Math.max(0, Math.min(ids.length - 1, here + side))] as string;
    focusFirst(root.current?.closest(".st-popup") ?? document, next);
  };
  // Up / Down carry the row only from the list; from the buttons they move the focus as usual (the dpad's own search).
  const onKeyDown = (e: KeyboardEvent) => {
    const inList = !!(document.activeElement as HTMLElement | null)?.dataset.focus?.startsWith("mv-");
    if (!inList) return;
    // ◀ ▶: straight to "Save" — it must not take walking to the end of a long list.
    if (e.key === "ArrowLeft" || e.keyCode === 37 || e.key === "ArrowRight" || e.keyCode === 39) { e.preventDefault(); e.stopPropagation(); setPicked(null); toSave(); return; }
    const dir = e.key === "ArrowUp" || e.keyCode === 38 ? -1 : e.key === "ArrowDown" || e.keyCode === 40 ? 1 : 0;
    if (dir === 0) return;
    e.preventDefault(); e.stopPropagation();
    const here = Number((document.activeElement as HTMLElement).dataset.focus?.slice(3));
    if (dir > 0 && here === list.length - 1) { toSave(); return; }
    go((picked ?? here) + dir);
  };
  return (
    <Popup title={p.title} body={t(touch ? "moveTouch" : "kp_move_instructions")} width={980} onClose={p.onCancel} closing={p.closing} className="home-move"
      buttons={<><PopupButton id="mv-top" onKeyDown={onButtonKey} primary={false} text={t("moveTop")} onClick={() => jump(0)} /><PopupButton id="mv-bottom" onKeyDown={onButtonKey} primary={false} text={t("moveBottom")} onClick={() => jump(list.length - 1)} /><PopupButton id="mv-cancel" onKeyDown={onButtonKey} primary={false} text={t("sa_common_cancel")} onClick={p.onCancel} /><PopupButton id="mv-save" onKeyDown={onButtonKey} text={t("sa_common_save")} onClick={() => p.onSave(list)} /></>}>
      <div class="home-move-list" ref={root} onKeyDown={onKeyDown as unknown as (e: Event) => void}>
        {rows.map((name, k) => {
          const i = from + k;
          return (
            <Option key={name} id={`mv-${i}`} title={p.labels?.get(name) ?? name} chosen={picked === i}
              lead={<SIcon name="MOVE" size={24} />} onClick={() => tap(i)} />
          );
        })}
      </div>
    </Popup>
  );
}

function FocusOn({ id }: { id: string }) {
  const ref = useRef<HTMLSpanElement>(null);
  useEffect(() => { const box = ref.current?.closest(".st-menu"); if (box) focusFirst(box, id); }, []);
  return <span ref={ref} hidden />;
}
