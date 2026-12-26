/**
 * The look: one sheet put on the page when the design opens and taken off when it closes, so the ordinary design never
 * carries it. Written for a 2015 engine: no variables, no flex, no gap; every size in em of the root (fit.ts), and
 * a box that clips has the height of its lines.
 */
export interface Palette { title: string; line: string; pick: string; bar: string; rest: string; /** What is on now, where the colour is only for what is chosen, plays or goes on. */ calm?: string }
export const COLOURS: readonly Palette[] = [
  { title: "#b4ec72", line: "#4f7f3c", pick: "#474a68", bar: "#8fd45a", rest: "#34413a" },
  { title: "#ffd75e", line: "#a98a2c", pick: "#3f5578", bar: "#ffcb3d", rest: "#31456b" },
  { title: "#9fe3df", line: "#4f9c98", pick: "#33555f", bar: "#6fd0ca", rest: "#30484c" },
  { title: "#d7d7d7", line: "#7d7d7d", pick: "#4c4c55", bar: "#e4e4e4", rest: "#444" },
  { title: "#8fcdf7", line: "#5d8096", pick: "#2f4354", bar: "#8fcdf7", rest: "#363c43", calm: "#b7bdc4" },
];

const FIXED = `
.drm{position:fixed;left:0;top:0;width:100%;height:100%;z-index:60;overflow:hidden;background:#000;color:#fff;font-family:"Plus Jakarta Sans","Roboto","Arial",sans-serif;font-weight:500;line-height:1.3;letter-spacing:0;text-align:left;-webkit-user-select:none;user-select:none;cursor:default}
.drm.on{background:transparent}
.drm div,.drm span,.drm i,.drm b{font-style:normal;box-sizing:border-box;margin:0;padding:0}
.drm .d-safe{position:absolute;visibility:hidden;left:0;top:0;width:0;height:0}
.drm .d-safe.a{box-sizing:content-box;padding:env(safe-area-inset-top) 0 0 env(safe-area-inset-left)}
.drm .d-safe.b{box-sizing:content-box;padding:0 env(safe-area-inset-right) env(safe-area-inset-bottom) 0}
.drm .d-room{position:absolute;left:0;top:0;right:0;bottom:0}
.drm .d-panel{position:absolute;left:0;top:0;width:100%;height:100%}
.drm .d-back{position:absolute}
.drm .d-hole{position:absolute;box-shadow:0 0 0 200em #000}
.drm .d-head{position:absolute;left:.8em;top:.35em;height:1.75em;border-bottom:.06em solid;font-size:1em;white-space:nowrap}
.drm .d-title{position:absolute;left:0;right:7em;top:0;line-height:1.65em;overflow:hidden;text-overflow:ellipsis}
.drm .d-clock{position:absolute;right:0;top:0;line-height:1.65em}
.drm .d-clock b{font-weight:500}
.drm .d-clock span{font-size:.75em}
.drm .d-list,.drm .d-side{position:absolute;overflow:hidden}
.drm .d-row{position:absolute;left:0;right:.9em;white-space:nowrap;overflow:hidden;contain:strict}
.drm .d-row.wide .d-name{float:left;max-width:67%;padding-right:.7em;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.wide .d-sub{display:block;font-size:1.08em;font-weight:700;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.deep .d-name{font-size:.88em}
.drm .d-row.wide.deep .d-sub{font-size:1em}
.drm .d-row.head{opacity:.75}
.drm .d-num{position:absolute;left:0;top:0;text-align:left}
.drm .d-logo{position:absolute;left:3em;width:1.8em;height:84%;top:8%;background:center center no-repeat;background-size:contain}
.drm .d-text{position:absolute;top:0;right:.4em;overflow:hidden;text-overflow:ellipsis}
.drm .d-row.marked .d-text{right:4.2em}
.drm .d-row.dot .d-text{right:1.3em}
.drm .tall .d-row.wide .d-sub{font-size:1em}
.drm .d-row.on .d-name{font-weight:700}
.drm .d-mark{position:absolute;right:.4em;top:0}
.drm .d-mark.d-key{top:18%;height:.9em;width:.7em;min-width:.7em;margin:0}
.drm .d-meter{position:absolute;right:.4em;bottom:0;height:.05em;min-height:1px}
.drm .d-meter b{position:absolute;left:0;top:0;height:100%;width:0}
.drm .d-scroll{position:absolute;right:0;top:0;width:.42em;height:100%;border:.06em solid rgba(255,255,255,.4)}
.drm .d-scroll b{position:absolute;left:0;width:100%;background:rgba(255,255,255,.75)}
.drm .d-empty{position:absolute;left:1em;right:1em;top:1em;white-space:normal;word-wrap:break-word}
.drm .d-s-title{display:-webkit-box;-webkit-box-orient:vertical;-webkit-line-clamp:2;font-size:1.05em;font-weight:700;line-height:1.4em;max-height:2.8em;overflow:hidden;word-wrap:break-word}
.drm .low .d-s-title{-webkit-line-clamp:1;max-height:1.4em}
.drm .d-side.under .d-s-title{padding-top:.2em;font-size:1.25em;text-align:center;max-height:3em}
.drm .d-side.under.low .d-s-title{max-height:1.6em}
.drm .d-side.under .d-s-time{text-align:center}
.drm .d-side.big{font-size:1.25em}
.drm .d-side.mid{font-size:1.2em}
.drm .d-s-time{padding-top:.2em;font-size:.86em;line-height:1.5em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.drm .d-s-poster{float:left;width:6em;height:9em;margin:.2em .8em 0 0;background:center center no-repeat;background-size:cover}
.drm .d-read-v{position:relative;overflow:hidden}
.drm .d-read-in{position:absolute;left:0;right:0;top:0;overflow:hidden;white-space:pre-line;word-wrap:break-word}
.drm .d-read-n{text-align:right;opacity:.75}
.drm .d-s-text{margin-top:.4em;color:#e6e6e6}
.drm .d-s-text .d-read-in,.drm .d-s-text .d-read-n{font-size:.86em}
.drm .d-s-text .d-s-poster{font-size:1.16em}
.drm .d-s-next{position:absolute;left:0;right:0;bottom:0;font-size:.86em;line-height:1.6em}
.drm .d-s-next div{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.drm .d-in{position:absolute;left:6em;right:9em;top:.05em;width:auto;height:1.6em;padding:0 .5em;font:inherit;color:#fff;background:rgba(255,255,255,.16);border:0;outline:0;border-radius:.2em}
.drm .d-in:focus{background:#fff;color:#111}
.drm .d-grid{position:absolute;overflow:hidden}
.drm .d-g-hours,.drm .d-g-over{position:absolute;left:24%;right:0;top:0;height:1.5em}
.drm .d-g-hours div{position:absolute;top:0;line-height:1.4em;padding-left:.3em;border-left:.06em solid rgba(255,255,255,.4)}
.drm .d-g-row{position:absolute;left:0;right:0}
.drm .d-g-name{position:absolute;left:0;top:1px;bottom:1px;width:24%;padding:0 .6em 0 .3em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.drm .d-g-track{position:absolute;left:24%;right:0;top:0;bottom:0}
.drm .d-cell{position:absolute;top:1px;bottom:1px;padding:0 .3em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;contain:strict;border-left:2px solid #000;background:rgba(255,255,255,.08)}
.drm .d-cell.now{background:rgba(255,255,255,.17)}
.drm .d-g-now{position:absolute;top:0;bottom:0;width:2px;background:#e0322c}
.drm .d-g-words{position:absolute;left:0;right:0;overflow:hidden}
.drm .d-foot{position:absolute;left:.8em;bottom:.3em;padding-top:.3em;border-top:.06em solid;font-size:1em;height:1.9em;line-height:1.5em;white-space:nowrap;overflow:hidden}
.drm .d-foot.tight .d-hint{margin-right:.55em}
.drm .d-word{vertical-align:middle}
.drm .d-hint{display:inline-block;vertical-align:top;max-width:100%;margin-right:1.2em;font-size:.9em;line-height:1.66em;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.drm .d-key{display:inline-block;vertical-align:middle;min-width:1.5em;height:1.4em;line-height:1.35em;margin-right:.35em;padding:0 .35em;border-radius:.25em;background:#55585e;color:#fff;text-align:center;font-size:.86em}
.drm .k-red,.drm .k-green,.drm .k-yellow,.drm .k-blue{min-width:.8em;width:.8em;padding:0}
.drm .k-red{background:#e0322c}.drm .k-green{background:#27a745}.drm .k-yellow{background:#f3c614}.drm .k-blue{background:#2b6fe8}
.drm .d-bar{position:absolute;left:0;right:0;bottom:0;height:6.6em}
.drm .d-b-logo{position:absolute;left:1.2em;top:1.5em;width:5em;height:3.4em;background:center center no-repeat;background-size:contain}
.drm .d-b-main{position:absolute;left:7.4em;right:9.6em;top:.5em;bottom:0;white-space:nowrap;line-height:1.5em}
.drm .d-b-name{height:1.5em;overflow:hidden;text-overflow:ellipsis}
.drm .d-b-name span{float:left;min-width:3em;margin-right:.6em}
.drm .d-b-name b,.drm .d-b-row b{display:block;height:1.5em;overflow:hidden;text-overflow:ellipsis}
.drm .d-b-line{position:relative;height:.26em;margin:.2em 0 .35em}
.drm .d-b-line b{position:absolute;left:0;top:0;height:100%;width:0}
.drm .d-b-line i{position:absolute;top:-.3em;width:.24em;height:.86em;margin-left:-.12em;background:#fff}
.drm .d-b-row{position:relative;height:1.5em;padding-right:4em;overflow:hidden;text-overflow:ellipsis}
.drm .d-b-row.long{padding-right:9em}
.drm .d-b-row span{position:absolute;right:0;top:0}
.drm .d-b-right{position:absolute;right:1.2em;top:.5em;width:8em;text-align:right}
.drm .d-b-size{margin-top:.6em;font-size:.72em;line-height:1.5}
.drm .d-story{position:absolute;left:0;right:0;bottom:6.6em;padding:1em 1.4em .8em 7.4em;color:#eee}
.drm .tall .d-bar{height:8em}
.drm .tall .d-b-logo{left:.8em;top:.6em;width:3.2em;height:2.4em}
.drm .tall .d-b-main{left:4.6em;right:.8em}
.drm .tall .d-b-name{padding-right:5.4em}
.drm .tall .d-b-right{left:4.6em;right:.8em;bottom:.3em;width:auto}
.drm .tall .d-b-size{position:absolute;right:0;bottom:0;white-space:nowrap}
.drm .tall .d-story{bottom:8em;padding:1em .8em .8em}
.drm .d-digits{position:absolute;z-index:1;right:1.2em;top:.8em;padding:.2em .7em;font-size:2em;font-weight:700;background:rgba(0,0,0,.75)}
.drm .d-note{position:absolute;z-index:1;left:50%;top:42%;width:32em;margin-left:-16em;padding:.9em 1.2em;text-align:center;word-wrap:break-word;background:rgba(0,0,0,.8)}
.drm .tall .d-note{left:.8em;right:.8em;width:auto;margin-left:0}
.drm .d-note.over{left:0;right:0;top:auto;bottom:0;width:auto;margin-left:0;padding:.36em .8em 0;overflow:hidden;background:#000;line-height:1.5em;white-space:nowrap;text-overflow:ellipsis}
.drm .tall .d-note.over{white-space:normal}
.drm .d-digits.over{top:.2em;right:6.4em;padding:0 .5em;font-size:1em;line-height:1.8em;background:#000}
`;

