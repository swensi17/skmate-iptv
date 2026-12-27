import { ICONS, iconUrl, type IconName } from "./icons";
import type { Prefs } from "./prefs";

/**
 * The look: one sheet put on the page when the design opens and taken off when it closes, so the ordinary design never
 * carries it. Written for a 2015 engine: no variables, no flex, no gap; every size in em of the root (fit.ts), and
 * a box that clips has the height of its lines.
 */
export interface Theme {
  name: string;
  /** What lies under the words, and the words. */
  ground: string; ink: string;
  accent: string;
  /** The chosen row unless the viewer picked another: 1 a light plate, 2 a soft shade of the accent, 3 the accent itself. */
  cursor: 1 | 2 | 3;
  /** What is on now, after the channel's name. */
  sub: string;
  /** The list hides the picture whole: a black pixel of an AMOLED screen is switched off, and white paper stays white over a dark film. */
  solid?: boolean;
  /** The looks of 2.9.20: their own colour of the chosen row, the programme bold in the accent. */
  pick?: string;
}
export const THEMES: readonly Theme[] = [
  { name: "Classic", ground: "#000000", ink: "#ffffff", accent: "#b4ec72", cursor: 2, sub: "#b4ec72", pick: "#474a68" },
  { name: "Gold", ground: "#000000", ink: "#ffffff", accent: "#ffd75e", cursor: 2, sub: "#ffd75e", pick: "#3f5578" },
  { name: "Ocean", ground: "#000000", ink: "#ffffff", accent: "#9fe3df", cursor: 2, sub: "#9fe3df", pick: "#33555f" },
  { name: "Mono", ground: "#000000", ink: "#ffffff", accent: "#d7d7d7", cursor: 2, sub: "#d7d7d7", pick: "#4c4c55" },
  { name: "SkMate", ground: "#1c1f22", ink: "#f1f2f3", accent: "#0086fc", cursor: 1, sub: "#a9adb2" },
  { name: "AMOLED", ground: "#000000", ink: "#f1f2f3", accent: "#52dbc8", cursor: 2, sub: "#9a9ea3", solid: true },
  { name: "Midnight", ground: "#0c1426", ink: "#eef2fa", accent: "#6fb0ff", cursor: 2, sub: "#a3afc6" },
  { name: "Violet", ground: "#1a1428", ink: "#f3effb", accent: "#cbbeff", cursor: 2, sub: "#b1a7c6" },
  { name: "Forest", ground: "#0f1d17", ink: "#eef5f0", accent: "#6fdb94", cursor: 2, sub: "#a0b3a7" },
  { name: "Coffee", ground: "#201813", ink: "#f7f1ea", accent: "#ffb95c", cursor: 3, sub: "#bdaea0" },
  { name: "Light", ground: "#fbfaf9", ink: "#121212", accent: "#0086fc", cursor: 1, sub: "#5f5e5d", solid: true },
];
/** The order the settings turn them in: SkMate's first, the looks of 2.9.20 last. */
export const THEME_ORDER = [4, 5, 6, 7, 8, 9, 10, 0, 1, 2, 3];
/** 0 is the theme's own. */
export const ACCENTS = ["", "#0086fc", "#6fb0ff", "#52dbc8", "#6fdb94", "#b4ec72", "#ffd75e", "#ffb95c", "#ff8a7a", "#ff5a52", "#ff7eb6", "#cbbeff", "#f2f0ed"];

