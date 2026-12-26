import type { DrmNow, DrmPlay, DrmProgramme } from "./contract";
import { clock, day, el, flag, share, show, text } from "./dom";
import { makeReader } from "./reader";
import { makeTicker } from "./ticker";

export interface BarView {
  num: string; name: string; logo: string;
  play: DrmPlay;
  guide: DrmNow | undefined;
  /** The moment on the picture, or the one being wound to. */
  moment: number;
  winding: boolean;
  /** Said in place of the programme: loading, an error, a pause. */
  state: string;
}

/** The channel's info along the foot of the picture, and its story over it. */
export function makeBar(root: HTMLElement) {
  const box = el("d-bar", root);
  const logo = el("d-b-logo", box);
  const main = el("d-b-main", box);
  const head = el("d-b-name", main);
  const num = el("", head, "span");
  const name = el("", head, "b");
  const line = el("d-b-line", main);
  const done = el("", line, "b");
  const at = el("", line, "i");
  const now = el("d-b-row", main);
  const nowText = el("", now, "b");
  const left = el("", now, "span");
  const next = el("d-b-row", main);
  const nextText = el("", next, "b");
  const long = el("", next, "span");
  const right = el("d-b-right", box);
  const time = el("", right);
  const size = el("d-b-size", right);
  const story = makeReader(root, "d-story");
  [name, nowText, nextText].forEach((x) => x.setAttribute("dir", "auto"));
  const lines = [name, nowText, nextText].map(makeTicker);
  const say = (i: number, words: string): void => { const l = lines[i] as (typeof lines)[0]; text(l.inner, words); l.run(words); };
  let em = 24, high = 1080;
  const quiet = (): void => { story.stop(); show(story.root, false); };
  show(box, false); quiet();
  /** Never over the top of the picture, never higher than sixteen lines' worth: the rest is on the next page. */
  const place1 = (): void => { story.fit(Math.min(14.2 * em, high - box.offsetHeight - 3 * em), Math.round(1.42 * em), 0); };
  let src = "";
  const minutes = (ms: number): string => String(Math.max(0, Math.round(ms / 60000)));
  return {
    show(on: boolean): void { show(box, on); if (!on) { quiet(); lines.forEach((l) => l.stop()); } },
    /** The window's height, the size of the letters and the height of the info itself. */
    fit(h: number, size1: number): void { high = h; em = size1; box.style.fontSize = story.root.style.fontSize = `${size1}px`; if (story.root.style.display !== "none") place1(); },
    story(words: string | null): void { if (!words) { quiet(); return; } show(story.root, true); story.set(words); place1(); },
    tick(): void { text(time, clock(Date.now(), true)); },
    draw(v: BarView): void {
      if (v.logo !== src) { src = v.logo; logo.style.backgroundImage = src ? `url("${src.replace(/["\\\n]/g, encodeURIComponent)}")` : "none"; }
      text(num, v.num); say(0, v.name);
      const past = v.play.archive;
      const p: DrmProgramme | null = past || (v.guide ? v.guide.now : null);
      const after = past ? null : v.guide ? v.guide.next : null;
      flag(line, "wind", v.winding);
      show(at, v.winding || !!past);
      const place = p ? share(v.moment, p.start, p.stop) : 0;
      done.style.width = `${Math.round(place * 1000) / 10}%`;
      at.style.left = `${Math.round(place * 1000) / 10}%`;
      say(1, v.state || (p ? `${clock(p.start)}  ${p.title}` : ""));
      flag(now, "long", v.winding || !!past);
      text(left, v.winding || past ? `${day(v.moment)} ${clock(v.moment, true)}` : p ? `+${minutes(p.stop - v.moment)}` : "");
      say(2, after ? `${clock(after.start)}  ${after.title}` : "");
      text(long, after ? minutes(after.stop - after.start) : "");
      text(size, v.play.size || "");
      text(time, clock(Date.now(), true));
    },
  };
}
export type Bar = ReturnType<typeof makeBar>;
