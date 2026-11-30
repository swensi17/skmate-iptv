import { createPortal } from "preact/compat";
import { useEffect, useRef, useState } from "preact/hooks";
import { focusFirst, isBack } from "@skmate/ui";
import { t } from "../i18n";

/*
 * One colour window for Settings › accent colour and Settings › focus highlight (Android ColorPickerPopup): the
 * screen's ready colours and more, five in a row, "Yours" last; right, the palette and the hue bar; at the bottom the
 * colour code, Cancel and "Use this colour" in one row. Solid, as every popup: the glass setting does not reach it.
 */

/** A ready colour of the window: its value (what the screen stores), its name and the colour it shows. */
export interface ColorCell { value: string; label: string; hex: string }

/** The extra colours after a screen's own, until four full rows (Android COLOR_EXTRAS). */
const EXTRAS: Array<[string, string]> = [
  ["FF6B6B", "colorCoral"], ["FF8E53", "colorPeach"], ["FFC857", "colorHoney"], ["B8E986", "colorLime"],
  ["4ECDC4", "colorSea"], ["45B7D1", "colorSky"], ["5C7CFA", "colorCornflower"], ["9775FA", "colorLavender"],
  ["F783AC", "colorPink"], ["E599F7", "colorLilac"], ["63E6BE", "colorMint"], ["74C0FC", "colorLightBlue"],
  ["FFA8A8", "colorPowder"], ["FFD8A8", "colorCream"], ["ADB5BD", "colorGrey"],
];
const PER_ROW = 5;
const ROWS = 4;

const HEX = /^#?([0-9a-f]{6})$/i;
export const normHex = (v: string): string | null => { const m = HEX.exec(v.trim()); return m ? `#${(m[1] as string).toUpperCase()}` : null; };

/** HSV (h 0–360, s and v 0–1) to #RRGGBB and back. */
export function hsvToHex(h: number, s: number, v: number): string {
  const f = (n: number) => { const k = (n + h / 60) % 6; return v - v * s * Math.max(0, Math.min(k, 4 - k, 1)); };
  const c = (x: number) => Math.round(x * 255).toString(16).padStart(2, "0");
  return `#${c(f(5))}${c(f(3))}${c(f(1))}`.toUpperCase();
}
export function hexToHsv(hex: string): [number, number, number] {
  const n = parseInt(hex.slice(1), 16);
  const r = ((n >> 16) & 255) / 255, g = ((n >> 8) & 255) / 255, b = (n & 255) / 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b), d = max - min;
  let h = 0;
  if (d > 0) h = max === r ? ((g - b) / d) % 6 : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
  return [(h * 60 + 360) % 360, max === 0 ? 0 : d / max, max];
}

/** The cells of the grid: the screen's own, the extras until four full rows less one, and "Yours" last. */
export function gridCells(own: readonly ColorCell[], yours: string): ColorCell[] {
  const room = Math.max(0, PER_ROW * ROWS - 1 - own.length);
  const extras = EXTRAS.slice(0, room).map(([hex, key]) => ({ value: `#${hex}`, label: t(key as Parameters<typeof t>[0]), hex: `#${hex}` }));
  return [...own, ...extras, { value: "yours", label: t("colorYours"), hex: yours }];
}

const stage = (): HTMLElement => document.getElementById("app") ?? document.body;