/** The parts that follow the settings. */
export function look(p: Palette, dim: number): string {
  const dark = `rgba(0,0,0,${dim / 100})`;
  return `${FIXED}
.drm .d-panel.see,.drm .d-back{background:${dark}}
.drm .d-bar,.drm .d-story{background:${dark}}
.drm .inset .d-panel.see{box-shadow:0 0 0 200em ${dark}}.drm .inset .d-bar{box-shadow:0 4em 0 0 ${dark}}
.drm .d-head,.drm .d-foot{border-color:${p.line}}
.drm .d-sub,.drm .d-s-title,.drm .d-s-next b,.drm .d-row.head .d-name{color:${p.title}}
.drm .d-row.pick,.drm .d-cell.pick,.drm .d-g-name.pick{background:${p.pick}}
.drm .d-cell.pick{color:${p.title}}
.drm .d-row.pick .d-name{color:${p.title}}
.drm .d-meter,.drm .d-b-line{background:${p.rest}}
.drm .d-meter b{background:${p.line}}
.drm .d-row.pick .d-meter b,.drm .d-b-line b{background:${p.bar}}
.drm .d-shade{background:linear-gradient(rgba(0,0,0,0),${dark} 3.4em)}
.drm .d-mark{color:${p.title}}
${p.calm ? `.drm .d-head,.drm .d-foot{border-color:rgba(255,255,255,.2)}
.drm .d-sub,.drm .d-mark{color:${p.calm}}
.drm .d-row.wide .d-sub{font-size:1em;font-weight:500}
.drm .d-row.pick .d-sub{color:#e6ebf0}
.drm .d-row.on .d-name{color:${p.title}}
.drm .d-s-title{color:#fff}
` : ""}`;
}