type Rgb = [number, number, number];
const parts = (hex: string): Rgb => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)) as Rgb;
/** [part] of [b] in [a]. */
export function mix(a: string, b: string, part: number): string {
  const x = parts(a), y = parts(b);
  return `#${x.map((v, i) => (0x100 + Math.round(v + ((y[i] as number) - v) * part)).toString(16).slice(1)).join("")}`;
}
const light = (hex: string): number => {
  const [r, g, b] = parts(hex).map((v) => { const c = v / 255; return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); }) as Rgb;
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
export const contrast = (a: string, b: string): number => { const x = light(a), y = light(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
/** [colour] moved towards white or black only as far as it takes to be read on [ground]: any accent goes with any theme. */
export function legible(colour: string, ground: string, least = 4.5): string {
  const to = light(ground) > 0.18 ? "#000000" : "#ffffff";
  for (let k = 0; k <= 10; k++) { const c = mix(colour, to, k / 10); if (contrast(c, ground) >= least) return c; }
  return to;
}

export interface Shades { ground: string; ink: string; accent: string; mark: string; sub: string; dim: string; pick: string; pickInk: string; pickMark: string; pickSub: string; bold: boolean }
export const themeOf = (p: Pick<Prefs, "palette">): Theme => THEMES[p.palette] || (THEMES[4] as Theme);
export const cursorOf = (p: Pick<Prefs, "palette" | "cursor">): number => p.cursor || themeOf(p).cursor;

/** Every colour of the page from the viewer's choices. */
export function shades(p: Pick<Prefs, "palette" | "accent" | "cursor" | "sub">): Shades {
  const t = themeOf(p), { ground, ink } = t, accent = ACCENTS[p.accent] || t.accent, how = cursorOf(p);
  const own = !!t.pick && !p.cursor && !p.accent;
  const pick = how === 1 ? (light(ground) > 0.5 ? "#26282b" : "#e0e2e4") : how === 3 ? accent : own ? (t.pick as string) : mix(ground, accent, light(ground) > 0.5 ? 0.22 : 0.3);
  const pickInk = how === 2 ? ink : light(pick) > 0.18 ? "#121212" : "#ffffff";
  const mark = legible(accent, ground), dim = legible(mix(ink, ground, 0.42), ground);
  const bold = !!t.pick && (p.sub === 0 || p.sub === 3);
  return {
    ground, ink, accent, mark, dim, pick, pickInk, bold, pickMark: legible(accent, pick), pickSub: bold ? legible(accent, pick) : legible(mix(pickInk, pick, 0.25), pick),
    sub: p.sub === 1 ? legible("#a0a4a9", ground) : p.sub === 2 ? ink : p.sub === 3 ? mark : legible(t.pick ? accent : t.sub, ground),
  };
}

const FIXED = `
.drm{position:fixed;left:0;top:0;width:100%;height:100%;z-index:60;overflow:hidden;background:#000;font-family:"Plus Jakarta Sans","Roboto","Arial",sans-serif;font-weight:500;line-height:1.3;letter-spacing:0;text-align:left;-webkit-user-select:none;user-select:none;cursor:default}
.drm.on{background:transparent}
.drm div,.drm span,.drm i,.drm b{font-style:normal;box-sizing:border-box;margin:0;padding:0}
.drm .d-safe{position:absolute;visibility:hidden;left:0;top:0;width:0;height:0}
.drm .d-safe.a{box-sizing:content-box;padding:env(safe-area-inset-top) 0 0 env(safe-area-inset-left)}
.drm .d-safe.b{box-sizing:content-box;padding:0 env(safe-area-inset-right) env(safe-area-inset-bottom) 0}
.drm .d-room{position:absolute;left:0;top:0;right:0;bottom:0}
.drm .d-panel{position:absolute;left:0;top:0;width:100%;height:100%}
.drm .d-back{position:absolute}
.drm .d-hole,.drm .d-wall{position:absolute}
.drm .d-head{position:absolute;left:.8em;top:.35em;height:1.75em;border-bottom:.06em solid;font-size:1em;white-space:nowrap}
.drm .d-title{position:absolute;left:0;right:7em;top:0;line-height:1.65em;overflow:hidden;text-overflow:ellipsis}
.drm .d-clock{position:absolute;right:0;top:0;line-height:1.65em}
.drm .d-clock b{font-weight:500}
.drm .d-clock span{font-size:.75em}
.drm .d-list,.drm .d-side{position:absolute;overflow:hidden}
.drm .d-page{position:absolute;left:0;top:0;width:100%;height:100%}
.drm .d-row{position:absolute;left:0;right:.9em;white-space:nowrap;overflow:hidden;contain:strict}
.drm .d-row.wide .d-name{float:left;max-width:67%;padding-right:.7em;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.wide .d-sub{display:block;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.value .d-name{float:left;max-width:72%;padding-right:.8em;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.value .d-sub{display:block;text-align:right;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.deep .d-name{font-size:.88em}
.drm .d-row.head .d-num{font-weight:700}
.drm .d-row.head .d-name{font-size:.8em;font-weight:700}
.drm .d-row.two .d-text{top:.12em;bottom:0}
.drm .d-row.two .d-name{display:block;float:none;max-width:none;padding:0;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.two .d-sub{display:block;margin-top:-.2em;font-size:.82em;line-height:1.35em;text-align:left;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.two .d-text[dir="rtl"] .d-sub{text-align:right}
.drm .d-row.two.solo .d-text{top:25%}
.drm .d-row.two .d-logo.d-ic{font-size:1.25em}
.drm .d-over{font-size:.86em}
.drm .d-num{position:absolute;left:0;top:0;text-align:left}
.drm .d-logo{position:absolute;left:3em;width:1.8em;height:84%;top:8%;background:center center no-repeat;background-size:contain}
.drm .d-row.pick{border-radius:.16em}
.drm .d-logo.art{padding:.08em .1em;border-radius:.18em;background-origin:content-box}
.drm .d-ic{top:50%;width:1.1em;height:1.1em;margin-top:-.55em;background:0 0 no-repeat;background-size:1.1em 2.2em}
.drm .d-row.pick .d-ic{background-position:0 -1.1em}
.drm .d-text{position:absolute;top:0;right:.4em;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.marked .d-text{right:4.2em}
.drm .d-row.dot .d-text,.drm .d-row.value .d-text{right:1.8em}
.drm .d-row.on .d-name{font-weight:700}
.drm .d-row.tagged .d-text{right:2.9em}
.drm .d-mark.d-days{right:.6em;top:50%}
.drm .d-days{position:absolute;right:.6em;top:50%;height:1.7em;margin-top:-.85em;padding:0 .5em 0 1.85em;border-radius:.35em;background:.4em .27em no-repeat;background-size:1.16em 2.32em;font-size:.64em;font-weight:700;line-height:1.7em;white-space:nowrap}
.drm .d-g-row .d-days{right:76%;margin-right:.6em;font-size:.76em}
.drm .d-g-row.tagged .d-g-name{padding-right:2.4em}
.drm .d-mark{position:absolute;right:.4em;top:0}
.drm .d-mark.d-ic{top:50%;width:.9em;height:.9em;margin-top:-.45em;background-size:.9em 1.8em}
.drm .d-row.pick .d-mark.d-ic{background-position:0 -.9em}
.drm .d-mark.d-swatch{top:50%;width:1em;height:1em;margin-top:-.5em;border:.1em solid #fff;border-radius:50%;box-shadow:0 0 0 1px rgba(0,0,0,.35)}
.drm .d-mark.d-key{top:18%;height:.9em;width:.7em;min-width:.7em;margin:0}
.drm .d-meter{position:absolute;right:.4em;bottom:0;height:.07em;min-height:1px}
.drm .d-meter b{position:absolute;left:0;top:0;height:100%;width:0}
.drm .d-scroll{position:absolute;right:0;top:0;width:.2em;height:100%;border-radius:.1em}
.drm .d-scroll b{position:absolute;left:0;width:100%;border-radius:.1em}
.drm .d-empty{position:absolute;left:1em;right:1em;top:1em;white-space:normal;word-wrap:break-word}
.drm .d-s-title{display:-webkit-box;-webkit-box-orient:vertical;-webkit-line-clamp:2;font-size:1.05em;font-weight:700;line-height:1.4em;max-height:2.8em;overflow:hidden;word-wrap:break-word}
.drm .low .d-s-title{-webkit-line-clamp:1;max-height:1.4em}
.drm .d-side.under .d-s-title{padding-top:.2em;font-size:1.1em;text-align:center;max-height:3em}
.drm .d-side.under.low .d-s-title{max-height:1.6em}
.drm .d-side.under .d-s-time{text-align:center}
.drm .d-side.under{font-size:1.2em}
.drm .d-side.big{font-size:1.5em}
.drm .d-side.mid{font-size:1.4em}
.drm .d-s-time{padding-top:.2em;font-size:.86em;line-height:1.5em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.drm .d-s-poster{float:left;width:6em;height:9em;margin:.2em .8em 0 0;background:center center no-repeat;background-size:cover}
.drm .d-read-v{position:relative;overflow:hidden}
.drm .d-read-in{position:absolute;left:0;right:0;top:0;overflow:hidden;white-space:pre-line;word-wrap:break-word}
.drm .d-read-n{text-align:right;opacity:.75}
.drm .d-s-text{margin-top:.4em}
.drm .d-s-text .d-read-in,.drm .d-s-text .d-read-n{font-size:.86em}
.drm .d-s-text .d-s-poster{font-size:1.16em}
.drm .d-s-next b{font-weight:500;padding-right:.6em}
.drm .d-s-next{position:absolute;left:0;right:0;font-size:.86em;line-height:1.6em}
.drm .d-s-next div{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.drm .d-tick{font-style:normal}
.drm .roll{text-overflow:clip!important}
.drm .roll .d-tick{display:inline-block;white-space:nowrap}
.drm .d-in{position:absolute;left:6em;right:9em;top:.05em;width:auto;height:1.6em;padding:0 .5em;font:inherit;border:0;outline:0;border-radius:.2em}
.drm .d-grid{position:absolute;overflow:hidden}
.drm .d-g-hours,.drm .d-g-over{position:absolute;left:24%;right:0;top:0;height:1.5em}
.drm .d-g-hours div{position:absolute;top:0;line-height:1.4em;padding-left:.3em;border-left:.06em solid}
.drm .d-g-row{position:absolute;left:0;right:0}
.drm .d-g-name{position:absolute;left:0;top:1px;bottom:1px;width:24%;padding:0 .6em 0 .3em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.drm .d-g-name,.drm .d-cell{font-size:1.2em}
.drm .d-g-words{font-size:1.2em}
.drm .d-g-row .d-logo{left:.4em;width:2.1em;height:72%;top:14%}
.drm .d-grid.pics .d-g-name{padding-left:2.4em}
.drm .d-g-track{position:absolute;left:24%;right:0;top:0;bottom:0}
.drm .d-cell{position:absolute;top:1px;bottom:1px;padding:0 .3em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;contain:strict;border-left:2px solid}
.drm .d-g-now{position:absolute;top:0;bottom:0;width:2px;background:#e0322c}
.drm .d-g-words{position:absolute;left:0;right:0;overflow:hidden}
.drm .d-foot{position:absolute;left:.8em;bottom:.3em;padding-top:.3em;border-top:.06em solid;font-size:1em;height:1.9em;line-height:1.5em;white-space:nowrap;overflow:hidden}
.drm .d-foot.tight .d-hint{margin-right:.55em}
.drm .d-word{vertical-align:middle}
.drm .d-hint{display:inline-block;vertical-align:top;max-width:100%;margin-right:1.2em;font-size:.9em;height:1.66em;line-height:1.66em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.drm .d-key{display:inline-block;vertical-align:middle;min-width:1.5em;height:1.4em;line-height:1.35em;margin-right:.35em;padding:0 .35em;border-radius:.25em;background:#55585e;color:#fff;text-align:center;font-size:.86em}
.drm .k-red,.drm .k-green,.drm .k-yellow,.drm .k-blue{min-width:.8em;width:.8em;padding:0}
.drm .k-red{background:#e0322c}.drm .k-green{background:#27a745}.drm .k-yellow{background:#f3c614}.drm .k-blue{background:#2b6fe8}
.drm .d-bar{position:absolute;left:0;right:0;bottom:0;height:6.6em}
.drm .d-b-logo{position:absolute;left:1.2em;top:1.5em;width:5em;height:3.4em;background:center center no-repeat;background-size:contain}
.drm .d-b-main{position:absolute;left:7.4em;right:1.2em;top:.5em;bottom:0;white-space:nowrap;line-height:1.5em}
.drm .d-b-name{height:1.5em;padding-right:13em;overflow:hidden;text-overflow:ellipsis}
.drm .d-b-name span{float:left;margin-right:.6em}
.drm .d-b-name b,.drm .d-b-row b{display:block;height:1.5em;overflow:hidden;text-overflow:ellipsis}
.drm .d-b-line{position:relative;height:.26em;margin:.2em 0 .35em}
.drm .d-b-line b{position:absolute;left:0;top:0;height:100%;width:0}
.drm .d-b-line i{position:absolute;top:-.3em;width:.24em;height:.86em;margin-left:-.12em}
.drm .d-b-row{position:relative;height:1.5em;padding-right:4em;overflow:hidden;text-overflow:ellipsis}
.drm .d-b-name b,.drm .d-b-row b{font-weight:600}
.drm .d-b-row~.d-b-row b{font-weight:500}
.drm .d-b-row.long{padding-right:9em}
.drm .d-b-row span{position:absolute;right:0;top:0}
.drm .d-b-right{position:absolute;right:1.2em;top:.5em;text-align:right;white-space:nowrap;line-height:1.5em}
.drm .d-b-right div{float:right}
.drm .d-b-size{margin-right:1.2em;font-size:.72em;line-height:2.08em}
.drm .d-story{height:1.5em;margin-top:.15em;overflow:hidden;text-overflow:ellipsis}
.drm .d-bar.tells{height:8.2em}
.drm .tall .d-bar{height:8em}
.drm .tall .d-b-logo{left:.8em;top:.6em;width:3.2em;height:2.4em}
.drm .tall .d-b-main{left:4.6em;right:.8em}
.drm .tall .d-b-name{padding-right:5.4em}
.drm .tall .d-b-right{left:4.6em;right:.8em;bottom:.3em;width:auto}
.drm .tall .d-b-right div{float:none}
.drm .tall .d-b-size{position:absolute;right:0;bottom:0;margin:0;line-height:1.5}
.drm .tall .d-bar.tells{height:9.6em}
.drm .d-digits{position:absolute;z-index:1;right:1.2em;top:.8em;padding:.2em .7em;font-size:2em;font-weight:700}
.drm .d-note{position:absolute;z-index:1;left:50%;top:42%;width:32em;margin-left:-16em;padding:.9em 1.2em;text-align:center;word-wrap:break-word}
.drm .tall .d-note{left:.8em;right:.8em;width:auto;margin-left:0}
.drm .d-note.over{left:0;right:0;top:auto;bottom:0;width:auto;margin-left:0;padding:.36em .8em 0;overflow:hidden;line-height:1.5em;white-space:nowrap;text-overflow:ellipsis}
.drm .tall .d-note.over{font-size:.9em}
.drm .d-digits.over{top:.2em;right:6.4em;padding:0 .5em;font-size:1em;line-height:1.8em}
`;

/** The parts that follow the settings. */
export function look(p: Pick<Prefs, "palette" | "accent" | "cursor" | "sub" | "dim">): string {
  const c = shades(p), t = themeOf(p);
  const on = (hex: string, a: number): string => `rgba(${parts(hex).join(",")},${a})`;
  // A ground lighter than black needs more of itself to be as dark over a bright picture.
  const part = c.ground === "#000000" ? p.dim / 100 : 1 - (1 - p.dim / 100) / 2;
  // The archive's tag in the theme's own colour; on a row of that very colour it is a shade of the row.
  const onTag = light(c.accent) > 0.3 ? "#101214" : "#ffffff", same = c.pick === c.accent;
  const under = on(c.ground, part), ink = (a: number): string => on(c.ink, a);
  const icons = (Object.keys(ICONS) as IconName[]).map((k) => `.drm .d-i-${k}{background-image:${iconUrl(k, c.dim, c.pickInk)}}`).join("");
  return `${FIXED}
.drm{color:${c.ink}}
.drm .d-panel.see,.drm .d-bar{background:${under}}
.drm .d-back{background:${t.solid ? c.ground : under}}
.drm .d-wall{background:${c.ground}}
.drm .inset .d-panel.see{box-shadow:0 0 0 200em ${under}}.drm .inset .d-bar{box-shadow:0 4em 0 0 ${under}}
.drm .d-shade{background:linear-gradient(${on(c.ground, 0)},${under} 3.4em)}
.drm .d-digits,.drm .d-note{background:${on(c.ground, 0.9)}}.drm .d-digits.over,.drm .d-note.over{background:${c.ground}}
.drm .d-head,.drm .d-foot{border-color:${ink(0.14)}}
.drm .d-clock span,.drm .d-over,.drm .d-num,.drm .d-b-name span,.drm .d-b-row span,.drm .d-b-row~.d-b-row b,.drm .d-b-size{color:${c.dim}}
.drm .d-sub,.drm .d-mark,.drm .d-s-time,.drm .d-s-next b{color:${c.sub}}
.drm .d-row.head .d-num,.drm .d-row.head .d-name,.drm .d-row.on .d-name${c.bold ? ",.drm .d-s-title" : ""}{color:${c.mark}}
${c.bold ? ".drm .d-row.wide .d-sub{font-size:1.08em;font-weight:700}.drm .tall .d-row.wide .d-sub,.drm .d-row.wide.deep .d-sub{font-size:1em}" : ""}
.drm .d-s-text,.drm .d-story{color:${mix(c.ink, c.ground, 0.12)}}
.drm .d-row.pick,.drm .d-g-name.pick,.drm .d-g-row .d-cell.pick{background:${c.pick};color:${c.pickInk}}
.drm .d-row.pick .d-num,.drm .d-row.pick .d-sub,.drm .d-row.pick .d-mark{color:${c.pickSub}}
.drm .d-row.pick.on .d-name{color:${c.pickMark}}
.drm .d-days,.drm .d-row.pick .d-days{background-color:${c.accent};color:${onTag};background-image:${iconUrl("history", onTag, "none")}}
${same ? `.drm .pick .d-days,.drm .d-row.pick .d-days{background-color:${mix(c.pick, c.pickInk, 0.18)};color:${c.pickInk};background-image:${iconUrl("history", c.pickInk, "none")}}` : ""}
.drm .d-meter{background:${mix(c.ground, c.ink, 0.05)}}.drm .d-meter b{background:${mix(c.ground, c.mark, 0.8)}}
.drm .d-row.pick .d-meter{background:${mix(c.pick, c.pickInk, 0.12)}}.drm .d-row.pick .d-meter b{background:${legible(c.accent, c.pick, 3)}}
.drm .d-b-line{background:${mix(c.ground, c.ink, 0.2)}}.drm .d-b-line b{background:${legible(c.accent, c.ground, 3)}}.drm .d-b-line i{background:${c.ink}}
.drm .d-scroll{background:${ink(0.08)}}.drm .d-scroll b{background:${ink(0.42)}}
.drm .d-logo.art{background-color:${light(c.ground) > 0.5 ? "#2a2e33" : mix(c.ground, "#ffffff", 0.07)}}
.drm .d-g-hours div{border-color:${ink(0.3)}}
.drm .d-cell{border-color:${c.ground};background:${ink(0.08)}}.drm .d-cell.now{background:${ink(0.17)}}
.drm .d-in{color:${c.ink};background:${ink(0.14)}}.drm .d-in:focus{color:${c.ground};background:${c.ink}}
${icons}`;
}