export function ColorWindow(p: {
  title: string;
  /** The screen's ready colours, first in the grid. */
  own: readonly ColorCell[];
  /** What is chosen now: one of [own]'s values, or a #RRGGBB of the viewer's own. */
  value: string;
  onApply: (value: string) => void;
  onClose: () => void;
}) {
  const ownHit = p.own.find((c) => c.value === p.value);
  const startHex = ownHit?.hex ?? normHex(p.value) ?? "#3D7CFF";
  const [picked, setPicked] = useState<string>(ownHit ? p.value : "yours");
  const [hsv, setHsv] = useState<[number, number, number]>(() => hexToHsv(startHex));
  const [code, setCode] = useState(startHex);
  const [editing, setEditing] = useState<null | "sv" | "hue">(null);
  const root = useRef<HTMLDivElement>(null);
  const yours = hsvToHex(hsv[0], hsv[1], hsv[2]);
  const cells = gridCells(p.own, picked === "yours" ? yours : normHex(code) ?? yours);
  const current = picked === "yours" ? yours : (cells.find((c) => c.value === picked)?.hex ?? yours);

  useEffect(() => { setTimeout(() => focusFirst(root.current ?? document, `cw-${Math.max(0, cells.findIndex((c) => c.value === picked))}`), 30); }, []);

  // The cursor on a colour only shows it in the palette; OK takes it and closes, as in every other list of the
  // settings (a Samsung viewer pressed OK and nothing seemed to happen: the colour was only marked, and ▼ led to the
  // code field, not to "Use this colour").
  const show = (c: ColorCell) => {
    setPicked(c.value);
    if (c.value !== "yours") { setHsv(hexToHsv(c.hex)); setCode(c.hex); }
  };
  const choose = (c: ColorCell) => p.onApply(c.value === "yours" ? yours : c.value);
  const moveHsv = (next: [number, number, number]) => { setHsv(next); setPicked("yours"); setCode(hsvToHex(next[0], next[1], next[2])); };
  const apply = () => p.onApply(picked === "yours" ? yours : picked);

  // Back: out of the palette first, then the window. The palette and the hue bar take the arrows while OK holds them.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!root.current) return;
      if (isBack(e)) { e.preventDefault(); e.stopPropagation(); if (editing) setEditing(null); else p.onClose(); return; }
      if (!editing) return;
      const k = e.key, c = e.keyCode;
      const dx = k === "ArrowLeft" || c === 37 ? -1 : k === "ArrowRight" || c === 39 ? 1 : 0;
      const dy = k === "ArrowUp" || c === 38 ? -1 : k === "ArrowDown" || c === 40 ? 1 : 0;
      // OK ends the choosing on the palette and leads straight to "Use this colour".
      if (k === "Enter" || c === 13) { e.preventDefault(); e.stopPropagation(); setEditing(null); setTimeout(() => focusFirst(root.current ?? document, "cw-apply"), 30); return; }
      if (dx === 0 && dy === 0) return;
      e.preventDefault(); e.stopPropagation();
      const [h, s, v] = hsv;
      if (editing === "hue") moveHsv([(h + dx * 6 + dy * 6 + 360) % 360, s, v]);
      else moveHsv([h, Math.max(0, Math.min(1, s + dx * 0.04)), Math.max(0, Math.min(1, v - dy * 0.04))]);
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, [editing, hsv]);

  const [h, s, v] = hsv;
  return createPortal(
    <div class="cw-layer" data-modal onClick={p.onClose}>
      <div class="cw" ref={root} role="dialog" aria-label={p.title} onClick={(e) => e.stopPropagation()}>
        <div class="cw-title">{p.title}</div>
        <div class="cw-main">
          <div class="cw-grid">
            {cells.map((c, i) => (
              <button key={c.value} type="button" class={`st-focusable cw-cell${picked === c.value ? " on" : ""}`} data-focus={`cw-${i}`}
                onFocus={() => show(c)} onClick={() => choose(c)}>
                <span class="cw-swatch" style={{ background: c.hex }} />
                <span class="cw-label">{c.label}</span>
              </button>
            ))}
          </div>
          <div class="cw-pick">
            <button type="button" class={`st-focusable cw-sv${editing === "sv" ? " editing" : ""}`} data-focus="cw-sv"
              style={{ background: hsvToHex(h, 1, 1) }} onClick={() => setEditing(editing === "sv" ? null : "sv")}>
              <span class="cw-sv-white" /><span class="cw-sv-black" />
              <span class="cw-knob" style={{ left: `${s * 100}%`, top: `${(1 - v) * 100}%`, background: current }} />
            </button>
            <button type="button" class={`st-focusable cw-hue${editing === "hue" ? " editing" : ""}`} data-focus="cw-hue"
              onClick={() => setEditing(editing === "hue" ? null : "hue")}>
              <span class="cw-knob" style={{ left: `${(h / 360) * 100}%`, top: "50%", background: hsvToHex(h, 1, 1) }} />
            </button>
            <div class="cw-hint">{t("colorHint")}</div>
          </div>
        </div>
        <div class="cw-bottom">
          <label class="cw-code">
            <span class="cw-code-label">{t("colorCode")}</span>
            <input class="cw-code-input" data-focus="cw-code" value={code} maxLength={7} spellcheck={false}
              onInput={(e) => {
                const raw = (e.currentTarget as HTMLInputElement).value;
                setCode(raw);
                const hex = normHex(raw);
                if (hex) { setHsv(hexToHsv(hex)); setPicked("yours"); }
              }} />
            <span class="cw-code-dot" style={{ background: current }} />
          </label>
          <button type="button" class="st-focusable cw-btn" data-focus="cw-cancel" onClick={p.onClose}>{t("colorCancel")}</button>
          <button type="button" class="st-focusable cw-btn primary" data-focus="cw-apply" onClick={apply}>{t("colorUse")}</button>
        </div>
      </div>
    </div>,
    stage(),
  );
}
